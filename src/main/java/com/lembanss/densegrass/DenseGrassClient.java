package com.lembanss.densegrass;

import com.lembanss.densegrass.config.DenseGrassConfig;
import com.lembanss.densegrass.config.DenseGrassConfig.GrassStyle;
import com.mojang.blaze3d.platform.GlConst;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.color.world.BiomeColors;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.gl.Uniform;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.render.*;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import org.joml.Matrix4f;
import java.util.Arrays;

public class DenseGrassClient implements ClientModInitializer {

    private static final Identifier TEX_SILK = Identifier.of("densegrass", "dynamic/silk_blade");
    private static final Identifier TEX_RIBBON = Identifier.of("densegrass", "dynamic/ribbon_blade");
    private static boolean texturesBuilt = false;

    private static ShaderProgram grassShader = null;
    private static VertexBuffer grassVbo = null;
    private static int vboVertexCount = 0;
    private static float meshAnchorX = 0.0f, meshAnchorY = 0.0f, meshAnchorZ = 0.0f;

    private static int lastCenterX = Integer.MIN_VALUE;
    private static int lastCenterY = Integer.MIN_VALUE;
    private static int lastCenterZ = Integer.MIN_VALUE;
    private static long lastConfigHash = 0L;
    private static long lastTerrainSig = 0L;
    private static int blockCheckTimer = 0;
    private static boolean lastReplaceVanilla = true;
    private static volatile boolean dirtyFlag = true;
    private static final int MAX_PUSH = 64;
    private static final float[] PUSH_DATA = new float[MAX_PUSH * 4];

    private static final int MAX_TRAIL = 48;
    private static final float[] TR_X = new float[MAX_TRAIL];
    private static final float[] TR_Y = new float[MAX_TRAIL];
    private static final float[] TR_Z = new float[MAX_TRAIL];
    private static final long[] TR_TICK = new long[MAX_TRAIL];
    private static int trailIdx = 0;
    private static double prevStepX = 0.0, prevStepZ = 0.0;

    private static final BlockPos.Mutable MUT_POS = new BlockPos.Mutable();

    public static void markDirty() {
        dirtyFlag = true;
    }

    @Override
    public void onInitializeClient() {
        DenseGrassConfig.load();
        CoreShaderRegistrationCallback.EVENT.register(ctx -> ctx.register(
                Identifier.of("densegrass", "core/dense_grass"),
                VertexFormats.POSITION_TEXTURE_COLOR_NORMAL,
                program -> grassShader = program
        ));
        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
        WorldRenderEvents.AFTER_ENTITIES.register(this::onRenderWorld);
    }

