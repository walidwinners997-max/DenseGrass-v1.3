package com.lembanss.densegrass;

import com.lembanss.densegrass.config.DenseGrassConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.TallPlantBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.color.world.BiomeColors;
import net.minecraft.client.gl.GlUniform;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

public class DenseGrassClient implements ClientModInitializer {

    public static final String MOD_ID = "densegrass";
    private static final int MAX_PUSH = 16;

    private static ShaderProgram grassShader;
    private static Identifier TEX_SILK;
    private static Identifier TEX_RIBBON;
    private static boolean texturesBuilt = false;

    private static VertexBuffer grassVbo;
    private static boolean vboDirty = true;
    private static int builtCenterX = Integer.MIN_VALUE;
    private static int builtCenterY = Integer.MIN_VALUE;
    private static int builtCenterZ = Integer.MIN_VALUE;
    private static int builtRadius = -1;
    private static float anchorX = 0f;
    private static float anchorY = 0f;
    private static float anchorZ = 0f;

    private static final int[] terrainSnapshot = new int[27];
    private static int terrainCheckTick = 0;

    private static final class TrailNode {
        double x, y, z;
        float radius;
        long createdMs;
    }

    private static final List<TrailNode> trailNodes = new ArrayList<>();
    private static double lastTrailX = Double.NaN;
    private static double lastTrailZ = Double.NaN;
    private static final float[] pushBuffer = new float[MAX_PUSH * 4];
    private static final Random particleRandom = new Random();
    public static void markDirty() {
        vboDirty = true;
    }

    @Override
    public void onInitializeClient() {
        DenseGrassConfig.load();

        CoreShaderRegistrationCallback.EVENT.register(context -> {
            context.register(
                Identifier.of(MOD_ID, "dense_grass"),
                VertexFormats.POSITION_COLOR_TEXTURE_OVERLAY_LIGHT_NORMAL,
                program -> grassShader = program
            );
        });

        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
        WorldRenderEvents.AFTER_ENTITIES.register(this::onRenderWorld);
    }

    private void onClientTick(MinecraftClient client) {
        DenseGrassConfig cfg = DenseGrassConfig.get();
        if (!cfg.enabled || client.world == null || client.player == null || client.isPaused()) {
            return;
        }

        long now = System.currentTimeMillis();
        long maxAgeMs = (long) Math.max(200f, cfg.pathRecoverySec * 1000f);
        Iterator<TrailNode> it = trailNodes.iterator();
        while (it.hasNext()) {
            if (now - it.next().createdMs > maxAgeMs) {
                it.remove();
            }
        }

        if (cfg.carvedFootpath && client.player.isOnGround()) {
            double px = client.player.getX();
            double py = client.player.getY();
            double pz = client.player.getZ();
            if (Double.isNaN(lastTrailX) || MathHelper.hypot(px - lastTrailX, pz - lastTrailZ) >= 0.35) {
                TrailNode node = new TrailNode();
                node.x = px;
                node.y = py;
                node.z = pz;
                node.radius = Math.max(0.25f, cfg.pathWidth);
                node.createdMs = now;
                trailNodes.add(node);
                if (trailNodes.size() > 48) {
                    trailNodes.remove(0);
                }
                lastTrailX = px;
                lastTrailZ = pz;
            }
        }

        if (++terrainCheckTick >= 4) {
            terrainCheckTick = 0;
            if (checkLocalTerrainChanged(client.world, client.player.getBlockPos())) {
                vboDirty = true;
            }
        }

        if (cfg.windParticles && particleRandom.nextFloat() < Math.min(0.45f, cfg.rippleStrength * 0.28f)) {
            spawnWindParticle(client.world, client.player, cfg);
        }
    }

