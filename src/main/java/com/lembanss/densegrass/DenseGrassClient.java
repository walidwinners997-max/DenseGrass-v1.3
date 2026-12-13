package com.lembanss.densegrass;

import com.lembanss.densegrass.config.DenseGrassConfig;
import com.lembanss.densegrass.config.DenseGrassConfig.GrassStyle;
import com.lembanss.densegrass.config.DenseGrassConfig.MovementStyle;
import com.lembanss.densegrass.config.DenseGrassConfig.TipAccent;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import org.joml.Matrix4f;
import java.util.*;

public class DenseGrassClient implements ClientModInitializer {
    private static final Map<Long, Integer> BIOME_COLOR_CACHE = new HashMap<>(512);
    private static final Map<Long, Boolean> SNOW_BIOME_CACHE = new HashMap<>(512);
    private static final Map<Long, float[]> TRAILS = new HashMap<>(4096);
    private static final List<double[]> ACTIVE_ACTOR_BOXES = new ArrayList<>(32);
    private static final List<BlockPos> CACHED_SURFACE = new ArrayList<>(4096);
    private static final List<float[]> WIND_PARTICLES = new ArrayList<>(40);
    private static long lastCacheClearTick = 0L;
    private static long lastSurfaceScanTick = -100L;
    private static BlockPos lastScanPos = BlockPos.ORIGIN;
    private static int lastScanRadius = -1;