    private static void ensureBladeTextures(MinecraftClient client) {
        if (texturesBuilt || client.getTextureManager() == null) return;
        texturesBuilt = true;

        int w = 128, h = 512;
        NativeImage silkImg = new NativeImage(w, h, false);
        NativeImage ribImg = new NativeImage(w, h, false);
        float cx = (w - 1) * 0.5f;
        float maxHalf = w * 0.5f - 8.0f;

        for (int y = 0; y != h; y++) {
            float t = 1.0f - (y / (float) (h - 1));
            float silkHalfW = maxHalf * (float) Math.pow(Math.max(0.0f, 1.0f - t), 0.72);
            float ribHalfW = maxHalf * (0.94f - 0.50f * (float) Math.pow(t, 1.15));
            int ribLum = (int) (226 + 29 * t);

            for (int x = 0; x != w; x++) {
                float dist = Math.abs(x - cx);
                if (x >= 6 && w - 6 > x && y >= 6 && silkHalfW >= dist) {
                    int glow = (int) (240 + 15 * Math.max(0.0f, 1.0f - dist / Math.max(1.0f, silkHalfW)));
                    silkImg.setColor(x, y, (0xFF << 24) | (glow << 16) | (glow << 8) | glow);
                } else {
                    silkImg.setColor(x, y, 0x00000000);
                }

                if (x >= 6 && w - 6 > x && y >= 6 && ribHalfW >= dist) {
                    int ribCenter = Math.min(255, ribLum + (int) (8 * Math.max(0.0f, 1.0f - dist / Math.max(1.0f, ribHalfW))));
                    ribImg.setColor(x, y, (0xFF << 24) | (ribCenter << 16) | (ribCenter << 8) | ribCenter);
                } else {
                    ribImg.setColor(x, y, 0x00000000);
                }
            }
        }
        client.getTextureManager().registerTexture(TEX_SILK, new NativeImageBackedTexture(silkImg));
        client.getTextureManager().registerTexture(TEX_RIBBON, new NativeImageBackedTexture(ribImg));
    }
    private void onClientTick(MinecraftClient client) {
        if (client.world == null || client.player == null) return;
        ensureBladeTextures(client);
        DenseGrassConfig cfg = DenseGrassConfig.get();

        if (cfg.replaceVanillaGrass != lastReplaceVanilla) {
            lastReplaceVanilla = cfg.replaceVanillaGrass;
            if (client.worldRenderer != null) client.worldRenderer.reload();
        }

        if (!cfg.enabled) {
            vboVertexCount = 0;
            return;
        }

        int px = MathHelper.floor(client.player.getX());
        int py = MathHelper.floor(client.player.getY());
        int pz = MathHelper.floor(client.player.getZ());

        if (!client.isPaused()) {
            if (cfg.carvedFootpath) {
                recordFootstep(client.world, client.player);
            }
            if (cfg.windParticles && cfg.rippleStrength > 0.15f) {
                spawnWindParticles(client.world, px, py, pz, cfg);
            }
        }

        updatePushPoints(client.world, client.player, cfg);

        if (--blockCheckTimer <= 0) {
            blockCheckTimer = 4;
            long sig = sampleLocalTerrain(client.world, px, py, pz);
            if (sig != lastTerrainSig) {
                lastTerrainSig = sig;
                dirtyFlag = true;
            }
        }

        long cfgHash = hashConfig(cfg);
        int moveStep = Math.max(6, Math.min(14, cfg.viewRadiusBlocks / 5));
        boolean moved = Math.abs(px - lastCenterX) >= moveStep || Math.abs(py - lastCenterY) >= 6 || Math.abs(pz - lastCenterZ) >= moveStep;

        if (dirtyFlag || cfgHash != lastConfigHash || moved) {
            rebuildGpuMesh(client.world, px, py, pz, cfg);
            lastCenterX = px;
            lastCenterY = py;
            lastCenterZ = pz;
            lastConfigHash = cfgHash;
            lastTerrainSig = sampleLocalTerrain(client.world, px, py, pz);
            dirtyFlag = false;
        }
    }

    private long sampleLocalTerrain(World world, int cx, int cy, int cz) {
        long h = 1469598103934665603L;
        for (int dx = -8; dx <= 8; dx += 2) {
            for (int dz = -8; dz <= 8; dz += 2) {
                for (int dy = -3; dy <= 4; dy++) {
                    MUT_POS.set(cx + dx, cy + dy, cz + dz);
                    BlockState st = world.getBlockState(MUT_POS);
                    if (st.isOf(Blocks.GRASS_BLOCK) || st.isOf(Blocks.MOSS_BLOCK) || st.isOf(Blocks.PINK_PETALS)) {
                        h = (h ^ ((cx + dx) * 73856093L ^ (cy + dy) * 19349663L ^ (cz + dz) * 83492791L)) * 1099511628211L;
                    }
                }
            }
        }
        return h;
    }
    private void spawnWindParticles(World world, int px, int py, int pz, DenseGrassConfig cfg) {
        Random rnd = world.getRandom();
        int tries = cfg.rippleStrength > 1.0f ? 2 : 1;
        for (int i = 0; i != tries; i++) {
            if (rnd.nextFloat() > 0.35f) continue;
            int bx = px + rnd.nextBetween(-14, 14);
            int bz = pz + rnd.nextBetween(-14, 14);
            for (int dy = 4; dy >= -4; dy--) {
                int y = py + dy;
                if (isValidGrassSurface(world, bx, y, bz)) {
                    double vx = 0.08 * cfg.rippleSpeed;
                    double vz = 0.05 * cfg.rippleSpeed;
                    world.addParticle(
                            new BlockStateParticleEffect(ParticleTypes.FALLING_DUST, Blocks.GRASS_BLOCK.getDefaultState()),
                            bx + rnd.nextDouble(), y + 1.15 + rnd.nextDouble() * 0.4, bz + rnd.nextDouble(),
                            vx, 0.02, vz
                    );
                    break;
                }
            }
        }
    }

