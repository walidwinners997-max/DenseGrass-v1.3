package com.lembanss.densegrass;

import com.lembanss.densegrass.config.DenseGrassConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.color.world.BiomeColors;
import net.minecraft.client.render.*;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.entity.Entity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.List;

public class DenseGrassClient implements ClientModInitializer {

    private static final int MAX_BLADES = 260000;
    private static int activeBlades = 0;

    private static final float[] B_X = new float[MAX_BLADES];
    private static final float[] B_Y = new float[MAX_BLADES];
    private static final float[] B_Z = new float[MAX_BLADES];
    private static final float[] B_H = new float[MAX_BLADES];
    private static final float[] B_SIN = new float[MAX_BLADES];
    private static final float[] B_COS = new float[MAX_BLADES];
    private static final float[] B_HASH = new float[MAX_BLADES];
    private static final float[] B_R0 = new float[MAX_BLADES];
    private static final float[] B_G0 = new float[MAX_BLADES];
    private static final float[] B_B0 = new float[MAX_BLADES];
    private static final float[] B_RTOP = new float[MAX_BLADES];
    private static final float[] B_GTOP = new float[MAX_BLADES];
    private static final float[] B_BTOP = new float[MAX_BLADES];
    private static final byte[] B_PAT = new byte[MAX_BLADES];
    private static class TrailNode {
        final float x, y, z, dirX, dirZ;
        final long timeMs;
        TrailNode(float x, float y, float z, float dirX, float dirZ, long timeMs) {
            this.x = x; this.y = y; this.z = z;
            this.dirX = dirX; this.dirZ = dirZ;
            this.timeMs = timeMs;
        }
    }

    private static class LeafParticle {
        float x, y, z, vx, vy, vz, rot, rotSpeed, scale;
        float r, g, b;
        int age, maxAge;
    }

    private static Identifier LEAF_TEX_ID = null;
    private static final List<TrailNode> TRAIL_NODES = new ArrayList<>();
    private static final List<LeafParticle> LEAF_PARTICLES = new ArrayList<>();

