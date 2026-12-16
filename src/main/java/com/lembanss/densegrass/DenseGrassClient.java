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
import java.util.ArrayList;
import java.util.List;

public class DenseGrassClient implements ClientModInitializer {

    private static final int MAX_BLADES = 140000;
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
    private static final float[] B_UPROOT = new float[MAX_BLADES];
    private static final float[] B_STRAIN = new float[MAX_BLADES];

    private static float hash2D(int x, int z) {
        int h = x * 1619 + z * 31337 + 1013904223;
        h ^= (h >>> 13);
        h *= 1274126177;
        h ^= (h >>> 16);
        return (h & 0x7FFFFF) / (float) 0x7FFFFF;
    }

    private static float valueNoise(float x, float z) {
        int ix = MathHelper.floor(x);
        int iz = MathHelper.floor(z);
        float fx = x - ix;
        float fz = z - iz;
        float ux = fx * fx * (3.0f - 2.0f * fx);
        float uz = fz * fz * (3.0f - 2.0f * fz);

        float a = hash2D(ix, iz);
        float b = hash2D(ix + 1, iz);
        float c = hash2D(ix, iz + 1);
        float d = hash2D(ix + 1, iz + 1);

        return MathHelper.lerp(uz, MathHelper.lerp(ux, a, b), MathHelper.lerp(ux, c, d));
    }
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

    private static int getEffectiveRadius(MinecraftClient client, DenseGrassConfig cfg) {
        int gameChunks = client.options.getViewDistance().getValue();
        int maxSafeBlocks = Math.max(16, (gameChunks - 1) * 16);
        return Math.max(16, Math.min(Math.min(128, cfg.viewRadiusBlocks), maxSafeBlocks));
    }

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

            int cfgHash = computeConfigHash(client, cfg);
            int px = client.player.getBlockX();
            int pz = client.player.getBlockZ();
            int moveDist = Math.abs(px - lastBuildX) + Math.abs(pz - lastBuildZ);