    private void recordFootstep(World world, LivingEntity player) {
        double x = player.getX();
        double z = player.getZ();
        double dSq = (x - prevStepX) * (x - prevStepX) + (z - prevStepZ) * (z - prevStepZ);
        if (0.04 > dSq) return;

        TR_X[trailIdx] = (float) x;
        TR_Y[trailIdx] = (float) player.getY();
        TR_Z[trailIdx] = (float) z;
        TR_TICK[trailIdx] = world.getTime();
        trailIdx = (trailIdx + 1) % MAX_TRAIL;
        prevStepX = x;
        prevStepZ = z;
    }

    private void updatePushPoints(World world, LivingEntity player, DenseGrassConfig cfg) {
        Arrays.fill(PUSH_DATA, 0.0f);
        if (!cfg.carvedFootpath) return;

        int slot = 0;
        PUSH_DATA[slot * 4] = (float) player.getX();
        PUSH_DATA[slot * 4 + 1] = (float) player.getY();
        PUSH_DATA[slot * 4 + 2] = (float) player.getZ();
        PUSH_DATA[slot * 4 + 3] = 1.25f;
        slot++;

        Box scan = player.getBoundingBox().expand(16.0, 4.0, 16.0);
        for (Entity e : world.getOtherEntities(player, scan)) {
            if (slot >= 16) break;
            if (e instanceof LivingEntity le && le.isAlive()) {
                PUSH_DATA[slot * 4] = (float) le.getX();
                PUSH_DATA[slot * 4 + 1] = (float) le.getY();
                PUSH_DATA[slot * 4 + 2] = (float) le.getZ();
                PUSH_DATA[slot * 4 + 3] = MathHelper.clamp(le.getWidth() * 1.1f, 0.65f, 1.5f);
                slot++;
            } else if (e instanceof ItemEntity) {
                PUSH_DATA[slot * 4] = (float) e.getX();
                PUSH_DATA[slot * 4 + 1] = (float) e.getY();
                PUSH_DATA[slot * 4 + 2] = (float) e.getZ();
                PUSH_DATA[slot * 4 + 3] = 0.55f;
                slot++;
            }
        }

        long now = world.getTime();
        float recTicks = Math.max(10.0f, cfg.pathRecoverySec * 20.0f);
        for (int t = 0; t != MAX_TRAIL && slot < MAX_PUSH; t++) {
            long age = now - TR_TICK[t];
            if (0 > age || age > recTicks || TR_TICK[t] == 0L) continue;
            float fade = 1.0f - (age / recTicks);
            PUSH_DATA[slot * 4] = TR_X[t];
            PUSH_DATA[slot * 4 + 1] = TR_Y[t];
            PUSH_DATA[slot * 4 + 2] = TR_Z[t];
            PUSH_DATA[slot * 4 + 3] = fade * 1.15f;
            slot++;
        }
    }
    private void rebuildGpuMesh(World world, int cx, int cy, int cz, DenseGrassConfig cfg) {
        int radius = MathHelper.clamp(cfg.viewRadiusBlocks, 16, 96);
        int radSq = radius * radius;
        int targetPerBlock = MathHelper.clamp(cfg.strandsPerBlock, 8, 220);
        boolean isWild = cfg.grassStyle == GrassStyle.WILD_MEADOW;
        boolean isBand = cfg.grassStyle == GrassStyle.BANDED_RIBBON;
        float varNorm = MathHelper.clamp((cfg.heightVariance - 1.0f) / 99.0f, 0.0f, 1.0f);
        float reach = MathHelper.clamp(cfg.tipColorReach, 0.0f, 0.70f);
        float curvePow = MathHelper.clamp(cfg.gradientCurve, 0.30f, 3.00f);

        float distScaleBudget = radius > 56 ? (56.0f * 56.0f) / (radius * (float) radius) : 1.0f;
        int effectivePerBlock = Math.max(8, Math.round(targetPerBlock * distScaleBudget));

        BufferBuilder buf = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR_NORMAL);
        int bladesBuilt = 0;
        final int maxMeshBlades = 650000;