    private boolean checkLocalTerrainChanged(ClientWorld world, BlockPos center) {
        boolean changed = false;
        int idx = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos p = center.add(dx, dy, dz);
                    int stateId = net.minecraft.block.Block.getRawIdFromState(world.getBlockState(p));
                    if (terrainSnapshot[idx] != stateId) {
                        terrainSnapshot[idx] = stateId;
                        changed = true;
                    }
                    idx++;
                }
            }
        }
        return changed;
    }

    private void spawnWindParticle(ClientWorld world, Entity player, DenseGrassConfig cfg) {
        double angle = particleRandom.nextDouble() * Math.PI * 2.0;
        double dist = 2.0 + particleRandom.nextDouble() * Math.min(18.0, cfg.viewRadiusBlocks * 0.6);
        int bx = MathHelper.floor(player.getX() + Math.cos(angle) * dist);
        int bz = MathHelper.floor(player.getZ() + Math.sin(angle) * dist);
        int by = MathHelper.floor(player.getY());
        BlockPos.Mutable pos = new BlockPos.Mutable(bx, by + 2, bz);
        for (int y = by + 2; y >= by - 3; y--) {
            pos.setY(y);
            BlockState state = world.getBlockState(pos);
            if (isValidGround(world, pos, state)) {
                double px = bx + particleRandom.nextDouble();
                double py = y + 1.15 + particleRandom.nextDouble() * 0.45;
                double pz = bz + particleRandom.nextDouble();
                float windAngle = (System.currentTimeMillis() % 1000000L) * 0.001f * cfg.rippleSpeed * 0.045f + 0.55f;
                double vx = Math.cos(windAngle) * 0.09 * cfg.rippleStrength;
                double vz = Math.sin(windAngle) * 0.09 * cfg.rippleStrength;
                world.addParticle(
                    new BlockStateParticleEffect(ParticleTypes.FALLING_DUST, Blocks.GRASS_BLOCK.getDefaultState()),
                    px, py, pz, vx, 0.015, vz
                );
                break;
            }
        }
    }
    private void onRenderWorld(WorldRenderContext context) {
        DenseGrassConfig cfg = DenseGrassConfig.get();
        MinecraftClient client = MinecraftClient.getInstance();
        if (!cfg.enabled || client.world == null || client.player == null || grassShader == null) {
            return;
        }

        ensureTextures(client);

        Camera camera = context.camera();
        Vec3d camPos = camera.getPos();
        int camBx = MathHelper.floor(camPos.x);
        int camBy = MathHelper.floor(camPos.y);
        int camBz = MathHelper.floor(camPos.z);

        int radius = MathHelper.clamp(cfg.viewRadiusBlocks, 8, 96);
        int rebuildStep = Math.max(4, radius / 6);

        if (grassVbo == null || vboDirty || builtRadius != radius
            || Math.abs(camBx - builtCenterX) >= rebuildStep
            || Math.abs(camBy - builtCenterY) >= rebuildStep
            || Math.abs(camBz - builtCenterZ) >= rebuildStep) {
            rebuildGrassVbo(client.world, camBx, camBy, camBz, radius, cfg);
        }

        if (grassVbo == null) {
            return;
        }

        int pushCount = fillPushPoints(client, cfg);

        float tSec = ((System.currentTimeMillis() % 3600000L) / 1000.0f) * cfg.rippleSpeed;
        float windAngle = tSec * 0.045f + 0.55f;

        Identifier activeTex = (cfg.grassStyle == DenseGrassConfig.GrassStyle.BANDED_RIBBON) ? TEX_RIBBON : TEX_SILK;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableCull();

        RenderSystem.setShaderTexture(0, activeTex);
        RenderSystem.setShader(() -> grassShader);

        GlUniform uCam = grassShader.getUniform("uCameraPos");
        if (uCam != null) {
            uCam.set((float) (camPos.x - anchorX), (float) (camPos.y - anchorY), (float) (camPos.z - anchorZ));
        }

        GlUniform uWind = grassShader.getUniform("uWindParams");
        if (uWind != null) {
            uWind.set(tSec, windAngle, cfg.rippleStrength, cfg.tipFlutter);
        }

        GlUniform uExtra = grassShader.getUniform("uWindExtra");
        if (uExtra != null) {
            uExtra.set(cfg.windSheen, (float) radius, cfg.trampleForce, (float) pushCount);
        }

        GlUniform uPush = grassShader.getUniform("uPushPoints");
        if (uPush != null) {
            uPush.set(pushBuffer);
        }

        Matrix4f modelView = new Matrix4f(context.positionMatrix());
        modelView.translate((float) (anchorX - camPos.x), (float) (anchorY - camPos.y), (float) (anchorZ - camPos.z));

        grassVbo.bind();
        grassVbo.draw(modelView, context.projectionMatrix(), grassShader);
        VertexBuffer.unbind();

        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private int fillPushPoints(MinecraftClient client, DenseGrassConfig cfg) {
        java.util.Arrays.fill(pushBuffer, 0f);
        int count = 0;

        if (client.player != null) {
            pushBuffer[0] = (float) (client.player.getX() - anchorX);
            pushBuffer[1] = (float) (client.player.getY() - anchorY);
            pushBuffer[2] = (float) (client.player.getZ() - anchorZ);
            pushBuffer[3] = Math.max(0.55f, cfg.pathWidth * 1.15f);
            count++;
        }

        if (client.world != null && client.player != null) {
            Box searchBox = client.player.getBoundingBox().expand(14.0, 4.0, 14.0);
            List<Entity> entities = client.world.getOtherEntities(client.player, searchBox,
                e -> (e instanceof LivingEntity || e instanceof ItemEntity) && !e.isSpectator());
            for (Entity e : entities) {
                if (count >= MAX_PUSH) break;
                int base = count * 4;
                pushBuffer[base] = (float) (e.getX() - anchorX);
                pushBuffer[base + 1] = (float) (e.getY() - anchorY);
                pushBuffer[base + 2] = (float) (e.getZ() - anchorZ);
                pushBuffer[base + 3] = (e instanceof ItemEntity) ? 0.42f : Math.max(0.5f, e.getWidth() * 0.85f);
                count++;
            }
        }

        if (cfg.carvedFootpath && !trailNodes.isEmpty()) {
            long now = System.currentTimeMillis();
            float maxAge = Math.max(200f, cfg.pathRecoverySec * 1000f);
            for (int i = trailNodes.size() - 1; i >= 0 && count < MAX_PUSH; i--) {
                TrailNode node = trailNodes.get(i);
                float ageRatio = (now - node.createdMs) / maxAge;
                if (ageRatio >= 1.0f) continue;
                float effectiveRad = node.radius * (1.0f - ageRatio * 0.65f);
                int base = count * 4;
                pushBuffer[base] = (float) (node.x - anchorX);
                pushBuffer[base + 1] = (float) (node.y - anchorY);
                pushBuffer[base + 2] = (float) (node.z - anchorZ);
                pushBuffer[base + 3] = effectiveRad;
                count++;
            }
        }

        return count;
    }
    private void rebuildGrassVbo(ClientWorld world, int cx, int cy, int cz, int radius, DenseGrassConfig cfg) {
        builtCenterX = cx;
        builtCenterY = cy;
        builtCenterZ = cz;
        builtRadius = radius;
        anchorX = cx;
        anchorY = cy;
        anchorZ = cz;
        vboDirty = false;

        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR_TEXTURE_OVERLAY_LIGHT_NORMAL);

        int maxTotalStrands = 165000;
        double areaApprox = Math.PI * radius * radius;
        int rawStrands = cfg.strandsPerBlock;
        int effectiveStrands = rawStrands;
        if (areaApprox * rawStrands > maxTotalStrands) {
            effectiveStrands = Math.max(12, (int) (maxTotalStrands / areaApprox));
        }

        int minYOffset = -Math.min(28, Math.max(12, radius / 2));
        int maxYOffset = Math.min(32, Math.max(14, radius / 2));
        int radiusSq = radius * radius;

        BlockPos.Mutable pos = new BlockPos.Mutable();
        BlockPos.Mutable abovePos = new BlockPos.Mutable();
        int vertexCount = 0;

        for (int dx = -radius; dx <= radius; dx++) {
            int dxSq = dx * dx;
            if (dxSq > radiusSq) continue;
            int bx = cx + dx;

            for (int dz = -radius; dz <= radius; dz++) {
                int distSq = dxSq + dz * dz;
                if (distSq > radiusSq) continue;
                int bz = cz + dz;

                if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
                    continue;
                }

                int foundLayers = 0;
                for (int dy = maxYOffset; dy >= minYOffset; dy--) {
                    int by = cy + dy;
                    pos.set(bx, by, bz);
                    BlockState groundState = world.getBlockState(pos);
                    if (!isValidGround(world, pos, groundState)) {
                        continue;
                    }

                    abovePos.set(bx, by + 1, bz);
                    BlockState aboveState = world.getBlockState(abovePos);
                    if (!canGrassGrowAbove(world, abovePos, aboveState)) {
                        continue;
                    }

                    foundLayers++;
                    if (foundLayers > 3) {
                        break;
                    }

                    if (cfg.meadowSparsity > 0.001f) {
                        float patchNoise = valueNoise2D(bx * 0.14f, bz * 0.14f);
                        if (patchNoise < cfg.meadowSparsity * 0.85f) {
                            continue;
                        }
                    }

                    vertexCount += emitBlockGrass(buffer, world, pos, abovePos, bx, by, bz, effectiveStrands, cfg);
                }
            }
        }

        BuiltBuffer built = buffer.endNullable();
        if (built == null || vertexCount == 0) {
            if (grassVbo != null) {
                grassVbo.close();
                grassVbo = null;
            }
            return;
        }

        if (grassVbo == null) {
            grassVbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
        }
        grassVbo.bind();
        grassVbo.upload(built);
        VertexBuffer.unbind();
    }

    private boolean isValidGround(ClientWorld world, BlockPos pos, BlockState state) {
        return state.isOf(Blocks.GRASS_BLOCK)
            || state.isOf(Blocks.MOSS_BLOCK)
            || state.isOf(Blocks.PODZOL)
            || state.isOf(Blocks.MYCELIUM);
    }

    private boolean canGrassGrowAbove(ClientWorld world, BlockPos abovePos, BlockState aboveState) {
        if (aboveState.isIn(BlockTags.SAPLINGS) || aboveState.isIn(BlockTags.CROPS)) {
            return false;
        }
        if (!aboveState.isAir()
            && !aboveState.isOf(Blocks.SHORT_GRASS)
            && !aboveState.isOf(Blocks.TALL_GRASS)
            && !aboveState.isOf(Blocks.FERN)
            && !aboveState.isOf(Blocks.LARGE_FERN)
            && !aboveState.isOf(Blocks.PINK_PETALS)
            && !aboveState.isIn(BlockTags.FLOWERS)
            && !aboveState.isOf(Blocks.SNOW)
            && !aboveState.isReplaceable()) {
            return false;
        }
        if (aboveState.getBlock() instanceof TallPlantBlock && aboveState.get(TallPlantBlock.HALF) == DoubleBlockHalf.UPPER) {
            return false;
        }
        int skyLight = world.getLightLevel(LightType.SKY, abovePos);
        return skyLight >= 4 || world.isSkyVisible(abovePos);
    }
    private int emitBlockGrass(BufferBuilder buffer, ClientWorld world, BlockPos groundPos, BlockPos abovePos,
                               int bx, int by, int bz, int count, DenseGrassConfig cfg) {
        BlockState aboveState = world.getBlockState(abovePos);
        boolean hasPetalsOrFlowers = aboveState.isOf(Blocks.PINK_PETALS) || aboveState.isIn(BlockTags.FLOWERS);

        int biomeColor = cfg.biomeColorSync ? BiomeColors.getGrassColor(world, groundPos) : 0x7CBD6B;
        float baseR = ((biomeColor >> 16) & 0xFF) / 255.0f;
        float baseG = ((biomeColor >> 8) & 0xFF) / 255.0f;
        float baseB = (biomeColor & 0xFF) / 255.0f;

        float rootR = MathHelper.clamp(baseR * 0.58f * cfg.fieldBrightness, 0f, 1f);
        float rootG = MathHelper.clamp(baseG * 0.64f * cfg.fieldBrightness, 0f, 1f);
        float rootB = MathHelper.clamp(baseB * 0.52f * cfg.fieldBrightness, 0f, 1f);

        float[] tipRgb = computeNaturalTipColor(baseR, baseG, baseB, cfg);

        int skyLight = world.getLightLevel(LightType.SKY, abovePos);
        int blockLight = world.getLightLevel(LightType.BLOCK, abovePos);
        int packedLight = LightmapTextureManager.pack(blockLight, skyLight);

        float skyFactor = cfg.shaderShadowSync ? (0.42f + 0.58f * (skyLight / 15.0f)) : 1.0f;

        float waveA = valueNoise2D(bx * 0.085f, bz * 0.085f);
        float waveB = valueNoise2D(bx * 0.21f + 13.7f, bz * 0.21f - 9.2f);
        float heightWave = waveA * 0.65f + waveB * 0.35f;

        float flowAngle = 0.65f + (valueNoise2D(bx * 0.05f, bz * 0.05f) - 0.5f) * 0.65f;

        long blockSeed = (bx * 73428767L) ^ (bz * 912931L) ^ (by * 19349663L);
        int vertsEmitted = 0;

        for (int i = 0; i < count; i++) {
            long s = hash64(blockSeed + i * 2654435761L);
            float rx = ((s & 0xFFFF) / 65535.0f);
            float rz = (((s >>> 16) & 0xFFFF) / 65535.0f);
            float rAngle = (((s >>> 32) & 0xFFFF) / 65535.0f) * (float) (Math.PI * 2.0);
            float rScale = (((s >>> 48) & 0xFFFF) / 65535.0f);

            float wx = (bx + rx) - anchorX;
            float wy = (by + 0.96f) - anchorY;
            float wz = (bz + rz) - anchorZ;

            float heightMul = computeBladeHeightMultiplier(heightWave, rScale, cfg.heightVariance);
            float bladeHeight = Math.max(0.18f, cfg.strandHeight * heightMul);
            if (hasPetalsOrFlowers) {
                bladeHeight *= 0.28f;
            }

            float halfWidth = (0.056f + rScale * 0.024f) * cfg.strandWidth;

            if (cfg.grassStyle == DenseGrassConfig.GrassStyle.WILD_MEADOW) {
                halfWidth *= (i % 3 == 0) ? 1.35f : 0.85f;
                bladeHeight *= (i % 4 == 0) ? 1.25f : 0.92f;
            }

            float shadeVar = (0.90f + rScale * 0.22f) * skyFactor;
            float sRootR = MathHelper.clamp(rootR * shadeVar, 0f, 1f);
            float sRootG = MathHelper.clamp(rootG * shadeVar, 0f, 1f);
            float sRootB = MathHelper.clamp(rootB * shadeVar, 0f, 1f);

            float sTipR = MathHelper.clamp(tipRgb[0] * shadeVar, 0f, 1f);
            float sTipG = MathHelper.clamp(tipRgb[1] * shadeVar, 0f, 1f);
            float sTipB = MathHelper.clamp(tipRgb[2] * shadeVar, 0f, 1f);

            float bladeYaw = MathHelper.lerp(0.55f, rAngle, flowAngle);
            float lean = bladeHeight * (0.28f + rScale * 0.24f);
            float seedNormX = (rx - 0.5f) * 2.0f;
            float seedNormY = (rz - 0.5f) * 2.0f;

            emitSegmentedBlade(buffer, wx, wy, wz, halfWidth, bladeHeight, bladeYaw, lean,
                sRootR, sRootG, sRootB, sTipR, sTipG, sTipB, packedLight, seedNormX, seedNormY, cfg);
            vertsEmitted += 12;
        }

        return vertsEmitted;
    }
    private void emitSegmentedBlade(BufferBuilder buffer, float x, float y, float z,
                                    float halfW, float height, float yaw, float lean,
                                    float r0, float g0, float b0,
                                    float r1, float g1, float b1,
                                    int light, float seedX, float seedY, DenseGrassConfig cfg) {
        float cos = MathHelper.cos(yaw);
        float sin = MathHelper.sin(yaw);

        float dx = cos * halfW;
        float dz = sin * halfW;

        float leanDirX = -sin;
        float leanDirZ = cos;

        float splitFrac = 0.30f;
        float reach = MathHelper.clamp(cfg.tipColorReach, 0.15f, 0.70f);
        float curvePow = Math.max(0.35f, cfg.gradientCurve);

        float[] hSteps = new float[] { 0.0f, splitFrac, 0.68f, 1.0f };
        float[] vTex = new float[] { 1.0f, 1.0f - splitFrac, 0.32f, 0.0f };

        for (int seg = 0; seg < 3; seg++) {
            float tBot = hSteps[seg];
            float tTop = hSteps[seg + 1];

            float bendBot = tBot * tBot * lean;
            float bendTop = tTop * tTop * lean;

            float yBot = y + height * tBot * (1.0f - 0.14f * tBot);
            float yTop = y + height * tTop * (1.0f - 0.14f * tTop);

            float cxBot = x + leanDirX * bendBot;
            float czBot = z + leanDirZ * bendBot;
            float cxTop = x + leanDirX * bendTop;
            float czTop = z + leanDirZ * bendTop;

            float blendBot = computeColorBlend(tBot, splitFrac, reach, curvePow);
            float blendTop = computeColorBlend(tTop, splitFrac, reach, curvePow);

            float crBot = MathHelper.lerp(blendBot, r0, r1);
            float cgBot = MathHelper.lerp(blendBot, g0, g1);
            float cbBot = MathHelper.lerp(blendBot, b0, b1);

            float crTop = MathHelper.lerp(blendTop, r0, r1);
            float cgTop = MathHelper.lerp(blendTop, g0, g1);
            float cbTop = MathHelper.lerp(blendTop, b0, b1);

            float vBot = vTex[seg];
            float vTop = vTex[seg + 1];

            buffer.vertex(cxBot - dx, yBot, czBot - dz).color(crBot, cgBot, cbBot, 1.0f).texture(0.0f, vBot).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(seedX, seedY, height);
            buffer.vertex(cxBot + dx, yBot, czBot + dz).color(crBot, cgBot, cbBot, 1.0f).texture(1.0f, vBot).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(seedX, seedY, height);
            buffer.vertex(cxTop + dx, yTop, czTop + dz).color(crTop, cgTop, cbTop, 1.0f).texture(1.0f, vTop).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(seedX, seedY, height);
            buffer.vertex(cxTop - dx, yTop, czTop - dz).color(crTop, cgTop, cbTop, 1.0f).texture(0.0f, vTop).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(seedX, seedY, height);
        }
    }

    private float computeColorBlend(float h, float rootLock, float reach, float curve) {
        if (h <= rootLock) {
            return 0.0f;
        }
        float norm = (h - rootLock) / Math.max(0.05f, (1.0f - rootLock));
        float scaled = MathHelper.clamp(norm / Math.max(0.25f, reach / 0.70f), 0.0f, 1.0f);
        return (float) Math.pow(scaled, curve);
    }

    private float computeBladeHeightMultiplier(float heightWave, float rScale, float variance) {
        if (variance <= 1.01f) {
            return 0.92f + rScale * 0.16f;
        }
        float varNorm = MathHelper.clamp((variance - 1.0f) / 99.0f, 0.0f, 1.0f);
        float maxSpike = 1.0f + (float) Math.pow(varNorm, 0.75) * 4.5f;
        float waveBoost = MathHelper.lerp(heightWave, 0.68f, 1.0f + varNorm * 1.65f);
        if (rScale > 0.88f) {
            float giantFactor = (rScale - 0.88f) / 0.12f;
            return waveBoost * (1.0f + giantFactor * (maxSpike - 1.0f) * 0.55f);
        }
        return waveBoost * (0.78f + rScale * 0.45f);
    }

    private float[] computeNaturalTipColor(float baseR, float baseG, float baseB, DenseGrassConfig cfg) {
        float[] hsv = rgbToHsv(baseR, baseG, baseB);
        float hueShiftNorm = MathHelper.clamp(cfg.hueShiftDeg / 360.0f, -0.05f, 0.05f);
        float targetHue = MathHelper.clamp(hsv[0] - Math.abs(hueShiftNorm) * 0.55f, 0.21f, 0.34f);
        float targetSat = MathHelper.clamp(hsv[1] * 1.06f, 0.42f, 0.86f);
        float targetVal = MathHelper.clamp(hsv[2] * cfg.tipBrightness * cfg.fieldBrightness * 1.08f, 0.30f, 1.0f);
        return hsvToRgb(targetHue, targetSat, targetVal);
    }
    private void ensureTextures(MinecraftClient client) {
        if (texturesBuilt) {
            return;
        }
        texturesBuilt = true;
        TEX_SILK = registerProceduralBladeTexture(client, "silk_blade_proc", true);
        TEX_RIBBON = registerProceduralBladeTexture(client, "ribbon_blade_proc", false);
    }

    private Identifier registerProceduralBladeTexture(MinecraftClient client, String name, boolean silkTapered) {
        final int w = 128;
        final int h = 512;
        final int margin = 6;
        NativeImage img = new NativeImage(NativeImage.Format.RGBA, w, h, false);

        for (int y = 0; y < h; y++) {
            float v = 1.0f - (y / (float) (h - 1));
            float halfSpan;
            if (silkTapered) {
                float taper = (float) Math.pow(Math.max(0.0f, 1.0f - v), 0.72);
                halfSpan = ((w * 0.5f) - margin) * taper;
            } else {
                float softTip = v > 0.86f ? (float) Math.sqrt(Math.max(0.0f, 1.0f - ((v - 0.86f) / 0.14f))) : 1.0f;
                float baseTaper = 0.82f + 0.18f * Math.min(1.0f, v * 4.0f);
                halfSpan = ((w * 0.5f) - margin) * baseTaper * softTip;
            }

            float centerX = (w - 1) * 0.5f + (float) Math.sin(v * Math.PI * 0.85) * (silkTapered ? 3.5f : 1.8f);

            for (int x = 0; x < w; x++) {
                if (x < margin || x >= w - margin || y < 2 || y >= h - 2) {
                    img.setColor(x, y, 0x00000000);
                    continue;
                }

                float dist = Math.abs(x - centerX);
                float edgeSoftness = 1.6f;
                float alphaF = MathHelper.clamp((halfSpan - dist + edgeSoftness) / edgeSoftness, 0.0f, 1.0f);

                if (alphaF <= 0.01f) {
                    img.setColor(x, y, 0x00000000);
                    continue;
                }

                float normAcross = halfSpan > 0.5f ? MathHelper.clamp(dist / halfSpan, 0.0f, 1.0f) : 0.0f;
                float veinShade = 1.0f - (normAcross * normAcross * 0.14f);
                if (!silkTapered && normAcross < 0.16f) {
                    veinShade = Math.min(1.0f, veinShade + 0.05f);
                }

                int lum = MathHelper.clamp(Math.round(veinShade * 255.0f), 180, 255);
                int alpha = MathHelper.clamp(Math.round(alphaF * 255.0f), 0, 255);
                int abgr = (alpha << 24) | (lum << 16) | (lum << 8) | lum;
                img.setColor(x, y, abgr);
            }
        }

        NativeImageBackedTexture tex = new NativeImageBackedTexture(img);
        tex.bindTexture();
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);

        Identifier id = Identifier.of(MOD_ID, name);
        client.getTextureManager().registerTexture(id, tex);
        return id;
    }
    private static long hash64(long x) {
        x ^= (x >>> 33);
        x *= 0xff51afd7ed558ccdL;
        x ^= (x >>> 33);
        x *= 0xc4ceb9fe1a85ec53L;
        x ^= (x >>> 33);
        return x;
    }

    private static float hash2D(int x, int z) {
        long h = hash64((x * 374761393L) ^ (z * 668265263L));
        return ((h >>> 40) & 0xFFFFFF) / (float) 0xFFFFFF;
    }

    private static float valueNoise2D(float x, float z) {
        int xi = MathHelper.floor(x);
        int zi = MathHelper.floor(z);
        float xf = x - xi;
        float zf = z - zi;
        float u = xf * xf * (3.0f - 2.0f * xf);
        float v = zf * zf * (3.0f - 2.0f * zf);

        float n00 = hash2D(xi, zi);
        float n10 = hash2D(xi + 1, zi);
        float n01 = hash2D(xi, zi + 1);
        float n11 = hash2D(xi + 1, zi + 1);

        float nx0 = MathHelper.lerp(u, n00, n10);
        float nx1 = MathHelper.lerp(u, n01, n11);
        return MathHelper.lerp(v, nx0, nx1);
    }

    private static float[] rgbToHsv(float r, float g, float b) {
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float d = max - min;
        float h = 0f;
        float s = (max == 0f) ? 0f : d / max;
        float v = max;

        if (d != 0f) {
            if (max == r) {
                h = ((g - b) / d + (g < b ? 6f : 0f)) / 6f;
            } else if (max == g) {
                h = ((b - r) / d + 2f) / 6f;
            } else {
                h = ((r - g) / d + 4f) / 6f;
            }
        }
        return new float[] { h, s, v };
    }

    private static float[] hsvToRgb(float h, float s, float v) {
        float r = v, g = v, b = v;
        if (s != 0f) {
            float sector = (h - (float) Math.floor(h)) * 6.0f;
            int i = (int) Math.floor(sector);
            float f = sector - i;
            float p = v * (1.0f - s);
            float q = v * (1.0f - s * f);
            float t = v * (1.0f - s * (1.0f - f));
            switch (i % 6) {
                case 0 -> { r = v; g = t; b = p; }
                case 1 -> { r = q; g = v; b = p; }
                case 2 -> { r = p; g = v; b = t; }
                case 3 -> { r = p; g = q; b = v; }
                case 4 -> { r = t; g = p; b = v; }
                default -> { r = v; g = p; b = q; }
            }
        }
        return new float[] { r, g, b };
    }
}