    private static void recordActorPresence(Entity e, double ex, double ez, float pushRad, float pushPower, long nowMs) {
        float halfW = Math.max(0.32f, e.getWidth() * 0.55f);
        float rad = Math.max(halfW + 0.12f, pushRad * (0.65f + Math.min(0.65f, e.getWidth() * 0.45f)));
        double radSq = rad * rad;
        int cx = MathHelper.floor(ex * 4.0);
        int cz = MathHelper.floor(ez * 4.0);
        int rCells = MathHelper.ceil(rad * 4.0f);

        ACTIVE_ACTOR_BOXES.add(new double[]{ex, ez, rad, halfW, pushPower});

        for (int ox = -rCells; ox != rCells + 1; ox++) {
            for (int oz = -rCells; oz != rCells + 1; oz++) {
                int gx = cx + ox;
                int gz = cz + oz;
                double cellX = (gx + 0.5) * 0.25;
                double cellZ = (gz + 0.5) * 0.25;
                double dx = cellX - ex;
                double dz = cellZ - ez;
                double dSq = dx * dx + dz * dz;
                if (dSq > 0.0001 && radSq > dSq) {
                    float dist = (float) Math.sqrt(dSq);
                    float falloff = (rad - dist) / rad;
                    float force = (0.42f + falloff * 0.88f) * pushPower * 1.45f;
                    long key = (((long) gx) << 32) ^ (gz & 0xFFFFFFFFL);
                    float[] existing = TRAILS.get(key);
                    float nx = (dx / dist) * force;
                    float nz = (dz / dist) * force;
                    if (existing == null || force > Math.abs(existing[1]) + Math.abs(existing[2])) {
                        TRAILS.put(key, new float[]{nowMs, nx, nz, ex, ez, rad});
                    }
                }
            }
        }
    }
}
    @Override
    public void onInitializeClient() {
        DenseGrassConfig.load();

        WorldRenderEvents.AFTER_TRANSLUCENT.register(context -> {
            DenseGrassConfig cfg = DenseGrassConfig.INSTANCE;
            if (!cfg.enabled) return;
            MinecraftClient client = MinecraftClient.getInstance();
            World world = client.world;
            Entity camEntity = client.getCameraEntity();
            if (world == null || camEntity == null) return;

            long worldTime = world.getTime();
            long nowMs = System.currentTimeMillis();
            if (worldTime - lastCacheClearTick > 300) {
                BIOME_COLOR_CACHE.clear();
                SNOW_BIOME_CACHE.clear();
                lastCacheClearTick = worldTime;
            }

            long recoveryMs = Math.max(4000L, cfg.trailRecoverySec * 1000L);
            if (!TRAILS.isEmpty() && (worldTime & 7) == 0) {
                TRAILS.entrySet().removeIf(e -> nowMs - e.getValue()[0] > recoveryMs);
            }

            BlockPos center = camEntity.getBlockPos();
            int renderRadius = MathHelper.clamp(cfg.renderChunks, 1, 16) * 16;
            int renderRadiusSq = renderRadius * renderRadius;
            if (worldTime - lastSurfaceScanTick >= 10 || renderRadius != lastScanRadius || center.getSquaredDistance(lastScanPos) > 4.0) {
                lastSurfaceScanTick = worldTime;
                lastScanPos = center;
                lastScanRadius = renderRadius;
                CACHED_SURFACE.clear();
                BlockPos.Mutable scanPos = new BlockPos.Mutable();
                int x = -renderRadius;
                while (x != renderRadius + 1) {
                    int xSq = x * x;
                    int z = -renderRadius;
                    while (z != renderRadius + 1) {
                        if (xSq + z * z > renderRadiusSq) {
                            z++;
                            continue;
                        }
                        int wx = center.getX() + x;
                        int wz = center.getZ() + z;
                        int y = -18;
                        while (y != 19) {
                            int wy = center.getY() + y;
                            scanPos.set(wx, wy, wz);
                            if (isGrassyGround(world.getBlockState(scanPos))) {
                                scanPos.setY(wy + 1);
                                BlockState above = world.getBlockState(scanPos);
                                if (above.isAir() || isVanillaGrassPlant(above)) {
                                    CACHED_SURFACE.add(new BlockPos(wx, wy, wz));
                                }
                            }
                            y++;
                        }
                        z++;
                    }
                    x++;
                }
            }

            ACTIVE_ACTOR_BOXES.clear();
            float tickDelta = context.tickCounter().getTickDelta(true);
            float pushPower = cfg.pushForcePct * 0.01f;
            float pushRad = 1.45f * (cfg.pushRadiusPct * 0.01f);
            if (cfg.
            float windRad = cfg.windDirection * 0.017453292F;
            float windDirX = MathHelper.cos(windRad);
            float windDirZ = MathHelper.sin(windRad);

            if (cfg.enableParticles && wStrength > 0.65f && WIND_PARTICLES.size() != 35) {
                if ((0.5f + 0.5f * MathHelper.sin(time * 1.15f)) > 0.75f && 0.35f > world.random.nextFloat()) {
                    int rx = center.getX() + world.random.nextInt(25) - 12;
                    int rz = center.getZ() + world.random.nextInt(25) - 12;
                    int sy = 5;
                    while (sy != -6) {
                        BlockPos sp = new BlockPos(rx, center.getY() + sy, rz);
                        if (isGrassyGround(world.getBlockState(sp)) && world.getBlockState(sp.up()).isAir()) {
                            int col = getCachedGrassColor(world, sp);
                            float r = MathHelper.clamp(((col >> 16) & 0xFF) / 255f, 0.15f, 0.85f);
                            float g = MathHelper.clamp(((col >> 8) & 0xFF) / 255f, 0.30f, 0.95f);
                            float b = MathHelper.clamp((col & 0xFF) / 255f, 0.10f, 0.65f);
                            float spd = (0.05f + world.random.nextFloat() * 0.05f) * Math.min(2.0f, wStrength);
                            WIND_PARTICLES.add(new float[]{
                                sp.getX() + world.random.nextFloat(), sp.getY() + 1.4f, sp.getZ() + world.random.nextFloat(),
                                windDirX * spd, 0.018f, windDirZ * spd, world.random.nextFloat() * 6.28f, r, g, b, 45f
                            });
                            break;
                        }
                        sy--;
                    }
                }
            }

            int bIdx = 0;
            int surfaceSize = CACHED_SURFACE.size();
            while (bIdx != surfaceSize) {
                BlockPos pos = CACHED_SURFACE.get(bIdx);
                double dx = pos.getX() + 0.5 - camPos.x;
                double dy = pos.getY() + 1.0 - camPos.y;
                double dz = pos.getZ() + 0.5 - camPos.z;
                double cDist = dx * dx + dy * dy + dz * dz;
                if (cDist > renderRadiusSq || (-Math.sqrt(dx * dx + dz * dz) * 0.25 > (dx * lookX + dz * lookZ) && cDist > 36.0)) {
                    bIdx++;
                    continue;
                }
                renderBlockGrass(matrix, buffer, world, pos, nowMs, recoveryMs, time, wStrength, windDirX, windDirZ, (int) cDist, renderRadiusSq);
                bIdx++;
            }

            Iterator<float[]> pit = WIND_PARTICLES.iterator();
            while (pit.hasNext()) {
                float[] pt = pit.next();
                pt[0] += pt[3];
                pt[1] += pt[4] + MathHelper.sin(pt[6]) * 0.008f;
    private void renderBlockGrass(Matrix4f matrix, BufferBuilder buffer, World world, BlockPos pos, long nowMs, long recoveryMs, float time, float wStrength, float windDirX, float windDirZ, int distSq, int maxDistSq) {
        DenseGrassConfig cfg = DenseGrassConfig.INSTANCE;
        int bxInt = pos.getX(), byInt = pos.getY(), bzInt = pos.getZ();
        int baseSeed = (bxInt * 73856093) ^ (byInt * 19349663) ^ (bzInt * 83492791);

        int blades = Math.max(1, cfg.grassDensity);
        float distRatio = (float) distSq / Math.max(1f, (float) maxDistSq);
        if (cfg.distantFadePct > 0 && distRatio > 0.20f) {
            float t = MathHelper.clamp((distRatio - 0.20f) / 0.80f, 0.0f, 1.0f);
            float smoothFade = t * t * (3.0f - 2.0f * t) * (cfg.distantFadePct * 0.01f);
            blades = Math.max(1, (int) (blades * (1.0f - smoothFade * 0.88f)));
        }
        if (distSq > 784) blades = Math.max(2, blades >> 2);
        else if (distSq > 225) blades = Math.max(4, blades >> 1);

        GrassStyle style = cfg.grassStyle;
        MovementStyle moveStyle = cfg.movementStyle;
        int baseColor = getCachedGrassColor(world, pos);

        float rBiome = ((baseColor >> 16) & 0xFF) * 0.003921569f;
        float gBiome = ((baseColor >> 8) & 0xFF) * 0.003921569f;
        float bBiome = (baseColor & 0xFF) * 0.003921569f;

        float rootFactor = MathHelper.clamp(cfg.rootBlendPct * 0.01f, 0.0f, 1.25f);
        float rBot = MathHelper.clamp(rBiome * rootFactor, 0.0f, 1.0f);
        float gBot = MathHelper.clamp(gBiome * rootFactor, 0.0f, 1.0f);
        float bBot = MathHelper.clamp(bBiome * rootFactor, 0.0f, 1.0f);
        float by = byInt + 1.0f;

        float upperBright = cfg.grassBrightnessPct * 0.01f;
        float rMidBase = MathHelper.clamp(rBiome * upperBright, 0.0f, 1.0f);
        float gMidBase = MathHelper.clamp(gBiome * upperBright, 0.0f, 1.0f);
        float bMidBase = MathHelper.clamp(bBiome * upperBright, 0.0f, 1.0f);

        float tipGrad = MathHelper.clamp(cfg.tipGradientPct * 0.01f, 0.0f, 1.5f);
        float rTopBase = MathHelper.clamp(MathHelper.lerp(tipGrad, rMidBase, Math.min(1.0f, rMidBase * 1.18f + 0.08f)), 0.0f, 1.0f);
        float gTopBase = MathHelper.clamp(MathHelper.lerp(tipGrad, gMidBase, Math.min(1.0f, gMidBase * 1.16f + 0.10f)), 0.0f, 1.0f);
        float bTopBase = MathHelper.clamp(MathHelper.lerp(tipGrad, bMidBase, Math.min(1.0f, bMidBase * 1.05f + 0.04f)), 0.0f, 1.0f);

        TipAccent accent = cfg.tipAccent != null ? cfg.tipAccent : (cfg.customTipColorEnabled ? TipAccent.CUSTOM : TipAccent.NATURAL);
        float accentBlend = MathHelper.clamp(cfg.tipColorBlendPct * 0.01f, 0.0f, 1.0f);
        if (accent == TipAccent.GOLDEN && accentBlend > 0.0f) {
            rTopBase = MathHelper.lerp(accentBlend * 0.75f, rTopBase, 0.96f);
            gTopBase = MathHelper.lerp(accentBlend * 0.75f, gTopBase, 0.80f);
            bTopBase = MathHelper.lerp(accentBlend * 0.75f, bTopBase, 0.25f);
        } else if (accent == TipAccent.SILVER && accentBlend > 0.0f) {
            rTopBase = MathHelper.lerp(accentBlend * 0.75f, rTopBase, 0.86f);
            gTopBase = MathHelper.lerp(accentBlend * 0.75f, gTopBase, 0.90f);
            bTopBase = MathHelper.lerp(accentBlend * 0.75f, bTopBase, 0.96f);
        } else if (accent == TipAccent.CUSTOM && cfg.customTipColorEnabled && accentBlend > 0.0f) {
            float cr = ((cfg.customTipColor >> 16) & 0xFF) * 0.003921569f;
            float cg = ((cfg.customTipColor >> 8) & 0xFF) * 0.003921569f;
            float cb = (cfg.customTipColor & 0xFF) * 0.003921569f;
            rTopBase = MathHelper.lerp(accentBlend, rTopBase, cr);
            gTopBase = MathHelper.lerp(accentBlend, gTopBase, cg);
            bTopBase = MathHelper.lerp(accentBlend, bTopBase, cb);
        }

        if (cfg.snowyFrostTips && isSnowyBiome(pos)) {
            float frost = world.isRaining() ? 0.68f : 0.45f;
            rTopBase = MathHelper.lerp(frost, rTopBase, 0.96f);
            gTopBase = MathHelper.lerp(frost, gTopBase, 0.98f);
            bTopBase = MathHelper.lerp(frost, bTopBase, 1.00f);
        }

        boolean isVelvet = (style == GrassStyle.VELVET_RIBBONS);
        float styleWidthMult = isVelvet ? 1.40f : ((style == GrassStyle.WILD_MEADOW) ? 1.15f : 1.0f);
        float distThickBoost = distSq > 784 ? 1.45f : (distSq > 225 ? 1.20f : 1.0f);
        float baseWidth = 0.024f * styleWidthMult * (cfg.grassThicknessPct * 0.01f) * distThickBoost;
        float heightScale = cfg.grassHeightPct * 0.01f;
        int activeVarPct = cfg.heightVariationPct;
        if (style == GrassStyle.SHORT_LAWN) {
            heightScale *= 0.60f;
            activeVarPct = 20;
        }

        boolean animateThisBlock = cfg.animateDistantGrass || 400 >= distSq;
        boolean isNearCurved = 225 >= distSq;
        float flattenMult = cfg.flattenDepthPct * 0.01f;
        float waveScale = Math.max(0.20f, cfg.waveScalePct * 0.01f);
        float hueRange = cfg.hueJitterDeg * 0.0035f;
        float sheenPower = cfg.sheenIntensityPct * 0.01f;
        float baseWindRad = cfg.windDirection * 0.017453292F;

        float swayX = 0f, swayZ = 0f, windDrop = 0f;
        float rTip = rTopBase, gTip = gTopBase, bTip = bTopBase;

        int i = 0;
        while (i != blades) {
            int s = baseSeed + i * 1664525;
            int clumpSeed = baseSeed + (i >> 2) * 97531;
            float clumpX = bxInt - 0.45f + fastHashFloat(clumpSeed) * 1.90f;
            float clumpZ = bzInt - 0.45f + fastHashFloat(clumpSeed + 54321) * 1.90f;
            float bx = clumpX + (fastHashFloat(s) - 0.5f) * 0.28f;
            float bz = clumpZ + (fastHashFloat(s + 1013904223) - 0.5f) * 0.28f;

            if ((i & 3) == 0) {
                float waveCrest = 0f;
                if (animateThisBlock) {
                    float[] pulse = computeMultiPulseWind(bx, bz, time, wStrength, baseWindRad, moveStyle, waveScale);
                    swayX = pulse[0];
                    swayZ = pulse[1];
                    windDrop = pulse[2];
                    waveCrest = pulse[3];
                } else {
                    swayX = windDirX * 0.12f * wStrength;
                    swayZ = windDirZ * 0.12f * wStrength;
                    windDrop = 0.04f * wStrength;
                }
                float sheenBoost = MathHelper.clamp(waveCrest * wStrength * sheenPower * 0.50f, 0.0f, 0.65f);
                rTip = MathHelper.clamp(rTopBase + sheenBoost * 0.85f, 0.0f, 1.0f);
                gTip = MathHelper.clamp(gTopBase + sheenBoost * 0.85f, 0.0f, 1.0f);
                bTip = MathHelper.clamp(bTopBase + sheenBoost * 0.45f, 0.0f, 1.0f);
            }

            float[] actorMotion = computeActorTrapAndTrail(bx, bz, nowMs, recoveryMs, flattenMult, cfg);
            float trailX = actorMotion[0];
            float trailZ = actorMotion[1];
            float trailDrop = actorMotion[2];

            float patchNoise = 0.5f + 0.25f * MathHelper.sin(bx * 0.45f) + 0.25f * MathHelper.cos(bz * 0.45f);
            float hRand = fastHashFloat(s + 374761393);
            float varRatio = MathHelper.clamp(activeVarPct * 0.01f, 0.0f, 1.0f);
            float rawHeight = MathHelper.lerp(varRatio, 0.95f, 0.52f + patchNoise * 0.30f + hRand * 0.28f) * heightScale;

            float angle = fastHashFloat(s + 668265263) * 6.2831855f;
            float dirX = MathHelper.cos(angle), dirZ = MathHelper.sin(angle);
            float userSpread = (cfg.spreadAnglePct > 15) ? ((cfg.spreadAnglePct - 15) * 0.004f * rawHeight) : 0.0f;
            float clumpArch = (0.09f + fastHashFloat(s + 91234567) * 0.11f) * rawHeight;

            float motionScale = Math.max(0.25f, rawHeight);
            float finalSwayX = dirX * (userSpread + clumpArch) + (swayX + trailX) * motionScale;
            float finalSwayZ = dirZ * (userSpread + clumpArch) + (swayZ + trailZ) * motionScale;
            float totalBend = MathHelper.sqrt(finalSwayX * finalSwayX + finalSwayZ * finalSwayZ);
            float tipY = by + Math.max(0.08f, rawHeight - (totalBend * 0.26f + (windDrop + trailDrop) * motionScale));
            float dx = dirX * baseWidth, dz = dirZ * baseWidth;

            float hueShift = (fastHashFloat(s + 77777) - 0.5f) * 2.0f * hueRange;
            float leafShade = 0.88f + fastHashFloat(s + 12345) * 0.24f;
            float rMid = MathHelper.clamp((rMidBase + hueShift) * leafShade, 0.0f, 1.0f);
            float gMid = MathHelper.clamp((gMidBase + hueShift * 0.45f) * leafShade, 0.0f, 1.0f);
            float bMid = MathHelper.clamp((bMidBase - hueShift * 0.65f) * leafShade, 0.0f, 1.0f);

            float rT = MathHelper.clamp((rTip + hueShift * 0.6f) * leafShade, 0.0f, 1.0f);
            float gT = MathHelper.clamp((gTip + hueShift * 0.3f) * leafShade, 0.0f, 1.0f);
            float bT = MathHelper.clamp((bTip - hueShift * 0.4f) * leafShade, 0.0f, 1.0f);

            if (isNearCurved) {
                float midY = by + (tipY - by) * 0.58f;
                float midX = bx + finalSwayX * 0.30f, midZ = bz + finalSwayZ * 0.30f;
                float tipX = bx + finalSwayX * 1.18f, tipZ = bz + finalSwayZ * 1.18f;

                float rM = MathHelper.lerp(0.30f, rBot, rMid);
                float gM = MathHelper.lerp(0.30f, gBot, gMid);
                float bM = MathHelper.lerp(0.30f, bBot, bMid);

                float rUpperTip = MathHelper.lerp(0.72f, rMid, rT);
                float gUpperTip = MathHelper.lerp(0.72f, gMid, gT);
                float bUpperTip = MathHelper.lerp(0.72f, bMid, bT);

                float dxMid = dx * (isVelvet ? 0.82f : 0.52f), dzMid = dz * (isVelvet ? 0.82f : 0.52f);
                buffer.vertex(matrix, bx - dx, by, bz - dz).color(rBot, gBot, bBot, 1.0f);
                buffer.vertex(matrix, bx + dx, by, bz + dz).color(rBot, gBot, bBot, 1.0f);
                buffer.vertex(matrix, midX + dxMid, midY, midZ + dzMid).color(rM, gM, bM, 1.0f);

                buffer.vertex(matrix, bx - dx, by, bz - dz).color(rBot, gBot, bBot, 1.0f);
                buffer.vertex(matrix, midX + dxMid, midY, midZ + dzMid).color(rM, gM, bM, 1.0f);
                buffer.vertex(matrix, midX - dxMid, midY, midZ - dzMid).color(rM, gM, bM, 1.0f);

                if (isVelvet) {
                    float dxTip = dx * 0.58f, dzTip = dz * 0.58f;
                    buffer.vertex(matrix, midX - dxMid, midY, midZ - dzMid).color(rM, gM, bM, 1.0f);
                    buffer.vertex(matrix, midX + dxMid, midY, midZ + dzMid).color(rM, gM, bM, 1.0f);
                    buffer.vertex(matrix, tipX + dxTip, tipY, tipZ + dzTip).color(rUpperTip, gUpperTip, bUpperTip, 1.0f);

                    buffer.vertex(matrix, midX - dxMid, midY, midZ - dzMid).color(rM, gM, bM, 1.0f);
                    buffer.vertex(matrix, tipX + dxTip, tipY, tipZ + dzTip).color(rUpperTip, gUpperTip, bUpperTip, 1.0f);
                    buffer.vertex(matrix, tipX - dxTip, tipY, tipZ - dzTip).color(rUpperTip, gUpperTip, bUpperTip, 1.0f);
                } else {
                    buffer.vertex(matrix, midX - dxMid, midY, midZ - dzMid).color(rM, gM, bM, 1.0f);
                    buffer.vertex(matrix, midX + dxMid, midY, midZ + dzMid).color(rM, gM, bM, 1.0f);
                    buffer.vertex(matrix, tipX, tipY, tipZ).color(rUpperTip, gUpperTip, bUpperTip, 1.0f);
                }
            } else {
                float rFar = MathHelper.lerp(0.75f, rBot, rT), gFar = MathHelper.lerp(0.75f, gBot, gT), bFar = MathHelper.lerp(0.75f, bBot, bT);
                buffer.vertex(matrix, bx - dx, by, bz - dz).color(rBot, gBot, bBot, 1.0f);
                buffer.vertex(matrix, bx + dx, by, bz + dz).color(rBot, gBot, bBot, 1.0f);
                buffer.vertex(matrix, bx + finalSwayX * 1.15f, tipY, bz + finalSwayZ * 1.15f).color(rFar, gFar, bFar, 1.0f);
            }
            i++;
        }
    }
}