        for (int ox = -radius; ox <= radius; ox++) {
            for (int oz = -radius; oz <= radius; oz++) {
                int distSq = ox * ox + oz * oz;
                if (distSq > radSq) continue;

                int bx = cx + ox;
                int bz = cz + oz;
                if (!world.isChunkLoaded(bx >> 4, bz >> 4)) continue;

                if (cfg.meadowSparsity > 0.005f) {
                    float patch = hashFloat(bx >> 2, 17, bz >> 2);
                    if (cfg.meadowSparsity > patch) continue;
                }

                int foundLayers = 0;
                for (int dy = 20; dy >= -20; dy--) {
                    int by = cy + dy;
                    if (!isValidGrassSurface(world, bx, by, bz)) continue;
                    foundLayers++;
                    if (foundLayers > 2) break;

                    MUT_POS.set(bx, by + 1, bz);
                    boolean hasPetals = world.getBlockState(MUT_POS).isOf(Blocks.PINK_PETALS);

                    int count = distSq > 1600 ? Math.max(3, effectivePerBlock / 7)
                            : (distSq > 484 ? Math.max(6, effectivePerBlock / 3) : effectivePerBlock);
                    if (hasPetals) count = Math.max(5, count / 3);
                    long blockHash = hashBlock(bx, by, bz);

                    int clumpCount = Math.max(5, Math.min(9, count / 4));
                    for (int c = 0; c != clumpCount; c++) {
                        long cSeed = mix(blockHash, (c + 1L) * 918273645L);
                        float clumpX = bx - 0.12f + nextFloat(cSeed, 1) * 1.24f;
                        float clumpZ = bz - 0.12f + nextFloat(cSeed, 2) * 1.24f;
                        float clumpRadius = 0.25f + nextFloat(cSeed, 3) * 0.25f;

                        int inClump = (count / clumpCount) + (c == 0 ? (count % clumpCount) : 0);
                        for (int b = 0; b != inClump; b++) {
                            if (bladesBuilt >= maxMeshBlades) break;
                            long s = mix(cSeed, (b + 1L) * 2654435761L);

                            float rNorm = (nextFloat(s, 1) + nextFloat(s, 2)) * 0.5f;
                            float theta = nextFloat(s, 3) * 6.283185f;
                            float wx = clumpX + MathHelper.cos(theta) * (rNorm * clumpRadius);
                            float wz = clumpZ + MathHelper.sin(theta) * (rNorm * clumpRadius);

                            int realBx = MathHelper.floor(wx);
                            int realBz = MathHelper.floor(wz);
                            int realBy = (realBx == bx && realBz == bz) ? by : findNearbyGrass(world, realBx, by, realBz);
                            if (realBy == Integer.MIN_VALUE) continue;

                            float localX = wx - realBx;
                            float localZ = wz - realBz;
                            if (0.05f > localX && !isValidGrassSurface(world, realBx - 1, realBy, realBz)) wx = realBx + 0.05f;
                            if (localX > 0.95f && !isValidGrassSurface(world, realBx + 1, realBy, realBz)) wx = realBx + 0.95f;
                            if (0.05f > localZ && !isValidGrassSurface(world, realBx, realBy, realBz - 1)) wz = realBz + 0.05f;
                            if (localZ > 0.95f && !isValidGrassSurface(world, realBx, realBy, realBz + 1)) wz = realBz + 0.95f;

                            float heightWave = 0.5f + 0.5f * (MathHelper.sin(wx * 0.28f + wz * 0.22f) * MathHelper.cos(wx * 0.19f - wz * 0.31f));
                            float waveScale = 1.0f + (heightWave - 0.5f) * (varNorm * 2.2f);
                            float baseH = (0.44f + nextFloat(s, 5) * 0.20f) * Math.max(0.18f, waveScale);
                            float wMult = 1.0f;
                            float extraLean = 0.0f;

                            if (varNorm > 0.05f && 0.14f > nextFloat(s, 6)) {
                                baseH *= (1.25f + nextFloat(s, 7) * (varNorm * 1.6f));
                                wMult = 1.12f;
                                extraLean = 0.10f + nextFloat(s, 8) * 0.12f;
                            }
                            if (isWild) baseH *= (1.15f + nextFloat(s, 13) * 0.25f);

                            float baseW = isBand ? 0.048f : (isWild ? 0.056f : 0.064f);
                            float h = baseH * cfg.strandHeight;
                            float w = baseW * cfg.strandWidth * wMult;
                            float ang = nextFloat(s, 4) * 6.283185f;
                            float leanNorm = MathHelper.clamp(((isWild ? 0.20f : (isBand ? 0.08f : 0.10f)) + nextFloat(s, 9) * 0.12f + extraLean) / 0.45f, 0.0f, 1.0f);
                            float phaseNorm = nextFloat(s, 10);

                            emitGpuBlade(buf, world, realBx, realBy + 1, realBz, wx - cx, (realBy + 0.96f) - cy, wz - cz,
                                    h, w, MathHelper.sin(ang), MathHelper.cos(ang), phaseNorm, leanNorm, nextFloat(s, 12), reach, curvePow, distSq > 144, cfg);
                            bladesBuilt++;
                        }
                    }
                }
            }
        }