            if (activeBlades == 0 || forceRebuild || cfgHash != lastConfigHash || moveDist >= 8) {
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
    private static int computeConfigHash(MinecraftClient client, DenseGrassConfig cfg) {
        int h = cfg.strandsPerBlock * 31 + Float.floatToIntBits(cfg.meadowSparsity);
        h = h * 31 + Float.floatToIntBits(cfg.strandHeight);
        h = h * 31 + Float.floatToIntBits(cfg.heightVariance);
        h = h * 31 + Float.floatToIntBits(cfg.strandWidth);
        h = h * 31 + getEffectiveRadius(client, cfg);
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

    private void rebuildBladeField(MinecraftClient client, DenseGrassConfig cfg) {
        int idx = 0;
        BlockPos pPos = client.player.getBlockPos();

        int radius = getEffectiveRadius(client, cfg);
        float maxDist = radius;
        float maxDistSq = maxDist * maxDist;
        float meltStart = maxDist * 0.72f;
        float meltRange = maxDist - meltStart;

        float approxArea = 3.14159f * maxDistSq * 0.45f;
        float estimatedTotal = approxArea * cfg.strandsPerBlock * 0.35f;
        float budgetScale = (estimatedTotal > MAX_BLADES * 0.90f)
            ? ((MAX_BLADES * 0.90f) / estimatedTotal)
            : 1.0f;

        int minX = pPos.getX() - radius;
        int maxX = pPos.getX() + radius;
        int minZ = pPos.getZ() - radius;
        int maxZ = pPos.getZ() + radius;
        int minY = Math.max(client.world.getBottomY(), pPos.getY() - 16);
        int maxY = Math.min(client.world.getTopY() - 1, pPos.getY() + 16);

        boolean isWild = (cfg.grassType == DenseGrassConfig.GrassType.WILD_MEADOW);
        float baseH = cfg.strandHeight * (isWild ? 1.25f : 1.00f);
        float sparsity = MathHelper.clamp(cfg.meadowSparsity, 0.0f, 0.98f);
        float bright = cfg.fieldBrightness * (cfg.shaderShadowSync ? 0.84f : 1.00f);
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

                if (!client.world.isChunkLoaded(x >> 4, z >> 4)) continue;

                if (sparsity > 0.01f) {
                    float sparseField = valueNoise(x * 0.14f + 41.0f, z * 0.14f - 19.0f);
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

                            float distScale = 1.0f / (1.0f + (dist * 0.065f));
                            int count = Math.max(1, Math.min(240, (int) (cfg.strandsPerBlock * distScale * horizon * budgetScale)));

                            for (int k = 0; k != count; k++) {
                                if (idx >= MAX_BLADES) {
                                    activeBlades = idx;
                                    return;
                                }
                                float seed1 = hash2D(x * 73 + k * 19, z * 151 - k * 37);
                                float seed2 = hash2D(x * 199 - k * 43, z * 89 + k * 67);
                                float jitterX = ((seed1 + ((k * 0.618034f) % 1.0f)) % 1.0f) - 0.5f;
                                float jitterZ = ((seed2 + ((k * 0.381966f) % 1.0f)) % 1.0f) - 0.5f;

                                float wx = (x + 0.5f) + (jitterX * 2.35f);
                                float wz = (z + 0.5f) + (jitterZ * 2.35f);
                                float wy = y + 1.0f;

                                int realBX = MathHelper.floor(wx);
                                int realBZ = MathHelper.floor(wz);
                                if (!client.world.isChunkLoaded(realBX >> 4, realBZ >> 4)) continue;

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

                                float bHash = hash2D((int) (wx * 83.0f + k * 17), (int) (wz * 83.0f - k * 23));
                                float rHeight = hash2D((int) (wx * 137.0f - k * 41), (int) (wz * 137.0f + k * 59));
                                float shadeHash = hash2D((int) (wx * 113.0f - k * 23), (int) (wz * 113.0f + k * 29));

                                float varPct = MathHelper.clamp(cfg.heightVariance / 3.00f, 0.0f, 1.0f);
                                float h;
                                if (varPct <= 0.005f) {
                                    h = baseH * Math.max(0.45f, horizon);
                                } else {
                                    float exponent = 1.0f + (varPct * 3.8f);
                                    float spike = (float) Math.pow(rHeight, exponent);
                                    float minMult = MathHelper.lerp(varPct, 0.96f, 0.14f);
                                    float maxMult = MathHelper.lerp(varPct, 1.04f, 4.60f);
                                    float rawH = baseH * MathHelper.lerp(spike, minMult, maxMult) * Math.max(0.40f, horizon);
                                    h = Math.max(0.11f, rawH);
                                }

                                float ang = bHash * 6.283185f;
                                float hShift = (bHash - 0.5f) * hueShiftRad;
                                float bladeContrast = 0.88f + shadeHash * 0.24f;

                                float rootAO = 0.86f * rootMult * bright * bladeContrast;
                                float rBase = MathHelper.clamp(rBlock * rootAO, 0.0f, 1.0f);
                                float gBase = MathHelper.clamp(gBlock * rootAO, 0.0f, 1.0f);
                                float bBase = MathHelper.clamp(bBlock * rootAO, 0.0f, 1.0f);

                                float curveFactor = (float) Math.pow(0.80f, 1.0f / gradPow);
                                float topShade = bladeContrast * bright * 1.02f;
                                float rTop = MathHelper.clamp((rBlock * tipMult * curveFactor + hShift * 0.18f) * topShade, 0.0f, 1.0f);
                                float gTop = MathHelper.clamp((gBlock * tipMult * curveFactor - Math.abs(hShift) * 0.05f) * topShade, 0.0f, 1.0f);
                                float bTop = MathHelper.clamp((bBlock * tipMult * 0.90f * curveFactor) * topShade, 0.0f, 1.0f);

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
                                B_UPROOT[idx] = 0.0f;
                                B_STRAIN[idx] = 0.0f;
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
            lp.scale = 0.11f + client.world.random.nextFloat() * 0.05f;
            lp.r = B_RTOP[pick];
            lp.g = B_GTOP[pick];
            lp.b = B_BTOP[pick];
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
        double frameDt = 0.016;
        if (lastNanoTime != 0L && cfg.breezeSpeedCap > 0.001f) {
            frameDt = Math.min(0.05, (nowNano - lastNanoTime) / 1_000_000_000.0);
            fluidTime += frameDt * cfg.breezeSpeedCap * 0.85 * rainMult;
        }
        lastNanoTime = nowNano;

        float t = (float) fluidTime;
        Vec3d cam = context.camera().getPos();
        float camX = (float) cam.x;
        float camY = (float) cam.y;
        float camZ = (float) cam.z;
        Matrix4f baseMatrix = context.matrixStack().peek().getPositionMatrix();

        float maxDist = (float) getEffectiveRadius(client, cfg);
        float maxDistSq = maxDist * maxDist;

        boolean isRibbon = (cfg.grassType == DenseGrassConfig.GrassType.BANDED_RIBBON);
        boolean isWild = (cfg.grassType == DenseGrassConfig.GrassType.WILD_MEADOW);
        float baseW = 0.115f * cfg.strandWidth * (isRibbon ? 1.48f : 1.00f);
        float leanFactor = isWild ? 0.13f : 0.05f;

        float densityRatio = MathHelper.clamp((cfg.strandsPerBlock - 24.0f) / 140.0f, 0.0f, 1.50f);

        float windAngle = t * 0.045f + MathHelper.sin(t * 0.02f) * 0.65f;
        float windDirX = MathHelper.cos(windAngle);
        float windDirZ = MathHelper.sin(windAngle);
        float perpWindX = -windDirZ;
        float perpWindZ = windDirX;

        float windStrength = (cfg.breezeForce / 340.0f) * rainMult;
        float streakScale = 0.36f - (cfg.waveLength / 1000.0f) * 0.18f;
        float travelSpeed = 3.20f + (cfg.breezeForce / 1000.0f) * 2.40f;
        float flutterAmp = (0.03f + (cfg.tipFlutter / 1000.0f) * 0.22f) * rainMult;

        List<Entity> nearbyEntities = cfg.physicsEnabled ? client.world.getOtherEntities(null,
            new Box(cam.x - 16, cam.y - 6, cam.z - 16, cam.x + 16, cam.y + 6, cam.z + 16)) : List.of();
        List<Entity> allEntities = new ArrayList<>(nearbyEntities);
        if (cfg.physicsEnabled && !allEntities.contains(client.player)) {
            allEntities.add(client.player);
        }

        long nowMs = System.currentTimeMillis();
        long durMs = Math.max(100L, (long) (cfg.recoveryTimeSec * 1000.0f));
        float pushMult = (cfg.trampleForce / 1000.0f) * 1.75f;

        float[] jointCurve = {0.05f, 0.22f, 0.58f, 1.10f};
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

            // فحص كسر البلوكات للقريب فقط (ضمن 10 بلوكات) لرفع FPS
            if (100.0f > distSq) {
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

            float localWindX = windDirX;
            float localWindZ = windDirZ;
            float localPerpX = perpWindX;
            float localPerpZ = perpWindZ;

            float along = wx * localWindX + wz * localWindZ;
            float cross = -wx * localWindZ + wz * localWindX;

            float rawStreak;
            if (distSq < 400.0f) {
                // حساب كامل وعالي التفاصيل للقريب (ضمن 20 بلوك)
                float swirlAngle = windAngle + (valueNoise(wx * 0.035f + t * 0.05f, wz * 0.035f - t * 0.04f) - 0.5f) * 1.15f;
                localWindX = MathHelper.cos(swirlAngle);
                localWindZ = MathHelper.sin(swirlAngle);
                localPerpX = -localWindZ;
                localPerpZ = localWindX;
                along = wx * localWindX + wz * localWindZ;
                cross = -wx * localWindZ + wz * localWindX;

                float longStreamBend = MathHelper.sin(along * 0.09f + t * 0.28f) * 2.40f
                                     + MathHelper.cos(along * 0.05f - cross * 0.07f) * 1.60f;
                float uStreak = (along - t * travelSpeed) * 0.038f;
                float vStreak = (cross + longStreamBend) * streakScale;
                rawStreak = valueNoise(uStreak, vStreak);
            } else {
                // حساب سريع فائق الخفة للبعيد لمضاعفة الفريمات (Turbo LOD)
                rawStreak = 0.5f + 0.5f * MathHelper.sin((along - t * travelSpeed) * 0.14f + MathHelper.sin(cross * 0.15f) * 1.8f);
            }

            float streakIntensity = MathHelper.clamp((rawStreak - 0.34f) * 1.85f, 0.0f, 1.0f);
            float gustEnvelope = 0.09f + (streakIntensity * streakIntensity * 1.55f);

            // نظام اقتلاع الشعيرات في الرياح القوية
            float growthScale = 1.0f;
            if (cfg.stormUprooting && 576.0f > distSq) {
                if (B_UPROOT[i] > 0.0f) {
                    B_UPROOT[i] = Math.max(0.0f, B_UPROOT[i] - (float) frameDt);
                    float rem = B_UPROOT[i];
                    if (rem > 2.2f) {
                        continue;
                    } else {
                        float growT = 1.0f - (rem / 2.2f);
                        growthScale = growT * growT * (3.0f - 2.0f * growT);
                    }
                } else if (cfg.breezeForce >= 620 && streakIntensity > 0.86f && h > 0.75f && bHash > 0.88f) {
                    if (client.world.random.nextFloat() < 0.0045f * (cfg.breezeForce / 1000.0f)) {
                        B_UPROOT[i] = 4.5f;
                        B_STRAIN[i] = 0.0f;
                        if (cfg.windParticles && LEAF_PARTICLES.size() < Math.max(10, cfg.maxParticles)) {
                            LeafParticle lp = new LeafParticle();
                            lp.x = wx; lp.y = wy + h * 0.6f; lp.z = wz;
                            float spd = 0.09f + (cfg.breezeForce / 1000.0f) * 0.14f;
                            lp.vx = localWindX * spd;
                            lp.vz = localWindZ * spd;
                            lp.vy = 0.032f + client.world.random.nextFloat() * 0.025f;
                            lp.rot = client.world.random.nextFloat() * 6.28f;
                            lp.rotSpeed = (client.world.random.nextFloat() - 0.5f) * 0.32f;
                            lp.scale = 0.14f;
                            lp.r = B_RTOP[i]; lp.g = B_GTOP[i]; lp.b = B_BTOP[i];
                            lp.age = 0; lp.maxAge = 75;
                            LEAF_PARTICLES.add(lp);
                        }
                        continue;
                    }
                }
            }
            h *= growthScale;

            // فيزياء المقاومة والارتداد البطيء لـ 30% من الشعيرات (bHash > 0.70f)
            float struggleBend = 0.0f;
            float struggleTremor = 0.0f;
            if (bHash > 0.70f && 900.0f > distSq) {
                float dtF = (float) frameDt;
                if (streakIntensity > 0.42f) {
                    float pushLoad = (streakIntensity - 0.40f) * 1.45f * dtF;
                    B_STRAIN[i] = Math.min(1.65f, B_STRAIN[i] + pushLoad);
                } else if (B_STRAIN[i] > 0.001f) {
                    B_STRAIN[i] = Math.max(0.0f, B_STRAIN[i] - 0.20f * dtF);
                }
                if (B_STRAIN[i] > 0.01f) {
                    float fightPulse = 0.85f + 0.15f * MathHelper.sin(t * (4.2f + bHash * 2.0f) + bHash * 12.0f);
                    struggleBend = B_STRAIN[i] * fightPulse;
                    struggleTremor = MathHelper.sin(t * 7.5f + bHash * 9.0f) * Math.min(0.08f, B_STRAIN[i] * 0.06f);
                }
            }

            float cleanLean = leanFactor * h;
            float baseLeanX = cosA * cleanLean;
            float baseLeanZ = sinA * cleanLean;

            // حساب سريع للمرونة بدون Math.pow البطيء
            float flex = MathHelper.clamp(h * 0.92f, 0.20f, 2.35f);
            float forwardBend = (gustEnvelope + struggleBend * 0.75f) * windStrength * flex;

            float streamCurve = MathHelper.cos(along * 0.09f + t * 0.28f) * streakIntensity * windStrength * flex * 0.36f;

            // العشب القزم (h < 0.35) يهتز بسرعة ونشاط مع الرياح!
            float isDwarf = MathHelper.clamp((0.38f - h) / 0.26f, 0.0f, 1.0f);
            float speedMult = 1.0f + isDwarf * 2.4f;
            float phase = t * (1.60f + bHash * 0.55f) * speedMult - along * 0.38f + bHash * 12.56f;
            float activeTipAmp = flutterAmp * (0.35f + Math.max(streakIntensity, struggleBend * 0.65f) * 0.85f) * (flex + isDwarf * 0.25f);
            float orbitalAlong = MathHelper.sin(phase) * activeTipAmp * 0.65f;
            float orbitalCross = MathHelper.cos(phase * 0.88f + bHash * 4.1f) * activeTipAmp * 0.80f + struggleTremor;

            float collideAlong = 0.0f;
            float collideCross = 0.0f;
            if (densityRatio > 0.05f && 400.0f > distSq) {
                float slapRaw = MathHelper.sin(t * (3.6f + bHash * 2.8f) + (wx * 6.7f - wz * 5.9f) + bHash * 9.42f);
                float slapImpact = slapRaw * slapRaw * slapRaw;
                float collisionEnergy = densityRatio * (0.18f + streakIntensity * 1.10f) * flex * 0.24f;
                float crowdPush = (bHash - 0.5f) * densityRatio * 0.14f * flex;

                collideAlong = (slapImpact * collisionEnergy * 0.55f) + (cosA * crowdPush);
                collideCross = (slapImpact * collisionEnergy * 1.15f) + (sinA * crowdPush);
            }

            float totalAlong = forwardBend + orbitalAlong + collideAlong;
            float totalCross = streamCurve + orbitalCross + collideCross;

            float tipX = baseLeanX + (localWindX * totalAlong) + (localPerpX * totalCross);
            float tipZ = baseLeanZ + (localWindZ * totalAlong) + (localPerpZ * totalCross);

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
                        tipX = px + (localWindX * totalAlong) * 0.30f;
                        tipZ = pz + (localWindZ * totalAlong) * 0.30f;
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

            if (400.0f > distSq) {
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
            float droop = Math.min(h * 0.56f, bendSq * 0.42f);

            float sWavePhase = t * 2.35f - along * 0.48f + bHash * 6.283185f;
            float sWaveAmp = MathHelper.sin(sWavePhase) * Math.min(0.19f, h * 0.12f) * (0.35f + streakIntensity * 0.90f) * rawStreak;
            float sDirX = localWindX * 0.70f + localPerpX * 0.45f;
            float sDirZ = localWindZ * 0.70f + localPerpZ * 0.45f;

            float whipLag = MathHelper.cos(sWavePhase * 0.9f) * 0.055f * h;
            float whipX = -sinA * whipLag;
            float whipZ = cosA * whipLag;

            float r0 = B_R0[i];
            float g0 = B_G0[i];
            float b0 = B_B0[i];

            float waveSheen = streakIntensity * 0.16f;
            float rTop = MathHelper.clamp(B_RTOP[i] + waveSheen * 0.90f, 0.0f, 1.0f);
            float gTop = MathHelper.clamp(B_GTOP[i] + waveSheen * 1.05f, 0.0f, 1.0f);
            float bTop = MathHelper.clamp(B_BTOP[i] + waveSheen * 0.30f, 0.0f, 1.0f);

            if (isRibbon) {
                int pat = B_PAT[i];
                float[] bandMult = (pat == 0)
                    ? new float[]{0.86f, 1.06f, 0.92f, 1.18f}
                    : ((pat == 1)
                        ? new float[]{0.92f, 0.84f, 1.12f, 1.02f}
                        : new float[]{0.88f, 1.04f, 1.16f, 0.94f});

                float prevX = rx, prevY = ry, prevZ = rz;
                float rRibbon = MathHelper.lerp(0.42f, r0, rTop);
                float gRibbon = MathHelper.lerp(0.42f, g0, gTop);
                float bRibbon = MathHelper.lerp(0.42f, b0, bTop);

                for (int s = 1; s != 5; s++) {
                    float frac = s * 0.25f;
                    float curve = jointCurve[s - 1];
                    float sRipple = MathHelper.sin(frac * 6.283185f) * sWaveAmp * frac;
                    float tipFlex = (s >= 3) ? ((s - 2) * 0.5f) : 0.0f;

                    float curX = rx + tipX * curve + sDirX * sRipple + whipX * tipFlex;
                    float curY = ry + h * frac - droop * (frac * frac);
                    float curZ = rz + tipZ * curve + sDirZ * sRipple + whipZ * tipFlex;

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
            } else if (distSq > 196.0f) {
                // Smart 14-Block LOD: يقلل عدد الرؤوس بنسبة 55% لمضاعفة الفريمات
                float midX = rx + tipX * 0.22f;
                float midY = ry + h * 0.50f - droop * 0.25f;
                float midZ = rz + tipZ * 0.22f;
                float midSX = sX * 0.50f;
                float midSZ = sZ * 0.50f;

                float mR = MathHelper.lerp(0.45f, r0, rTop);
                float mG = MathHelper.lerp(0.45f, g0, gTop);
                float mB = MathHelper.lerp(0.45f, b0, bTop);

                buf.vertex(baseMatrix, rx - sX, ry, rz - sZ).color(r0, g0, b0, 1.0f);
                buf.vertex(baseMatrix, rx + sX, ry, rz + sZ).color(r0, g0, b0, 1.0f);
                buf.vertex(baseMatrix, midX + midSX, midY, midZ + midSZ).color(mR, mG, mB, 1.0f);

                buf.vertex(baseMatrix, rx - sX, ry, rz - sZ).color(r0, g0, b0, 1.0f);
                buf.vertex(baseMatrix, midX + midSX, midY, midZ + midSZ).color(mR, mG, mB, 1.0f);
                buf.vertex(baseMatrix, midX - midSX, midY, midZ - midSZ).color(mR, mG, mB, 1.0f);

                buf.vertex(baseMatrix, midX - midSX, midY, midZ - midSZ).color(mR, mG, mB, 1.0f);
                buf.vertex(baseMatrix, midX + midSX, midY, midZ + midSZ).color(mR, mG, mB, 1.0f);
                buf.vertex(baseMatrix, rx + tipX * 1.10f, ry + h - droop, rz + tipZ * 1.10f).color(rTop, gTop, bTop, 1.0f);
            } else {
                float prevX = rx, prevY = ry, prevZ = rz;
                float prevSX = sX, prevSZ = sZ;
                float prevR = r0, prevG = g0, prevB = b0;

                for (int s = 1; s != 5; s++) {
                    float frac = s * 0.25f;
                    float curve = jointCurve[s - 1];
                    float sRipple = MathHelper.sin(frac * 6.283185f) * sWaveAmp * frac;
                    float tipFlex = (s >= 3) ? ((s - 2) * 0.5f) : 0.0f;

                    float curX = rx + tipX * curve + sDirX * sRipple + whipX * tipFlex;
                    float curY = ry + h * frac - droop * (frac * frac);
                    float curZ = rz + tipZ * curve + sDirZ * sRipple + whipZ * tipFlex;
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