    private static int lastBuildX = Integer.MAX_VALUE;
    private static int lastBuildZ = Integer.MAX_VALUE;
    private static int lastConfigHash = 0;
    private static boolean forceRebuild = false;
    private static double fluidTime = 14.2;
    private static long lastNanoTime = 0L;
    private static double lastPlayerX = 0.0;
    private static double lastPlayerZ = 0.0;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.world == null || client.player == null) {
                activeBlades = 0;
                TRAIL_NODES.clear();
                LEAF_PARTICLES.clear();
                return;
            }
            DenseGrassConfig cfg = DenseGrassConfig.get();
            if (!cfg.enabled) {
                activeBlades = 0;
                TRAIL_NODES.clear();
                LEAF_PARTICLES.clear();
                return;
            }

            int cfgHash = computeConfigHash(cfg);
            int px = client.player.getBlockX();
            int pz = client.player.getBlockZ();
            int moveDist = Math.abs(px - lastBuildX) + Math.abs(pz - lastBuildZ);

            if (activeBlades == 0 || forceRebuild || cfgHash != lastConfigHash || moveDist >= 10) {
                lastBuildX = px;
                lastBuildZ = pz;
                lastConfigHash = cfgHash;
                forceRebuild = false;
                rebuildBladeField(client, cfg);
            }
            updateTrails(client, cfg);
            updateParticles(client, cfg);
        });

        WorldRenderEvents.AFTER_ENTITIES.register(this::renderDenseGrass);
    }
    private static int computeConfigHash(DenseGrassConfig cfg) {
        int h = cfg.strandsPerBlock * 31 + Float.floatToIntBits(cfg.meadowSparsity);
        h = h * 31 + Float.floatToIntBits(cfg.strandHeight);
        h = h * 31 + Float.floatToIntBits(cfg.heightVariance);
        h = h * 31 + Float.floatToIntBits(cfg.strandWidth);
        h = h * 31 + cfg.viewRadiusBlocks;
        h = h * 31 + (cfg.replaceVanillaGrass ? 1 : 0);
        h = h * 31 + Float.floatToIntBits(cfg.fieldBrightness);
        h = h * 31 + cfg.leafHueShiftDeg;
        h = h * 31 + Float.floatToIntBits(cfg.rootTintMult);
        h = h * 31 + Float.floatToIntBits(cfg.tipGlowMult);
        h = h * 31 + Float.floatToIntBits(cfg.gradientCurve);
        h = h * 31 + (cfg.shaderShadowSync ? 1 : 0);
        h = h * 31 + (cfg.grassType != null ? cfg.grassType.ordinal() : 0);
        return h;
    }

    private static float hash2D(int x, int z) {
        int n = x * 374761393 + z * 668265263;
        n = (n ^ (n >> 13)) * 1274126177;
        return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0f;
    }

    private void rebuildBladeField(MinecraftClient client, DenseGrassConfig cfg) {
        int idx = 0;
        BlockPos pPos = client.player.getBlockPos();

        int radius = Math.max(16, Math.min(128, cfg.viewRadiusBlocks));
        float maxDist = radius;
        float maxDistSq = maxDist * maxDist;
        float meltStart = maxDist * 0.72f;
        float meltRange = maxDist - meltStart;

        int minX = pPos.getX() - radius;
        int maxX = pPos.getX() + radius;
        int minZ = pPos.getZ() - radius;
        int maxZ = pPos.getZ() + radius;
        int minY = Math.max(client.world.getBottomY(), pPos.getY() - 18);
        int maxY = Math.min(client.world.getTopY() - 1, pPos.getY() + 18);

        boolean isWild = (cfg.grassType == DenseGrassConfig.GrassType.WILD_MEADOW);
        float baseH = cfg.strandHeight * (isWild ? 1.24f : 1.00f);
        float sparsity = MathHelper.clamp(cfg.meadowSparsity, 0.0f, 0.98f);
        float bright = cfg.fieldBrightness * (cfg.shaderShadowSync ? 0.82f : 1.00f);
        float hueShiftRad = (cfg.leafHueShiftDeg / 180.0f) * 3.14159f;
        float rootMult = cfg.rootTintMult;
        float tipMult = cfg.tipGlowMult;
        float gradPow = Math.max(0.20f, cfg.gradientCurve);

        BlockPos.Mutable mPos = new BlockPos.Mutable();
        for (int x = minX; x != maxX + 1; x++) {
            float dx = (x + 0.5f) - pPos.getX();
            for (int z = minZ; z != maxZ + 1; z++) {
                float dz = (z + 0.5f) - pPos.getZ();
                float distSq = dx * dx + dz * dz;
                if (distSq > maxDistSq) continue;

                if (sparsity > 0.01f) {
                    float sparseField = (MathHelper.sin(x * 0.17f + z * 0.13f) + MathHelper.cos(x * 0.11f - z * 0.19f)) * 0.25f + 0.5f;
                    if (sparsity > sparseField) continue;
                }
                for (int y = maxY; y != minY - 1; y--) {
                    mPos.set(x, y, z);
                    BlockState state = client.world.getBlockState(mPos);
                    if (state.isOf(Blocks.GRASS_BLOCK)) {
                        mPos.set(x, y + 1, z);
                        BlockState above = client.world.getBlockState(mPos);
                        boolean validTop = (above.isAir() && above.getFluidState().isEmpty())
                            || (cfg.replaceVanillaGrass && (above.isOf(Blocks.SHORT_GRASS) || above.isOf(Blocks.TALL_GRASS)));
                        if (validTop) {
                            float dist = MathHelper.sqrt(distSq);
                            float horizon = 1.0f;
                            if (dist > meltStart && meltRange > 0.001f) {
                                float ht = (dist - meltStart) / meltRange;
                                horizon = MathHelper.clamp(1.0f - (ht * ht * (3.0f - 2.0f * ht)), 0.0f, 1.0f);
                            }

                            float distScale = 1.0f / (1.0f + (dist * 0.055f));
                            int count = Math.max(1, Math.min(240, (int) (cfg.strandsPerBlock * distScale * horizon)));

                            for (int k = 0; k != count; k++) {
                                if (idx >= MAX_BLADES) {
                                    activeBlades = idx;
                                    return;
                                }
                                float u = hash2D(x * 197 + k * 53, z * 233 - k * 29);
                                float v = hash2D(x * 251 - k * 37, z * 179 + k * 61);

                                float wx = (x + 0.5f) + ((u - 0.5f) * 1.80f);
                                float wz = (z + 0.5f) + ((v - 0.5f) * 1.80f);
                                float wy = y + 1.0f;

                                int realBX = MathHelper.floor(wx);
                                int realBZ = MathHelper.floor(wz);
                                mPos.set(realBX, y, realBZ);
                                if (!client.world.getBlockState(mPos).isOf(Blocks.GRASS_BLOCK)) continue;

                                mPos.set(realBX, y + 1, realBZ);
                                BlockState realAbove = client.world.getBlockState(mPos);
                                boolean realSpaceClear = (realAbove.isAir() && realAbove.getFluidState().isEmpty())
                                    || (cfg.replaceVanillaGrass && (realAbove.isOf(Blocks.SHORT_GRASS) || realAbove.isOf(Blocks.TALL_GRASS)));
                                if (!realSpaceClear) continue;

                                float localX = wx - realBX;
                                float localZ = wz - realBZ;
                                float wallMargin = 0.14f;
                                if (localX < wallMargin) {
                                    mPos.set(realBX - 1, y + 1, realBZ);
                                    if (!client.world.getBlockState(mPos).getCollisionShape(client.world, mPos).isEmpty()) continue;
                                } else if (localX > 1.0f - wallMargin) {
                                    mPos.set(realBX + 1, y + 1, realBZ);
                                    if (!client.world.getBlockState(mPos).getCollisionShape(client.world, mPos).isEmpty()) continue;
                                }
                                if (localZ < wallMargin) {
                                    mPos.set(realBX, y + 1, realBZ - 1);
                                    if (!client.world.getBlockState(mPos).getCollisionShape(client.world, mPos).isEmpty()) continue;
                                } else if (localZ > 1.0f - wallMargin) {
                                    mPos.set(realBX, y + 1, realBZ + 1);
                                    if (!client.world.getBlockState(mPos).getCollisionShape(client.world, mPos).isEmpty()) continue;
                                }

                                mPos.set(realBX, y, realBZ);
                                int color = BiomeColors.getGrassColor(client.world, mPos);
                                float rBlock = ((color >> 16) & 255) / 255.0f;
                                float gBlock = ((color >> 8) & 255) / 255.0f;
                                float bBlock = (color & 255) / 255.0f;

                                float bHash = hash2D((int) (wx * 53.0f + k * 11), (int) (wz * 53.0f - k * 13));
                                float shadeHash = hash2D((int) (wx * 97.0f - k * 19), (int) (wz * 97.0f + k * 23));

                                float macroPatch = (MathHelper.sin(wx * 0.28f + wz * 0.21f)
                                    + MathHelper.cos(wx * 0.19f - wz * 0.31f)) * 0.25f + 0.5f;
                                float combinedVar = MathHelper.clamp(macroPatch * 0.65f + (bHash * bHash) * 0.55f, 0.0f, 1.0f);

                                float varRatio = MathHelper.clamp(cfg.heightVariance / 3.00f, 0.0f, 1.0f);
                                float minMult = MathHelper.lerp(varRatio, 1.0f, 0.14f);
                                float maxMult = MathHelper.lerp(varRatio, 1.0f, 4.50f);
                                float h = baseH * MathHelper.lerp(combinedVar, minMult, maxMult) * horizon;
                                if (0.04f > h) continue;

                                float ang = bHash * 6.283185f;
                                float hShift = (bHash - 0.5f) * hueShiftRad;
                                float bladeContrast = 0.84f + shadeHash * 0.32f;

                                float rootAO = 0.88f * rootMult * bright * bladeContrast;
                                float rBase = MathHelper.clamp(rBlock * rootAO, 0.0f, 1.0f);
                                float gBase = MathHelper.clamp(gBlock * rootAO, 0.0f, 1.0f);
                                float bBase = MathHelper.clamp(bBlock * rootAO, 0.0f, 1.0f);

                                float curveFactor = (float) Math.pow(0.75f, 1.0f / gradPow);
                                float topShade = bladeContrast * bright * 1.12f;
                                float rTop = MathHelper.clamp((rBlock * tipMult * curveFactor + hShift * 0.25f) * topShade, 0.0f, 1.0f);
                                float gTop = MathHelper.clamp((gBlock * tipMult * curveFactor - Math.abs(hShift) * 0.06f) * topShade, 0.0f, 1.0f);
                                float bTop = MathHelper.clamp((bBlock * tipMult * 0.85f * curveFactor) * topShade, 0.0f, 1.0f);

                                B_X[idx] = wx;
                                B_Y[idx] = wy;
                                B_Z[idx] = wz;
                                B_H[idx] = h;
                                B_SIN[idx] = MathHelper.sin(ang);
                                B_COS[idx] = MathHelper.cos(ang);
                                B_HASH[idx] = bHash;
                                B_R0[idx] = rBase;
                                B_G0[idx] = gBase;
                                B_B0[idx] = bBase;
                                B_RTOP[idx] = rTop;
                                B_GTOP[idx] = gTop;
                                B_BTOP[idx] = bTop;
                                B_PAT[idx] = (byte) (((int) (bHash * 30.0f)) % 3);
                                idx++;
                            }
                        }
                        break;
                    }
                }
            }
        }
        activeBlades = idx;
    }
    private void updateTrails(MinecraftClient client, DenseGrassConfig cfg) {
        long now = System.currentTimeMillis();
        long maxAgeMs = (long) (cfg.recoveryTimeSec * 1000.0f);
        for (int i = TRAIL_NODES.size() - 1; i != -1; i--) {
            if ((now - TRAIL_NODES.get(i).timeMs) > maxAgeMs) {
                TRAIL_NODES.remove(i);
            }
        }
        if (!cfg.physicsEnabled || client.player == null) return;

        double px = client.player.getX();
        double py = client.player.getY();
        double pz = client.player.getZ();
        double dx = px - lastPlayerX;
        double dz = pz - lastPlayerZ;
        double moveSq = dx * dx + dz * dz;

        if (moveSq > 0.025) {
            float dist = MathHelper.sqrt((float) moveSq);
            TRAIL_NODES.add(new TrailNode((float) px, (float) py, (float) pz, (float) (dx / dist), (float) (dz / dist), now));
            lastPlayerX = px;
            lastPlayerZ = pz;
            if (TRAIL_NODES.size() > 90) {
                TRAIL_NODES.remove(0);
            }
        }
    }

    private static void ensureLeafTexture(MinecraftClient client) {
        if (LEAF_TEX_ID != null) return;
        NativeImage img = new NativeImage(16, 16, true);
        for (int y = 0; y != 16; y++) {
            float fy = y / 15.0f;
            float centerX = 7.5f + MathHelper.sin(fy * 3.14159f) * 2.5f;
            float halfW = (1.0f - Math.abs(fy - 0.45f) * 1.4f) * 3.8f;
            for (int x = 0; x != 16; x++) {
                float dx = Math.abs(x - centerX);
                if (halfW > dx) {
                    int shade = (int) (220 + (1.0f - (dx / Math.max(0.5f, halfW))) * 35);
                    int abgr = (255 << 24) | (shade << 16) | (shade << 8) | shade;
                    img.setColor(x, y, abgr);
                } else {
                    img.setColor(x, y, 0);
                }
            }
        }
        NativeImageBackedTexture tex = new NativeImageBackedTexture(img);
        LEAF_TEX_ID = client.getTextureManager().registerDynamicTexture("densegrass_leaf", tex);
    }

    private void updateParticles(MinecraftClient client, DenseGrassConfig cfg) {
        for (int i = LEAF_PARTICLES.size() - 1; i != -1; i--) {
            LeafParticle p = LEAF_PARTICLES.get(i);
            p.age++;
            if (p.age >= p.maxAge) {
                LEAF_PARTICLES.remove(i);
                continue;
            }
            p.x += p.vx;
            p.y += p.vy + MathHelper.sin(p.age * 0.25f) * 0.014f;
            p.z += p.vz;
            p.vy -= 0.0007f;
            p.rot += p.rotSpeed;
        }

        int maxAllowed = Math.max(0, cfg.maxParticles);
        if (!cfg.windParticles || cfg.particleRate <= 0 || maxAllowed <= 0 || activeBlades <= 0) return;
        if (LEAF_PARTICLES.size() >= maxAllowed) return;

        int bursts = Math.max(1, maxAllowed / 20);
        float spawnChance = Math.min(1.0f, (cfg.particleRate / 220.0f) * (client.world.isRaining() ? 1.5f : 1.0f));

        for (int b = 0; b != bursts; b++) {
            if (LEAF_PARTICLES.size() >= maxAllowed) break;
            if (client.world.random.nextFloat() > spawnChance) continue;

            int pick = -1;
            for (int attempt = 0; attempt != 15; attempt++) {
                int candidate = client.world.random.nextInt(activeBlades);
                double dSq = (B_X[candidate] - client.player.getX()) * (B_X[candidate] - client.player.getX())
                           + (B_Z[candidate] - client.player.getZ()) * (B_Z[candidate] - client.player.getZ());
                if (dSq <= 500.0) {
                    pick = candidate;
                    break;
                }
            }
            if (pick == -1) continue;

            float t = (float) fluidTime;
            float wAngle = 0.55f + MathHelper.sin(t * 0.11f) * 0.32f + MathHelper.cos(t * 0.043f) * 0.24f;
            LeafParticle lp = new LeafParticle();
            lp.x = B_X[pick];
            lp.y = B_Y[pick] + 0.45f;
            lp.z = B_Z[pick];
            float spd = 0.045f + (cfg.breezeForce / 1000.0f) * 0.11f;
            lp.vx = MathHelper.cos(wAngle) * spd;
            lp.vz = MathHelper.sin(wAngle) * spd;
            lp.vy = 0.018f + client.world.random.nextFloat() * 0.020f;
            lp.rot = client.world.random.nextFloat() * 6.28f;
            lp.rotSpeed = (client.world.random.nextFloat() - 0.5f) * 0.22f;
            lp.scale = 0.12f + client.world.random.nextFloat() * 0.05f;
            lp.r = Math.min(1.0f, B_RTOP[pick] * 1.15f);
            lp.g = Math.min(1.0f, B_GTOP[pick] * 1.15f);
            lp.b = Math.min(1.0f, B_BTOP[pick] * 1.15f);
            lp.age = 0;
            lp.maxAge = 70 + client.world.random.nextInt(40);
            LEAF_PARTICLES.add(lp);
        }
    }
    private void renderDenseGrass(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        DenseGrassConfig cfg = DenseGrassConfig.get();
        if (!cfg.enabled || activeBlades == 0 || client.world == null || client.player == null) return;

        float rainMult = client.world.isRaining() ? 1.35f : 1.0f;

        long nowNano = System.nanoTime();
        if (lastNanoTime != 0L && cfg.breezeSpeedCap > 0.001f) {
            double dt = Math.min(0.05, (nowNano - lastNanoTime) / 1_000_000_000.0);
            fluidTime += dt * cfg.breezeSpeedCap * 1.65 * rainMult;
        }
        lastNanoTime = nowNano;

        float t = (float) fluidTime;
        Vec3d cam = context.camera().getPos();
        float camX = (float) cam.x;
        float camY = (float) cam.y;
        float camZ = (float) cam.z;
        Vector3f lookDir = context.camera().getHorizontalPlane();
        Matrix4f baseMatrix = context.matrixStack().peek().getPositionMatrix();

        float maxDist = Math.max(16.0f, (float) cfg.viewRadiusBlocks);
        float maxDistSq = maxDist * maxDist;

        boolean isRibbon = (cfg.grassType == DenseGrassConfig.GrassType.BANDED_RIBBON);
        boolean isWild = (cfg.grassType == DenseGrassConfig.GrassType.WILD_MEADOW);
        float baseW = 0.115f * cfg.strandWidth * (isRibbon ? 1.18f : 1.00f);
        float leanFactor = isWild ? 0.14f : 0.06f;
        float windStr = (cfg.breezeForce / 380.0f) * rainMult;
        float cellScale = 0.26f - (cfg.waveLength / 1000.0f) * 0.18f;
        float springAmp = (0.10f + (cfg.tipFlutter / 1000.0f) * 0.42f) * rainMult;

        List<Entity> nearbyEntities = cfg.physicsEnabled ? client.world.getOtherEntities(null,
            new Box(cam.x - 16, cam.y - 6, cam.z - 16, cam.x + 16, cam.y + 6, cam.z + 16)) : List.of();
        List<Entity> allEntities = new ArrayList<>(nearbyEntities);
        if (cfg.physicsEnabled && !allEntities.contains(client.player)) {
            allEntities.add(client.player);
        }

        long nowMs = System.currentTimeMillis();
        long durMs = Math.max(100L, (long) (cfg.recoveryTimeSec * 1000.0f));
        float pushMult = (cfg.trampleForce / 1000.0f) * 1.85f;

        float[] jointCurve = {0.06f, 0.24f, 0.55f, 1.00f};
        BlockPos.Mutable wallPos = new BlockPos.Mutable();

        BufferBuilder buf = null;
        for (int i = 0; i != activeBlades; i++) {
            float wx = B_X[i];
            float wy = B_Y[i];
            float wz = B_Z[i];

            float dx = wx - camX;
            float dz = wz - camZ;
            float distSq = dx * dx + dz * dz;
            if (distSq > maxDistSq) continue;

            if (distSq > 16.0f && -3.0f > (dx * lookDir.x + dz * lookDir.z)) continue;

            if (324.0f > distSq) {
                int bx = MathHelper.floor(wx);
                int by = MathHelper.floor(wy - 0.5f);
                int bz = MathHelper.floor(wz);
                wallPos.set(bx, by, bz);
                if (!client.world.getBlockState(wallPos).isOf(Blocks.GRASS_BLOCK)) {
                    forceRebuild = true;
                    continue;
                }
                wallPos.set(bx, by + 1, bz);
                BlockState aboveNow = client.world.getBlockState(wallPos);
                boolean clearNow = (aboveNow.isAir() && aboveNow.getFluidState().isEmpty())
                    || (cfg.replaceVanillaGrass && (aboveNow.isOf(Blocks.SHORT_GRASS) || aboveNow.isOf(Blocks.TALL_GRASS)));
                if (!clearNow) {
                    forceRebuild = true;
                    continue;
                }
            }
            float h = B_H[i];
            float sinA = B_SIN[i];
            float cosA = B_COS[i];
            float bHash = B_HASH[i];

            float cleanLean = leanFactor * h;
            float baseLeanX = cosA * cleanLean;
            float baseLeanZ = sinA * cleanLean;

            float sx = wx * cellScale;
            float sz = wz * cellScale;
            float warpX = sx + MathHelper.sin(sz * 1.35f + t * 0.85f) * 0.75f + MathHelper.cos(sx * 0.90f - t * 0.65f) * 0.55f;
            float warpZ = sz + MathHelper.cos(sx * 1.35f - t * 0.80f) * 0.75f + MathHelper.sin(sz * 0.90f + t * 0.70f) * 0.55f;

            float eddyX = MathHelper.sin(warpX * 1.85f - t * 1.45f) * MathHelper.cos(warpZ * 1.65f + t * 0.95f);
            float eddyZ = MathHelper.cos(warpX * 1.65f + t * 1.05f) * MathHelper.sin(warpZ * 1.85f - t * 1.35f);

            float dirX = 0.28f + eddyX * 0.85f;
            float dirZ = 0.18f + eddyZ * 0.85f;
            float pushMag = windStr * h;

            float springPhase = t * (2.3f + bHash * 1.2f) + bHash * 6.283185f + (wx + wz) * 0.35f;
            float springSwing = MathHelper.sin(springPhase) * springAmp * h;
            float perpX = -sinA * springSwing;
            float perpZ = cosA * springSwing;

            float waveGradient = 0.5f + 0.5f * MathHelper.sin(wx * 0.14f + wz * 0.11f - t * 1.15f);
            float bladeStiffness = 0.65f + (waveGradient * 0.50f) + (bHash * 0.20f);

            float effectivePush = pushMag * 0.78f * bladeStiffness;
            float effectiveSpring = bladeStiffness;

            float tipX = baseLeanX + dirX * effectivePush + perpX * effectiveSpring;
            float tipZ = baseLeanZ + dirZ * effectivePush + perpZ * effectiveSpring;

            if (cfg.physicsEnabled && 256.0f > distSq) {
                for (int e = 0; e != allEntities.size(); e++) {
                    Entity ent = allEntities.get(e);
                    float ex = wx - (float) ent.getX();
                    float ez = wz - (float) ent.getZ();
                    float ey = Math.abs(wy - (float) ent.getY());
                    float eDistSq = ex * ex + ez * ez;
                    if (1.4f > ey && 0.85f > eDistSq && eDistSq > 0.0001f) {
                        float eDist = MathHelper.sqrt(eDistSq);
                        float push = (1.0f - (eDist / 0.92f)) * h * pushMult * 1.15f;
                        float px = (ex / eDist) * push;
                        float pz = (ez / eDist) * push;
                        tipX = px + (dirX * effectivePush + perpX * effectiveSpring) * 0.45f;
                        tipZ = pz + (dirZ * effectivePush + perpZ * effectiveSpring) * 0.45f;
                        h *= Math.max(0.28f, 1.0f - push * 0.42f);
                    }
                }

                for (int tr = 0; tr != TRAIL_NODES.size(); tr++) {
                    TrailNode node = TRAIL_NODES.get(tr);
                    float tx = wx - node.x;
                    float tz = wz - node.z;
                    float ty = Math.abs(wy - node.y);
                    float tDistSq = tx * tx + tz * tz;
                    if (1.2f > ty && 0.65f > tDistSq) {
                        float ageRatio = 1.0f - MathHelper.clamp((float) (nowMs - node.timeMs) / (float) durMs, 0.0f, 1.0f);
                        float remain = ageRatio * ageRatio;
                        float radial = 1.0f - (MathHelper.sqrt(tDistSq) / 0.81f);
                        float trPush = remain * radial * h * pushMult * 0.95f;
                        tipX += node.dirX * trPush;
                        tipZ += node.dirZ * trPush;
                        h *= Math.max(0.25f, 1.0f - trPush * 0.45f);
                    }
                }
            }

            if (625.0f > distSq) {
                int checkY = MathHelper.floor(wy + h * 0.55f);
                wallPos.set(MathHelper.floor(wx + tipX), checkY, MathHelper.floor(wz));
                if (!client.world.getBlockState(wallPos).getCollisionShape(client.world, wallPos).isEmpty()) {
                    tipX *= 0.12f;
                }
                wallPos.set(MathHelper.floor(wx), checkY, MathHelper.floor(wz + tipZ));
                if (!client.world.getBlockState(wallPos).getCollisionShape(client.world, wallPos).isEmpty()) {
                    tipZ *= 0.12f;
                }
            }
            if (buf == null) {
                RenderSystem.enableDepthTest();
                RenderSystem.disableCull();
                RenderSystem.disableBlend();
                RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
                RenderSystem.setShader(GameRenderer::getPositionColorProgram);
                buf = Tessellator.getInstance().begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_COLOR);
            }

            float rx = wx - camX;
            float ry = wy - camY;
            float rz = wz - camZ;

            float farWiden = 1.0f + Math.min(0.65f, distSq * 0.00035f);
            float halfW = baseW * 0.52f * farWiden;
            float sX = -sinA * halfW;
            float sZ = cosA * halfW;

            float bendSq = tipX * tipX + tipZ * tipZ;
            float droop = Math.min(h * 0.32f, bendSq * 0.26f);

            float r0 = B_R0[i];
            float g0 = B_G0[i];
            float b0 = B_B0[i];

            float waveSheen = Math.max(0.0f, (eddyX + eddyZ) * 0.5f) * 0.22f;
            float rTop = MathHelper.clamp(B_RTOP[i] + waveSheen * 0.85f, 0.0f, 1.0f);
            float gTop = MathHelper.clamp(B_GTOP[i] + waveSheen * 1.15f, 0.0f, 1.0f);
            float bTop = MathHelper.clamp(B_BTOP[i] + waveSheen * 0.35f, 0.0f, 1.0f);

            if (isRibbon) {
                int pat = B_PAT[i];
                float[] bandMult = (pat == 0)
                    ? new float[]{0.94f, 1.02f, 1.10f, 1.18f}
                    : ((pat == 1)
                        ? new float[]{0.96f, 1.08f, 0.98f, 1.15f}
                        : new float[]{0.92f, 1.00f, 1.14f, 1.06f});

                float prevX = rx, prevY = ry, prevZ = rz;
                float rRibbon = MathHelper.lerp(0.35f, r0, rTop);
                float gRibbon = MathHelper.lerp(0.35f, g0, gTop);
                float bRibbon = MathHelper.lerp(0.35f, b0, bTop);

                for (int s = 1; s != 5; s++) {
                    float frac = s * 0.25f;
                    float curve = jointCurve[s - 1];
                    float curX = rx + tipX * curve;
                    float curY = ry + h * frac - droop * curve;
                    float curZ = rz + tipZ * curve;

                    float m = bandMult[s - 1];
                    float cR = MathHelper.clamp(rRibbon * m, 0.0f, 1.0f);
                    float cG = MathHelper.clamp(gRibbon * m, 0.0f, 1.0f);
                    float cB = MathHelper.clamp(bRibbon * m, 0.0f, 1.0f);

                    buf.vertex(baseMatrix, prevX - sX, prevY, prevZ - sZ).color(cR, cG, cB, 1.0f);
                    buf.vertex(baseMatrix, prevX + sX, prevY, prevZ + sZ).color(cR, cG, cB, 1.0f);
                    buf.vertex(baseMatrix, curX + sX, curY, curZ + sZ).color(cR, cG, cB, 1.0f);

                    buf.vertex(baseMatrix, prevX - sX, prevY, prevZ - sZ).color(cR, cG, cB, 1.0f);
                    buf.vertex(baseMatrix, curX + sX, curY, curZ + sZ).color(cR, cG, cB, 1.0f);
                    buf.vertex(baseMatrix, curX - sX, curY, curZ - sZ).color(cR, cG, cB, 1.0f);

                    prevX = curX; prevY = curY; prevZ = curZ;
                }
            } else {
                float prevX = rx, prevY = ry, prevZ = rz;
                float prevSX = sX, prevSZ = sZ;
                float prevR = r0, prevG = g0, prevB = b0;

                for (int s = 1; s != 5; s++) {
                    float frac = s * 0.25f;
                    float curve = jointCurve[s - 1];
                    float curX = rx + tipX * curve;
                    float curY = ry + h * frac - droop * curve;
                    float curZ = rz + tipZ * curve;
                    float wProf = Math.max(0.0f, 1.0f - frac);
                    float curSX = sX * wProf;
                    float curSZ = sZ * wProf;

                    float colorMix = MathHelper.clamp((frac - 0.25f) / 0.75f, 0.0f, 1.0f);
                    float cR = MathHelper.lerp(colorMix, r0, rTop);
                    float cG = MathHelper.lerp(colorMix, g0, gTop);
                    float cB = MathHelper.lerp(colorMix, b0, bTop);

                    if (s == 4) {
                        buf.vertex(baseMatrix, prevX - prevSX, prevY, prevZ - prevSZ).color(prevR, prevG, prevB, 1.0f);
                        buf.vertex(baseMatrix, prevX + prevSX, prevY, prevZ + prevSZ).color(prevR, prevG, prevB, 1.0f);
                        buf.vertex(baseMatrix, curX, curY, curZ).color(cR, cG, cB, 1.0f);
                    } else {
                        buf.vertex(baseMatrix, prevX - prevSX, prevY, prevZ - prevSZ).color(prevR, prevG, prevB, 1.0f);
                        buf.vertex(baseMatrix, prevX + prevSX, prevY, prevZ + prevSZ).color(prevR, prevG, prevB, 1.0f);
                        buf.vertex(baseMatrix, curX + curSX, curY, curZ + curSZ).color(cR, cG, cB, 1.0f);

                        buf.vertex(baseMatrix, prevX - prevSX, prevY, prevZ - prevSZ).color(prevR, prevG, prevB, 1.0f);
                        buf.vertex(baseMatrix, curX + curSX, curY, curZ + curSZ).color(cR, cG, cB, 1.0f);
                        buf.vertex(baseMatrix, curX - curSX, curY, curZ - curSZ).color(cR, cG, cB, 1.0f);
                    }

                    prevX = curX; prevY = curY; prevZ = curZ;
                    prevSX = curSX; prevSZ = curSZ;
                    prevR = cR; prevG = cG; prevB = cB;
                }
            }
        }

        if (buf != null) {
            BuiltBuffer built = buf.endNullable();
            if (built != null) {
                BufferRenderer.drawWithGlobalProgram(built);
            }
            RenderSystem.enableCull();
        }

        if (!LEAF_PARTICLES.isEmpty()) {
            ensureLeafTexture(client);
            renderLeafParticles(baseMatrix, cam, context);
        }
    }

    private void renderLeafParticles(Matrix4f matrix, Vec3d cam, WorldRenderContext context) {
        if (LEAF_TEX_ID == null) return;
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.setShaderTexture(0, LEAF_TEX_ID);
        RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);

        BufferBuilder pBuf = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
        float yaw = context.camera().getYaw() * 0.01745329f;
        float rightX = MathHelper.cos(yaw);
        float rightZ = MathHelper.sin(yaw);

        for (int i = 0; i != LEAF_PARTICLES.size(); i++) {
            LeafParticle p = LEAF_PARTICLES.get(i);
            float rx = (float) (p.x - cam.x);
            float ry = (float) (p.y - cam.y);
            float rz = (float) (p.z - cam.z);

            float c = MathHelper.cos(p.rot) * p.scale;
            float s = MathHelper.sin(p.rot) * p.scale;
            float ux = rightX * c;
            float uz = rightZ * c;
            float vy = p.scale;
            float alpha = 1.0f - ((float) p.age / (float) p.maxAge);

            pBuf.vertex(matrix, rx - ux, ry - vy + s, rz - uz).texture(0.0f, 1.0f).color(p.r, p.g, p.b, alpha);
            pBuf.vertex(matrix, rx + ux, ry - vy - s, rz + uz).texture(1.0f, 1.0f).color(p.r, p.g, p.b, alpha);
            pBuf.vertex(matrix, rx + ux, ry + vy - s, rz + uz).texture(1.0f, 0.0f).color(p.r, p.g, p.b, alpha);
            pBuf.vertex(matrix, rx - ux, ry + vy + s, rz - uz).texture(0.0f, 0.0f).color(p.r, p.g, p.b, alpha);
        }

        BuiltBuffer pBuilt = pBuf.endNullable();
        if (pBuilt != null) {
            BufferRenderer.drawWithGlobalProgram(pBuilt);
        }
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
    }
}