        if (grassVbo != null) {
            grassVbo.close();
            grassVbo = null;
        }
        vboVertexCount = bladesBuilt * 4;
        if (bladesBuilt > 0) {
            grassVbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
            grassVbo.bind();
            grassVbo.upload(buf.end());
            VertexBuffer.unbind();
            meshAnchorX = cx;
            meshAnchorY = cy;
            meshAnchorZ = cz;
        }
    }
    private void emitGpuBlade(BufferBuilder buf, World world, int bx, int by, int bz,
                              float rx, float ry, float rz, float h, float w, float sinA, float cosA,
                              float phaseNorm, float leanNorm, float shadeVar, float reach, float curvePow,
                              boolean farLod, DenseGrassConfig cfg) {
        MUT_POS.set(bx, by, bz);
        int grassCol = cfg.biomeColorSync ? BiomeColors.getGrassColor(world, MUT_POS) : 0x7CBD6B;

        float r = ((grassCol >> 16) & 0xFF) / 255.0f;
        float g = ((grassCol >> 8) & 0xFF) / 255.0f;
        float b = (grassCol & 0xFF) / 255.0f;

        float shade = cfg.shaderShadowSync ? (0.62f + (world.getLightLevel(LightType.SKY, MUT_POS) / 15.0f) * 0.38f) : 1.0f;
        float bladeShade = 0.88f + shadeVar * 0.18f;

        float r0 = r * 0.66f * shade * bladeShade;
        float g0 = g * 0.70f * shade * bladeShade;
        float b0 = b * 0.62f * shade * bladeShade;

        float warmShift = (shadeVar - 0.5f) * Math.min(0.10f, cfg.hueShiftDeg / 350.0f);
        float bright = Math.min(1.10f, cfg.fieldBrightness * (0.95f + (cfg.tipBrightness - 1.0f) * 0.35f)) * shade * bladeShade;
        float r1 = MathHelper.clamp((r * (1.0f + warmShift)) * bright, 0.0f, 1.0f);
        float g1 = MathHelper.clamp((g * (1.0f + Math.abs(warmShift) * 0.45f)) * bright, 0.0f, 1.0f);
        float b1 = MathHelper.clamp((b * (1.0f - warmShift * 0.5f)) * bright, 0.0f, 1.0f);

        float px = -sinA * w;
        float pz = cosA * w;

        if (farLod) {
            buf.vertex(rx - px, ry, rz - pz).texture(0.05f, 0.98f).color(r0, g0, b0, 1.0f).normal(phaseNorm, leanNorm, h);
            buf.vertex(rx + px, ry, rz + pz).texture(0.95f, 0.98f).color(r0, g0, b0, 1.0f).normal(phaseNorm, leanNorm, h);
            buf.vertex(rx + px, ry + h, rz + pz).texture(0.95f, 0.02f).color(r1, g1, b1, 1.0f).normal(phaseNorm, leanNorm, h);
            buf.vertex(rx - px, ry + h, rz - pz).texture(0.05f, 0.02f).color(r1, g1, b1, 1.0f).normal(phaseNorm, leanNorm, h);
            return;
        }

        float lockEnd = 1.0f - reach;
        float fMid = 0.58f;
        float m = lockEnd >= fMid ? 0.0f : (float) Math.pow((fMid - lockEnd) / Math.max(0.01f, reach), curvePow);
        float rM = r0 + (r1 - r0) * m;
        float gM = g0 + (g1 - g0) * m;
        float bM = b0 + (b1 - b0) * m;

        float ym = ry + h * fMid;
        float yt = ry + h;

        buf.vertex(rx - px, ry, rz - pz).texture(0.05f, 0.98f).color(r0, g0, b0, 1.0f).normal(phaseNorm, leanNorm, h);
        buf.vertex(rx + px, ry, rz + pz).texture(0.95f, 0.98f).color(r0, g0, b0, 1.0f).normal(phaseNorm, leanNorm, h);
        buf.vertex(rx + px, ym, rz + pz).texture(0.95f, 0.42f).color(rM, gM, bM, 1.0f).normal(phaseNorm, leanNorm, h);
        buf.vertex(rx - px, ym, rz - pz).texture(0.05f, 0.42f).color(rM, gM, bM, 1.0f).normal(phaseNorm, leanNorm, h);

        buf.vertex(rx - px, ym, rz - pz).texture(0.05f, 0.42f).color(rM, gM, bM, 1.0f).normal(phaseNorm, leanNorm, h);
        buf.vertex(rx + px, ym, rz + pz).texture(0.95f, 0.42f).color(rM, gM, bM, 1.0f).normal(phaseNorm, leanNorm, h);
        buf.vertex(rx + px, yt, rz + pz).texture(0.95f, 0.02f).color(r1, g1, b1, 1.0f).normal(phaseNorm, leanNorm, h);
        buf.vertex(rx - px, yt, rz - pz).texture(0.05f, 0.02f).color(r1, g1, b1, 1.0f).normal(phaseNorm, leanNorm, h);
    }
    private void onRenderWorld(WorldRenderContext context) {
        DenseGrassConfig cfg = DenseGrassConfig.get();
        if (!cfg.enabled || grassVbo == null || vboVertexCount == 0 || grassShader == null || context.world() == null || context.camera() == null) return;

        Vec3d cam = context.camera().getPos();
        float camX = (float) cam.x, camY = (float) cam.y, camZ = (float) cam.z;

        long nowTick = context.world().getTime();
        float tSec = (nowTick + context.tickCounter().getTickDelta(false)) * 0.05f;

        // دوران اتجاه الرياح ببطء شديد وسلاسة عبر الزمن بدون ما يحس اللاعب
        float windAngle = tSec * 0.045f + 0.55f;
        float windDirX = MathHelper.cos(windAngle);
        float windDirZ = MathHelper.sin(windAngle);

        MatrixStack matrices = context.matrixStack();
        matrices.push();
        matrices.translate(meshAnchorX - camX, meshAnchorY - camY, meshAnchorZ - camZ);
        Matrix4f mvMat = matrices.peek().getPositionMatrix();
        Matrix4f projMat = context.projectionMatrix();

        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.disableBlend();
        boolean isBand = cfg.grassStyle == GrassStyle.BANDED_RIBBON;
        RenderSystem.setShaderTexture(0, isBand ? TEX_RIBBON : TEX_SILK);
        GlStateManager._texParameter(GlConst.GL_TEXTURE_2D, GlConst.GL_TEXTURE_WRAP_S, GlConst.GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GlConst.GL_TEXTURE_2D, GlConst.GL_TEXTURE_WRAP_T, GlConst.GL_CLAMP_TO_EDGE);

        Uniform uCam = grassShader.getUniform("uCamPos");
        if (uCam != null) uCam.set(meshAnchorX, meshAnchorY, meshAnchorZ);

        Uniform uTime = grassShader.getUniform("uTime");
        if (uTime != null) uTime.set(tSec);

        Uniform uWindDir = grassShader.getUniform("uWindDir");
        if (uWindDir != null) uWindDir.set(windDirX, windDirZ);

        Uniform uWindParams = grassShader.getUniform("uWindParams");
        if (uWindParams != null) {
            uWindParams.set(cfg.rippleSpeed * 3.6f, cfg.rippleStrength, cfg.tipFlutter * 0.14f, cfg.windSheen);
        }

        Uniform uViewParams = grassShader.getUniform("uViewParams");
        if (uViewParams != null) {
            uViewParams.set((float) cfg.viewRadiusBlocks, cfg.carvedFootpath ? cfg.trampleForce : 0.0f, cfg.pathWidth, 0.0f);
        }

        Uniform uPush = grassShader.getUniform("uPushPoints");
        if (uPush != null) uPush.set(PUSH_DATA);

        grassVbo.bind();
        grassVbo.draw(mvMat, projMat, grassShader);
        VertexBuffer.unbind();

        RenderSystem.enableCull();
        matrices.pop();
    }
    private boolean isValidGrassSurface(World world, int bx, int y, int bz) {
        MUT_POS.set(bx, y, bz);
        BlockState ground = world.getBlockState(MUT_POS);
        if (!ground.isOf(Blocks.GRASS_BLOCK) && !ground.isOf(Blocks.MOSS_BLOCK)) return false;

        MUT_POS.set(bx, y + 1, bz);
        if (world.getLightLevel(LightType.SKY, MUT_POS) == 0 && !world.isSkyVisible(MUT_POS)) return false;
        BlockState above = world.getBlockState(MUT_POS);
        if (!above.getFluidState().isEmpty()) return false;
        return above.isAir() || above.isOf(Blocks.SHORT_GRASS) || above.isOf(Blocks.TALL_GRASS)
                || above.isOf(Blocks.FERN) || above.isOf(Blocks.LARGE_FERN) || above.isOf(Blocks.PINK_PETALS);
    }

    private int findNearbyGrass(World world, int bx, int baseY, int bz) {
        for (int dy = 1; dy >= -1; dy--) {
            if (isValidGrassSurface(world, bx, baseY + dy, bz)) return baseY + dy;
        }
        return Integer.MIN_VALUE;
    }

    private static long hashConfig(DenseGrassConfig cfg) {
        long h = 1469598103934665603L;
        h = (h ^ (cfg.enabled ? 1 : 0)) * 1099511628211L;
        h = (h ^ cfg.grassStyle.ordinal()) * 1099511628211L;
        h = (h ^ cfg.strandsPerBlock) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.strandHeight)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.strandWidth)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.heightVariance)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.meadowSparsity)) * 1099511628211L;
        h = (h ^ cfg.viewRadiusBlocks) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.tipColorReach)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.fieldBrightness)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.tipBrightness)) * 1099511628211L;
        h = (h ^ cfg.hueShiftDeg) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.gradientCurve)) * 1099511628211L;
        h = (h ^ (cfg.biomeColorSync ? 1 : 0)) * 1099511628211L;
        h = (h ^ (cfg.shaderShadowSync ? 1 : 0)) * 1099511628211L;
        return h;
    }

    private static long hashBlock(int x, int y, int z) {
        return mix(x * 341873128712L + z * 132897987541L + y * 42317861L, 0x9E3779B97F4A7C15L);
    }

    private static long mix(long a, long b) {
        long z = (a ^ b);
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static float nextFloat(long seed, int salt) {
        return ((mix(seed, salt * 0x517CC1B727220A95L) >>> 40) & 0xFFFFFF) / (float) 0x1000000;
    }

    private static float hashFloat(int x, int y, int z) {
        return nextFloat(hashBlock(x, y, z), 99);
    }
}
