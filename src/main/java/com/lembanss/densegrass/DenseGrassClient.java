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
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.color.world.BiomeColors;
import net.minecraft.client.gl.GlUniform;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import org.joml.Matrix4f;

import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public class DenseGrassClient implements ClientModInitializer {

    private static final Identifier TEX_SILK = Identifier.of("densegrass", "dynamic/silk_blade");
    private static final Identifier TEX_RIBBON = Identifier.of("densegrass", "dynamic/ribbon_blade");
    private static boolean texturesBuilt = false;

    private static ShaderProgram grassShader;
    private static VertexBuffer grassVbo;
    private static int builtBladeCount = 0;

    private static final class PendingMesh {
        final BuiltBuffer buffer;
        final BufferAllocator allocator;
        final int bladeCount;
        final float ax, ay, az;

        PendingMesh(BuiltBuffer buffer, BufferAllocator allocator, int bladeCount, float ax, float ay, float az) {
            this.buffer = buffer;
            this.allocator = allocator;
            this.bladeCount = bladeCount;
            this.ax = ax;
            this.ay = ay;
            this.az = az;
        }
    }

    private static final AtomicBoolean isBuilding = new AtomicBoolean(false);
    private static final AtomicReference<PendingMesh> readyMesh = new AtomicReference<>(null);

    private static int lastCenterX = Integer.MIN_VALUE;
    private static int lastCenterY = Integer.MIN_VALUE;
    private static int lastCenterZ = Integer.MIN_VALUE;
    private static float anchorX = 0f, anchorY = 0f, anchorZ = 0f;
    private static int rebuildTimer = 0;
    private static long lastConfigHash = 0L;
    private static boolean lastReplaceVanilla = true;
    private static volatile boolean dirtyFlag = true;

    private static final int[] TERRAIN_SNAP = new int[7 * 5 * 7];
    private static int terrainTick = 0;

    private static final int MAX_PUSH = 16;
    private static final float[] PUSH_BUF = new float[MAX_PUSH * 4];

    private static final int MAX_TRAIL = 64;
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
        CoreShaderRegistrationCallback.EVENT.register(context -> {
            context.register(
                Identifier.of("densegrass", "dense_grass"),
                VertexFormats.POSITION_COLOR_TEXTURE_OVERLAY_LIGHT_NORMAL,
                program -> grassShader = program
            );
        });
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
            builtBladeCount = 0;
            return;
        }

        if (cfg.carvedFootpath && !client.isPaused()) {
            recordFootstep(client.world, client.player);
        }

        int px = MathHelper.floor(client.player.getX());
        int py = MathHelper.floor(client.player.getY());
        int pz = MathHelper.floor(client.player.getZ());

        if (++terrainTick >= 3) {
            terrainTick = 0;
            if (hasTerrainChanged(client.world, px, py, pz)) {
                dirtyFlag = true;
                rebuildTimer = 0;
            }
        }

        long cfgHash = hashConfig(cfg);
        if (rebuildTimer > 0) rebuildTimer--;
        boolean moved = Math.abs(px - lastCenterX) >= 8 || Math.abs(py - lastCenterY) >= 5 || Math.abs(pz - lastCenterZ) >= 8;

        if (!isBuilding.get() && (dirtyFlag || cfgHash != lastConfigHash || (rebuildTimer == 0 && moved))) {
            lastCenterX = px;
            lastCenterY = py;
            lastCenterZ = pz;
            lastConfigHash = cfgHash;
            dirtyFlag = false;
            rebuildTimer = 12;

            final World worldRef = client.world;
            final DenseGrassConfig cfgCopy = cfg.copy();
            isBuilding.set(true);
            CompletableFuture.runAsync(() -> {
                try {
                    buildGrassVboAsync(worldRef, px, py, pz, cfgCopy);
                } finally {
                    isBuilding.set(false);
                }
            });
        }
    }

    private boolean hasTerrainChanged(World world, int px, int py, int pz) {
        boolean changed = false;
        int idx = 0;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -3; dz <= 3; dz++) {
                    MUT_POS.set(px + dx, py + dy, pz + dz);
                    int id = Block.getRawIdFromState(world.getBlockState(MUT_POS));
                    if (TERRAIN_SNAP[idx] != id) {
                        TERRAIN_SNAP[idx] = id;
                        changed = true;
                    }
                    idx++;
                }
            }
        }
        return changed;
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
    private void buildGrassVboAsync(World world, int cx, int cy, int cz, DenseGrassConfig cfg) {
        int radius = MathHelper.clamp(cfg.viewRadiusBlocks, 16, 96);
        int radSq = radius * radius;
        int targetPerBlock = MathHelper.clamp(cfg.strandsPerBlock, 8, 220);
        boolean isWild = cfg.grassStyle == GrassStyle.WILD_MEADOW;
        boolean isBand = cfg.grassStyle == GrassStyle.BANDED_RIBBON;
        float varNorm = MathHelper.clamp((cfg.heightVariance - 1.0f) / 99.0f, 0.0f, 1.0f);
        float reach = MathHelper.clamp(cfg.tipColorReach, 0.0f, 0.70f);
        float curvePow = MathHelper.clamp(cfg.gradientCurve, 0.30f, 3.00f);

        int maxTotalBlades = 180000;
        BufferAllocator allocator = new BufferAllocator(4 * 1024 * 1024);
        BufferBuilder buf = new BufferBuilder(allocator, VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR_TEXTURE_OVERLAY_LIGHT_NORMAL);
        BlockPos.Mutable localPos = new BlockPos.Mutable();
        int blades = 0;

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
                    if (!isValidGrassSurfaceSafe(world, localPos, bx, by, bz)) continue;
                    foundLayers++;
                    if (foundLayers > 2) break;

                    localPos.set(bx, by + 1, bz);
                    boolean hasPetals = world.getBlockState(localPos).isOf(Blocks.PINK_PETALS);

                    int count = distSq > 900 ? Math.max(4, targetPerBlock / 6) : (distSq > 256 ? Math.max(8, targetPerBlock / 3) : targetPerBlock);
                    if (hasPetals) count = Math.max(6, count / 3);
                    long blockHash = hashBlock(bx, by, bz);

                    int clumpCount = Math.max(6, Math.min(10, count / 4));
                    for (int c = 0; c != clumpCount; c++) {
                        long cSeed = mix(blockHash, (c + 1L) * 918273645L);
                        float clumpX = bx - 0.12f + nextFloat(cSeed, 1) * 1.24f;
                        float clumpZ = bz - 0.12f + nextFloat(cSeed, 2) * 1.24f;
                        float clumpRadius = 0.25f + nextFloat(cSeed, 3) * 0.25f;

                        int inClump = (count / clumpCount) + (c == 0 ? (count % clumpCount) : 0);
                        for (int b = 0; b != inClump; b++) {
                            if (blades >= maxTotalBlades) break;
                            long s = mix(cSeed, (b + 1L) * 2654435761L);

                            float rNorm = (nextFloat(s, 1) + nextFloat(s, 2)) * 0.5f;
                            float theta = nextFloat(s, 3) * 6.283185f;
                            float wx = clumpX + MathHelper.cos(theta) * (rNorm * clumpRadius);
                            float wz = clumpZ + MathHelper.sin(theta) * (rNorm * clumpRadius);

                            float heightWave = 0.5f + 0.5f * (MathHelper.sin(wx * 0.28f + wz * 0.22f) * MathHelper.cos(wx * 0.19f - wz * 0.31f));

                            int realBx = MathHelper.floor(wx);
                            int realBz = MathHelper.floor(wz);
                            int realBy = (realBx == bx && realBz == bz) ? by : findNearbyGrassSafe(world, localPos, realBx, by, realBz);
                            if (realBy == Integer.MIN_VALUE) continue;

                            float localX = wx - realBx;
                            float localZ = wz - realBz;
                            if (0.05f > localX && !isValidGrassSurfaceSafe(world, localPos, realBx - 1, realBy, realBz)) wx = realBx + 0.05f;
                            if (localX > 0.95f && !isValidGrassSurfaceSafe(world, localPos, realBx + 1, realBy, realBz)) wx = realBx + 0.95f;
                            if (0.05f > localZ && !isValidGrassSurfaceSafe(world, localPos, realBx, realBy, realBz - 1)) wz = realBz + 0.05f;
                            if (localZ > 0.95f && !isValidGrassSurfaceSafe(world, localPos, realBx, realBy, realBz + 1)) wz = realBz + 0.95f;

                            float ang = nextFloat(s, 4) * 6.283185f;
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
                            float lean = (isWild ? 0.20f : (isBand ? 0.08f : 0.10f)) + nextFloat(s, 9) * 0.12f + extraLean;
                            float phase = nextFloat(s, 10) * 6.283185f;

                            float h = baseH * cfg.strandHeight;
                            float w = baseW * cfg.strandWidth * wMult;
                            float sinA = MathHelper.sin(ang);
                            float cosA = MathHelper.cos(ang);

                            emitOriginalArcBlade(buf, world, localPos, realBx, realBy + 1, realBz,
                                wx - cx, (realBy + 0.96f) - cy, wz - cz,
                                h, w, sinA, cosA, lean, phase, nextFloat(s, 12), reach, curvePow, cfg);
                            blades++;
                        }
                    }
                }
            }
        }

        BuiltBuffer built = buf.endNullable();
        if (built == null || blades == 0) {
            allocator.close();
            return;
        }

        PendingMesh prev = readyMesh.getAndSet(new PendingMesh(built, allocator, blades, cx, cy, cz));
        if (prev != null) {
            prev.buffer.close();
            prev.allocator.close();
        }
    }
    private void emitOriginalArcBlade(BufferBuilder buf, World world, BlockPos.Mutable pos, int bx, int by, int bz,
                                      float relX, float relY, float relZ,
                                      float h, float w, float sinA, float cosA,
                                      float lean, float phase, float shadeVar,
                                      float reach, float curvePow, DenseGrassConfig cfg) {
        pos.set(bx, by, bz);
        int grassCol = cfg.biomeColorSync ? BiomeColors.getGrassColor(world, pos) : 0x7CBD6B;

        float r = ((grassCol >> 16) & 0xFF) / 255.0f;
        float g = ((grassCol >> 8) & 0xFF) / 255.0f;
        float b = (grassCol & 0xFF) / 255.0f;

        float shade = 1.0f;
        if (cfg.shaderShadowSync) {
            shade = 0.62f + (world.getLightLevel(LightType.SKY, pos) / 15.0f) * 0.38f;
        }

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

        float bendX = cosA * lean * 0.65f * h;
        float bendZ = sinA * lean * 0.65f * h;

        float lockEnd = 1.0f - reach;
        float f1 = 0.36f;
        float f2 = 0.72f;
        float m1 = lockEnd >= f1 ? 0.0f : (float) Math.pow((f1 - lockEnd) / Math.max(0.01f, reach), curvePow);
        float m2 = lockEnd >= f2 ? 0.0f : (float) Math.pow((f2 - lockEnd) / Math.max(0.01f, reach), curvePow);

        float rA = r0 + (r1 - r0) * m1, gA = g0 + (g1 - g0) * m1, bA = b0 + (b1 - b0) * m1;
        float rB = r0 + (r1 - r0) * m2, gB = g0 + (g1 - g0) * m2, bB = b0 + (b1 - b0) * m2;

        float x1 = relX + bendX * 0.14f, y1 = relY + h * f1, z1 = relZ + bendZ * 0.14f;
        float x2 = relX + bendX * 0.50f, y2 = relY + h * f2, z2 = relZ + bendZ * 0.50f;
        float x3 = relX + bendX,         y3 = relY + h,      z3 = relZ + bendZ;

        int light = 0x00F000F0;

        buf.vertex(relX - px, relY, relZ - pz).color(r0, g0, b0, 1.0f).texture(0.05f, 0.98f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(phase, 0f, h);
        buf.vertex(relX + px, relY, relZ + pz).color(r0, g0, b0, 1.0f).texture(0.95f, 0.98f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(phase, 0f, h);
        buf.vertex(x1 + px, y1, z1 + pz).color(rA, gA, bA, 1.0f).texture(0.95f, 0.64f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(phase, 0f, h);
        buf.vertex(x1 - px, y1, z1 - pz).color(rA, gA, bA, 1.0f).texture(0.05f, 0.64f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(phase, 0f, h);

        buf.vertex(x1 - px, y1, z1 - pz).color(rA, gA, bA, 1.0f).texture(0.05f, 0.64f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(phase, 0f, h);
        buf.vertex(x1 + px, y1, z1 + pz).color(rA, gA, bA, 1.0f).texture(0.95f, 0.64f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(phase, 0f, h);
        buf.vertex(x2 + px, y2, z2 + pz).color(rB, gB, bB, 1.0f).texture(0.95f, 0.28f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(phase, 0f, h);
        buf.vertex(x2 - px, y2, z2 - pz).color(rB, gB, bB, 1.0f).texture(0.05f, 0.28f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(phase, 0f, h);

        buf.vertex(x2 - px, y2, z2 - pz).color(rB, gB, bB, 1.0f).texture(0.05f, 0.28f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(phase, 0f, h);
        buf.vertex(x2 + px, y2, z2 + pz).color(rB, gB, bB, 1.0f).texture(0.95f, 0.28f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(phase, 0f, h);
        buf.vertex(x3 + px, y3, z3 + pz).color(r1, g1, b1, 1.0f).texture(0.95f, 0.02f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(phase, 0f, h);
        buf.vertex(x3 - px, y3, z3 - pz).color(r1, g1, b1, 1.0f).texture(0.05f, 0.02f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(phase, 0f, h);
    }

    private boolean isValidGrassSurfaceSafe(World world, BlockPos.Mutable pos, int bx, int y, int bz) {
        pos.set(bx, y, bz);
        BlockState ground = world.getBlockState(pos);
        if (!ground.isOf(Blocks.GRASS_BLOCK) && !ground.isOf(Blocks.MOSS_BLOCK)) return false;

        pos.set(bx, y + 1, bz);
        if (world.getLightLevel(LightType.SKY, pos) == 0 && !world.isSkyVisible(pos)) return false;
        BlockState above = world.getBlockState(pos);
        if (!above.getFluidState().isEmpty()) return false;
        return above.isAir() || above.isOf(Blocks.SHORT_GRASS) || above.isOf(Blocks.TALL_GRASS)
                || above.isOf(Blocks.FERN) || above.isOf(Blocks.LARGE_FERN) || above.isOf(Blocks.PINK_PETALS);
    }

    private int findNearbyGrassSafe(World world, BlockPos.Mutable pos, int bx, int baseY, int bz) {
        for (int dy = 1; dy >= -1; dy--) {
            if (isValidGrassSurfaceSafe(world, pos, bx, baseY + dy, bz)) return baseY + dy;
        }
        return Integer.MIN_VALUE;
    }
    private void onRenderWorld(WorldRenderContext context) {
        PendingMesh mesh = readyMesh.getAndSet(null);
        if (mesh != null) {
            if (grassVbo == null) {
                grassVbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
            }
            grassVbo.bind();
            grassVbo.upload(mesh.buffer);
            VertexBuffer.unbind();
            mesh.allocator.close();
            builtBladeCount = mesh.bladeCount;
            anchorX = mesh.ax;
            anchorY = mesh.ay;
            anchorZ = mesh.az;
        }

        DenseGrassConfig cfg = DenseGrassConfig.get();
        MinecraftClient client = MinecraftClient.getInstance();
        if (!cfg.enabled || grassVbo == null || builtBladeCount == 0 || grassShader == null || context.world() == null || context.camera() == null) {
            return;
        }

        Vec3d cam = context.camera().getPos();
        float maxR = MathHelper.clamp(cfg.viewRadiusBlocks, 16, 96);
        long nowTick = context.world().getTime();
        float tSec = (nowTick + context.tickCounter().getTickDelta(false)) * 0.05f;
        float speed = cfg.rippleSpeed * 3.8f;
        float strength = cfg.rippleStrength;
        float flutter = cfg.tipFlutter * 0.14f;
        float sheenStr = cfg.windSheen;
        float stepPush = cfg.trampleForce;
        boolean isBand = cfg.grassStyle == GrassStyle.BANDED_RIBBON;

        int pushCount = fillPushPoints(client, nowTick, cfg);

        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableCull();
        RenderSystem.disableBlend();
        RenderSystem.setShaderTexture(0, isBand ? TEX_RIBBON : TEX_SILK);
        GlStateManager._texParameter(GlConst.GL_TEXTURE_2D, GlConst.GL_TEXTURE_WRAP_S, GlConst.GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GlConst.GL_TEXTURE_2D, GlConst.GL_TEXTURE_WRAP_T, GlConst.GL_CLAMP_TO_EDGE);
        RenderSystem.setShader(() -> grassShader);

        GlUniform uCam = grassShader.getUniform("uCameraPos");
        if (uCam != null) {
            uCam.set((float) (cam.x - anchorX), (float) (cam.y - anchorY), (float) (cam.z - anchorZ));
        }

        GlUniform uWind = grassShader.getUniform("uWindParams");
        if (uWind != null) {
            uWind.set(tSec, speed, strength, flutter);
        }

        GlUniform uExtra = grassShader.getUniform("uWindExtra");
        if (uExtra != null) {
            uExtra.set(sheenStr, maxR, stepPush, (float) pushCount);
        }

        GlUniform uPush = grassShader.getUniform("uPushPoints");
        if (uPush != null) {
            uPush.set(PUSH_BUF);
        }

        Matrix4f modelView = new Matrix4f(context.positionMatrix());
        modelView.translate((float) (anchorX - cam.x), (float) (anchorY - cam.y), (float) (anchorZ - cam.z));

        grassVbo.bind();
        grassVbo.draw(modelView, context.projectionMatrix(), grassShader);
        VertexBuffer.unbind();

        RenderSystem.enableCull();
    }

    private int fillPushPoints(MinecraftClient client, long nowTick, DenseGrassConfig cfg) {
        Arrays.fill(PUSH_BUF, 0f);
        if (!cfg.carvedFootpath || client.player == null || client.world == null) return 0;

        int count = 0;
        PUSH_BUF[0] = (float) (client.player.getX() - anchorX);
        PUSH_BUF[1] = (float) (client.player.getY() - anchorY);
        PUSH_BUF[2] = (float) (client.player.getZ() - anchorZ);
        PUSH_BUF[3] = MathHelper.clamp(client.player.getWidth() * 0.65f + 0.18f, 0.40f, 1.15f);
        count++;

        Box scan = client.player.getBoundingBox().expand(16.0, 4.0, 16.0);
        for (Entity e : client.world.getOtherEntities(client.player, scan)) {
            if (count >= MAX_PUSH) break;
            if (e instanceof LivingEntity le && le.isAlive()) {
                int base = count * 4;
                PUSH_BUF[base] = (float) (le.getX() - anchorX);
                PUSH_BUF[base + 1] = (float) (le.getY() - anchorY);
                PUSH_BUF[base + 2] = (float) (le.getZ() - anchorZ);
                PUSH_BUF[base + 3] = MathHelper.clamp(le.getWidth() * 0.65f + 0.15f, 0.35f, 1.15f);
                count++;
            } else if (e instanceof ItemEntity) {
                int base = count * 4;
                PUSH_BUF[base] = (float) (e.getX() - anchorX);
                PUSH_BUF[base + 1] = (float) (e.getY() - anchorY);
                PUSH_BUF[base + 2] = (float) (e.getZ() - anchorZ);
                PUSH_BUF[base + 3] = 0.34f;
                count++;
            }
        }

        float recTicks = Math.max(10.0f, cfg.pathRecoverySec * 20.0f);
        float pathRad = MathHelper.clamp(cfg.pathWidth, 0.25f, 1.10f);
        for (int step = 1; step <= MAX_TRAIL && count < MAX_PUSH; step++) {
            int t = (trailIdx - step + MAX_TRAIL) % MAX_TRAIL;
            long age = nowTick - TR_TICK[t];
            if (TR_TICK[t] == 0 || age < 0 || age > recTicks) continue;
            float life = 1.0f - (age / recTicks);
            int base = count * 4;
            PUSH_BUF[base] = TR_X[t] - anchorX;
            PUSH_BUF[base + 1] = TR_Y[t] - anchorY;
            PUSH_BUF[base + 2] = TR_Z[t] - anchorZ;
            PUSH_BUF[base + 3] = pathRad * (0.45f + 0.55f * life);
            count++;
        }

        return count;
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
