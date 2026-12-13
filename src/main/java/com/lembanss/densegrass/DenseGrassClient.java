package com.lembanss.densegrass;

import com.lembanss.densegrass.config.DenseGrassConfig;
import com.lembanss.densegrass.config.DenseGrassConfig.GrassStyle;
import com.lembanss.densegrass.config.DenseGrassConfig.MovementStyle;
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
    private static final Map<Long, long[]> TRAILS = new HashMap<>(4096);
    private static final List<BlockPos> CACHED_SURFACE = new ArrayList<>(4096);
    private static final List<float[]> WIND_PARTICLES = new ArrayList<>(40);
    private static long lastCacheClearTick = 0;
    private static long lastSurfaceScanTick = -100;
    private static BlockPos lastScanPos = BlockPos.ORIGIN;
    private static int lastScanRadius = -1;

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

            long recoveryMs = Math.max(500L, cfg.trailRecoverySec * 1000L);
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
                for (int x = -renderRadius; x <= renderRadius; x++) {
                    int xSq = x * x;
                    for (int z = -renderRadius; z <= renderRadius; z++) {
                        if (xSq + z * z > renderRadiusSq) continue;
                        int wx = center.getX() + x, wz = center.getZ() + z;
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
                    }
                }
            }

            float weatherMult = world.isThundering() ? 2.15f : (world.isRaining() ? 1.60f : 1.0f);
            Vec3d camPos = context.camera().getPos();
            float yawRad = context.camera().getYaw() * 0.017453292F;
            double lookX = -MathHelper.sin(yawRad), lookZ = MathHelper.cos(yawRad);

            MatrixStack matrices = context.matrixStack();
            if (matrices == null) return;
            matrices.push();
            matrices.translate(-camPos.x, -camPos.y, -camPos.z);

            RenderSystem.disableBlend();
            RenderSystem.disableCull();
            RenderSystem.setShader(GameRenderer::getPositionColorProgram);

            BufferBuilder buffer = Tessellator.getInstance().begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_COLOR);
            Matrix4f matrix = matrices.peek().getPositionMatrix();

            float tickDelta = context.tickCounter().getTickDelta(true);
            float windSpeed = cfg.windSpeedPct * 0.01f;
            float wStrength = (cfg.windStrengthPct * 0.01f) * weatherMult;
            float time = (worldTime + tickDelta) * 0.055f * windSpeed * (weatherMult > 1.0f ? 1.25f : 1.0f);

            if (cfg.entityPhysics) {
                List<Entity> entities = world.getOtherEntities(null, camEntity.getBoundingBox().expand(18.0));
                if (!entities.contains(camEntity)) {
                    entities = new ArrayList<>(entities);
                    entities.add(camEntity);
                }
                float pushPower = cfg.pushForcePct * 0.01f;
                float pushRad = 1.45f * (cfg.pushRadiusPct * 0.01f);
                float pushRadSq = pushRad * pushRad;
                int rCells = MathHelper.ceil(pushRad * 4.0f);
                for (Entity e : entities) {
                    double ex = MathHelper.lerp(tickDelta, e.prevX, e.getX());
                    double ez = MathHelper.lerp(tickDelta, e.prevZ, e.getZ());
                    int cx = MathHelper.floor(ex * 4.0), cz = MathHelper.floor(ez * 4.0);
                    for (int ox = -rCells; ox <= rCells; ox++) {
                        for (int oz = -rCells; oz <= rCells; oz++) {
                            double cellX = (cx + ox + 0.5) * 0.25, cellZ = (cz + oz + 0.5) * 0.25;
                            double dx = cellX - ex, dz = cellZ - ez;
                            double dSq = dx * dx + dz * dz;
                            if (dSq > 0.0001 && pushRadSq > dSq) {
                                float dist = (float) Math.sqrt(dSq);
                                float falloff = (pushRad - dist) / pushRad;
                                float f = (0.45f + falloff * 0.85f) * pushPower * 1.50f;
                                long key = (((long) (cx + ox)) << 32) ^ ((cz + oz) & 0xFFFFFFFFL);
                                TRAILS.put(key, new long[]{nowMs, Float.floatToIntBits(((float) dx / dist) * f), Float.floatToIntBits(((float) dz / dist) * f)});
                            }
                        }
                    }
                }
            }

            float windRad = cfg.windDirection * 0.017453292F;
            float windDirX = MathHelper.cos(windRad), windDirZ = MathHelper.sin(windRad);

            if (cfg.enableParticles && wStrength > 0.65f && WIND_PARTICLES.size() != 35) {
                if ((0.5f + 0.5f * MathHelper.sin(time * 1.15f)) > 0.75f && 0.35f > world.random.nextFloat()) {
                    int rx = center.getX() + world.random.nextInt(25) - 12, rz = center.getZ() + world.random.nextInt(25) - 12;
                    int sy = 5;
                    while (sy != -6) {
                        BlockPos sp = new BlockPos(rx, center.getY() + sy, rz);
                        if (isGrassyGround(world.getBlockState(sp)) && world.getBlockState(sp.up()).isAir()) {
                            int col = getCachedGrassColor(world, sp);
                            float r = MathHelper.clamp(((col >> 16) & 0xFF) / 255f, 0.15f, 0.85f);
                            float g = MathHelper.clamp(((col >> 8) & 0xFF) / 255f, 0.30f, 0.95f);
                            float b = MathHelper.clamp((col & 0xFF) / 255f, 0.10f, 0.65f);
                            float spd = (0.05f + world.random.nextFloat() * 0.05f) * Math.min(2.0f, wStrength);
                            WIND_PARTICLES.add(new float[]{sp.getX() + world.random.nextFloat(), sp.getY() + 1.4f, sp.getZ() + world.random.nextFloat(),
                                windDirX * spd, 0.018f, windDirZ * spd, world.random.nextFloat() * 6.28f, r, g, b, 45f});
                            break;
                        }
                        sy--;
                    }
                }
            }

            for (int bIdx = 0, size = CACHED_SURFACE.size(); bIdx != size; bIdx++) {
                BlockPos pos = CACHED_SURFACE.get(bIdx);
                double dx = pos.getX() + 0.5 - camPos.x;
                double dy = pos.getY() + 1.0 - camPos.y;
                double dz = pos.getZ() + 0.5 - camPos.z;
                double cDist = dx * dx + dy * dy + dz * dz;
                if (cDist > renderRadiusSq) continue;
                if (cDist > 36.0 && -Math.sqrt(dx * dx + dz * dz) * 0.25 > (dx * lookX + dz * lookZ)) continue;
                renderBlockGrass(matrix, buffer, world, pos, nowMs, recoveryMs, time, wStrength, windDirX, windDirZ, (int) cDist, renderRadiusSq);
            }

            Iterator<float[]> pit = WIND_PARTICLES.iterator();
            while (pit.hasNext()) {
                float[] pt = pit.next();
                pt[0] += pt[3]; pt[1] += pt[4] + MathHelper.sin(pt[6]) * 0.008f; pt[2] += pt[5];
                pt[4] -= 0.0007f; pt[6] += 0.18f; pt[10] -= 1.0f;
                if (0 >= pt[10]) { pit.remove(); continue; }
                float ca = MathHelper.cos(pt[6]) * 0.015f, sa = MathHelper.sin(pt[6]) * 0.015f;
                buffer.vertex(matrix, pt[0] - ca, pt[1], pt[2] - sa).color(pt[7] * 0.75f, pt[8] * 0.8f, pt[9] * 0.75f, 1.0f);
                buffer.vertex(matrix, pt[0] + ca, pt[1], pt[2] + sa).color(pt[7] * 0.75f, pt[8] * 0.8f, pt[9] * 0.75f, 1.0f);
                buffer.vertex(matrix, pt[0] + sa * 1.4f, pt[1] + 0.06f, pt[2] - ca * 1.4f).color(Math.min(1f, pt[7] * 1.25f), Math.min(1f, pt[8] * 1.25f), Math.min(1f, pt[9] * 1.15f), 1.0f);
            }

            BuiltBuffer built = buffer.endNullable();
            if (built != null) BufferRenderer.drawWithGlobalProgram(built);
            RenderSystem.enableCull();
            matrices.pop();
        });
    }

    private static boolean isGrassyGround(BlockState state) {
        return state.isOf(Blocks.GRASS_BLOCK) || state.isOf(Blocks.MOSS_BLOCK) || state.isOf(Blocks.PODZOL) || state.isOf(Blocks.MYCELIUM)
            || (DenseGrassConfig.INSTANCE.growOnDirt && (state.isOf(Blocks.DIRT) || state.isOf(Blocks.COARSE_DIRT) || state.isOf(Blocks.ROOTED_DIRT)));
    }

    private static boolean isVanillaGrassPlant(BlockState state) {
        return state.isOf(Blocks.SHORT_GRASS) || state.isOf(Blocks.TALL_GRASS) || state.isOf(Blocks.FERN) || state.isOf(Blocks.LARGE_FERN);
    }

    private static int getCachedGrassColor(World world, BlockPos pos) {
        long key = (((long) (pos.getX() >> 2)) << 32) ^ ((pos.getZ() >> 2) & 0xFFFFFFFFL);
        Integer cached = BIOME_COLOR_CACHE.get(key);
        if (cached != null) return cached;
        Biome biome = world.getBiome(pos).value();
        int color = biome.getGrassColorAt(pos.getX(), pos.getZ());
        BIOME_COLOR_CACHE.put(key, color);
        SNOW_BIOME_CACHE.put(key, 0.15f > biome.getTemperature());
        return color;
    }

    private static boolean isSnowyBiome(BlockPos pos) {
        Boolean snow = SNOW_BIOME_CACHE.get((((long) (pos.getX() >> 2)) << 32) ^ ((pos.getZ() >> 2) & 0xFFFFFFFFL));
        return snow != null && snow;
    }

    private static float fastHashFloat(int seed) {
        seed ^= seed << 13; seed ^= seed >>> 17; seed ^= seed << 5;
        return (seed & 0x7FFFFFFF) * 4.6566129E-10f;
    }

        private void renderBlockGrass(Matrix4f matrix, BufferBuilder buffer, World world, BlockPos pos, long nowMs, long recoveryMs, float time, float wStrength, float windDirX, float windDirZ, int distSq, int maxDistSq) {
        DenseGrassConfig cfg = DenseGrassConfig.INSTANCE;
        int bxInt = pos.getX(), byInt = pos.getY(), bzInt = pos.getZ();
        int baseSeed = (bxInt * 73856093) ^ (byInt * 19349663) ^ (bzInt * 83492791);

        int blades = Math.max(1, cfg.grassDensity);
        float distRatio = (float) distSq / Math.max(1f, (float) maxDistSq);
        if (cfg.distantFadePct > 0 && distRatio > 0.22f) {
            float t = MathHelper.clamp((distRatio - 0.22f) / 0.78f, 0.0f, 1.0f);
            float smoothFade = t * t * (3.0f - 2.0f * t) * (cfg.distantFadePct * 0.01f);
            blades = Math.max(1, (int) (blades * (1.0f - smoothFade * 0.85f)));
        }
        if (distSq > 1024) blades = Math.max(2, blades >> 2);
        else if (distSq > 289) blades = Math.max(4, blades >> 1);

        GrassStyle style = cfg.grassStyle;
        MovementStyle moveStyle = cfg.movementStyle;
        int baseColor = getCachedGrassColor(world, pos);

        // القاعدة تأخذ لون بلوكة العشب تحتها بنسبة 100.0% بدون أي تظليل أو تعديل لوني لإعدام الخطوط والسواد نهائياً
        float rBot = ((baseColor >> 16) & 0xFF) * 0.003921569f;
        float gBot = ((baseColor >> 8) & 0xFF) * 0.003921569f;
        float bBot = (baseColor & 0xFF) * 0.003921569f;
        float by = byInt + 1.0f;

        // التخصيص والسطوع والتدرج محصور في الطبقة العلوية والرأس فقط
        float shade = cfg.grassBrightnessPct * 0.01f;
        float rUpper = MathHelper.clamp(rBot * shade, 0.05f, 0.95f);
        float gUpper = MathHelper.clamp(gBot * shade, 0.10f, 0.98f);
        float bUpper = MathHelper.clamp(bBot * shade, 0.03f, 0.82f);

        boolean isVelvet = (style == GrassStyle.VELVET_TUFTS || style == GrassStyle.RIBBON_FUR);
        float styleWidthMult = isVelvet ? 1.45f : ((style == GrassStyle.CLASSIC_BLADES) ? 0.72f : 1.0f);
        float distThickBoost = distSq > 1024 ? 1.45f : (distSq > 289 ? 1.20f : 1.0f);
        float baseWidth = 0.025f * styleWidthMult * (cfg.grassThicknessPct * 0.01f) * distThickBoost;
        float heightScale = cfg.grassHeightPct * 0.01f;
        int activeVarPct = cfg.heightVariationPct;
        if (style == GrassStyle.SILK_LAWN) { heightScale *= 0.65f; activeVarPct = 20; }

        float gradBoost = 1.0f + (cfg.gradientTipPct * 0.0065f);
        float rTopBase = Math.min(1f, rUpper * (gradBoost + 0.12f) + (cfg.gradientTipPct * 0.0016f));
        float gTopBase = Math.min(1f, gUpper * (gradBoost + 0.08f) + (cfg.gradientTipPct * 0.0012f));
        float bTopBase = Math.min(1f, bUpper * Math.max(0.45f, gradBoost - 0.16f));
        if (cfg.customTipColorEnabled && cfg.tipColorBlendPct > 0) {
            float blend = MathHelper.clamp(cfg.tipColorBlendPct * 0.01f, 0.0f, 1.0f);
            rTopBase = MathHelper.lerp(blend, rTopBase, Math.min(1f, (((cfg.customTipColor >> 16) & 0xFF) * 0.003921569f) * shade));
            gTopBase = MathHelper.lerp(blend, gTopBase, Math.min(1f, (((cfg.customTipColor >> 8) & 0xFF) * 0.003921569f) * shade));
            bTopBase = MathHelper.lerp(blend, bTopBase, Math.min(1f, ((cfg.customTipColor & 0xFF) * 0.003921569f) * shade));
        }
        if (cfg.snowyFrostTips && isSnowyBiome(pos)) {
            float frost = world.isRaining() ? 0.68f : 0.45f;
            rTopBase = MathHelper.lerp(frost, rTopBase, 0.94f); gTopBase = MathHelper.lerp(frost, gTopBase, 0.96f); bTopBase = MathHelper.lerp(frost, bTopBase, 1.00f);
        }

        boolean animateThisBlock = cfg.animateDistantGrass || 484 >= distSq;
        boolean isCurvedBlade = 484 >= distSq;
        float flattenMult = cfg.flattenDepthPct * 0.01f;
        float waveScale = Math.max(0.20f, cfg.waveScalePct * 0.01f);
        float hueRange = cfg.hueJitterDeg * 0.0040f;
        float sheenPower = cfg.sheenIntensityPct * 0.01f;
        float clumpSwayX = 0f, clumpSwayZ = 0f, clumpDrop = 0f;
        float rTip = rTopBase, gTip = gTopBase, bTip = bTopBase;
        float seedOffX = fastHashFloat(baseSeed);
        float seedOffZ = fastHashFloat(baseSeed + 99991);
        int i = 0;
        while (i != blades) {
            int s = baseSeed + i * 1664525;
            float gx = (seedOffX + i * 0.75487766f) % 1.0f;
            float gz = (seedOffZ + i * 0.56984029f) % 1.0f;
            float bx = bxInt - 0.60f + gx * 2.20f;
            float bz = bzInt - 0.60f + gz * 2.20f;

            if ((i & 7) == 0) {
                float waveCrest = 0f, lean = 0f;
                if (animateThisBlock) {
                    // 1. الموجة الكبرى العريضة عبر السهل (Macro Wave)
                    float macroAngle = (cfg.windDirection * 0.017453292F) + MathHelper.sin(time * 0.18f) * 0.55f;
                    float mDirX = MathHelper.cos(macroAngle), mDirZ = MathHelper.sin(macroAngle);
                    float macroWave = 0.5f + 0.5f * MathHelper.sin(time * 1.15f - (bx * mDirX + bz * mDirZ) * (0.14f / waveScale));

                    // 2. موجات متفرقة غير منتظمة تتقاطع فوق الموجة الكبرى (Irregular Sub-Gusts)
                    float subAngle = macroAngle + MathHelper.sin(bx * 0.12f - time * 0.35f) * 1.15f + MathHelper.cos(bz * 0.12f + time * 0.28f) * 1.15f;
                    float sDirX = MathHelper.cos(subAngle), sDirZ = MathHelper.sin(subAngle);
                    float subGust = 0.5f + 0.5f * MathHelper.sin(time * 1.85f - (bx * sDirX + bz * sDirZ) * (0.32f / waveScale));

                    float combinedWave = macroWave * 0.62f + (subGust * subGust) * 0.58f;
                    waveCrest = MathHelper.clamp(combinedWave, 0.0f, 1.35f);

                    lean = (moveStyle == MovementStyle.GENTLE_BREEZE) ? (0.10f + waveCrest * 0.32f) * wStrength
                            : ((moveStyle == MovementStyle.STORMY_GUSTS) ? (0.32f + waveCrest * 1.10f) * wStrength
                            : ((moveStyle == MovementStyle.SOFT_CARPET) ? (0.20f + waveCrest * 0.58f) * wStrength
                            : (0.18f + waveCrest * 0.75f) * wStrength));

                    float mixDirX = MathHelper.lerp(0.45f, mDirX, sDirX);
                    float mixDirZ = MathHelper.lerp(0.45f, mDirZ, sDirZ);
                    clumpSwayX = mixDirX * lean;
                    clumpSwayZ = mixDirZ * lean;
                    clumpDrop = lean * 0.30f;
                } else {
                    clumpSwayX = windDirX * 0.10f * wStrength;
                    clumpSwayZ = windDirZ * 0.10f * wStrength;
                    clumpDrop = 0.03f * wStrength;
                }

                float sheenBoost = MathHelper.clamp(waveCrest * wStrength * sheenPower * 0.65f, 0.0f, 0.85f);
                rTip = MathHelper.clamp(rTopBase + sheenBoost * 0.90f, 0.0f, 1.0f);
                gTip = MathHelper.clamp(gTopBase + sheenBoost * 0.95f, 0.0f, 1.0f);
                bTip = MathHelper.clamp(bTopBase + sheenBoost * 0.45f, 0.0f, 1.0f);
            }

            float trailX = 0f, trailZ = 0f, trailDrop = 0f;
            if (400 >= distSq && !TRAILS.isEmpty()) {
                long tKey = (((long) MathHelper.floor(bx * 4.0f)) << 32) ^ (MathHelper.floor(bz * 4.0f) & 0xFFFFFFFFL);
                long[] tr = TRAILS.get(tKey);
                if (tr != null && recoveryMs > (nowMs - tr[0])) {
                    float p = (float) (nowMs - tr[0]) / (float) recoveryMs;
                    float stayBent = (0.5f > p) ? 1.0f : (1.0f - MathHelper.square((p - 0.5f) * 2.0f));
                    trailX = Float.intBitsToFloat((int) tr[1]) * stayBent;
                    trailZ = Float.intBitsToFloat((int) tr[2]) * stayBent;
                    trailDrop = (Math.abs(trailX) + Math.abs(trailZ)) * flattenMult * 0.92f;
                }
            }

            float hRand = fastHashFloat(s + 374761393);
            float varRatio = MathHelper.clamp(activeVarPct * 0.01f, 0.0f, 1.0f);
            float rawHeight = MathHelper.lerp(varRatio, 0.95f, 0.58f + hRand * 0.50f) * heightScale;

            float angle = fastHashFloat(s + 668265263) * 6.2831855f;
            float dirX = MathHelper.cos(angle), dirZ = MathHelper.sin(angle);
            float userSpread = (cfg.spreadAnglePct > 40) ? ((cfg.spreadAnglePct - 40) * 0.004f * rawHeight) : 0.0f;
            float naturalCurve = (0.08f + fastHashFloat(s + 91234567) * 0.12f) * rawHeight;

            float motionScale = Math.max(0.25f, rawHeight);
            float swayX = dirX * (userSpread + naturalCurve) + (clumpSwayX + trailX) * motionScale;
            float swayZ = dirZ * (userSpread + naturalCurve) + (clumpSwayZ + trailZ) * motionScale;
            float totalBend = MathHelper.sqrt(swayX * swayX + swayZ * swayZ);
            float tipY = by + Math.max(0.08f, rawHeight - (totalBend * 0.25f + (clumpDrop + trailDrop) * motionScale));
            float dx = dirX * baseWidth, dz = dirZ * baseWidth;

            float hueShift = (fastHashFloat(s + 77777) - 0.5f) * 2.0f * hueRange;
            float leafShade = 0.88f + fastHashFloat(s + 12345) * 0.24f;
            float rT = MathHelper.clamp((rTip + hueShift) * leafShade, 0.0f, 1.0f);
            float gT = MathHelper.clamp((gTip + hueShift * 0.45f) * leafShade, 0.0f, 1.0f);
            float bT = MathHelper.clamp((bTip - hueShift * 0.65f) * leafShade, 0.0f, 1.0f);

            if (isCurvedBlade) {
                // كل الشعيرات القريبة والمتوسطة مقوسة بانسيابية (لا أشواك مستقيمة) + القاعدة مطابقة 100% للون الأرض
                float midY = by + (tipY - by) * 0.54f;
                float midX = bx + swayX * 0.30f, midZ = bz + swayZ * 0.30f;
                float tipX = bx + swayX * 1.15f, tipZ = bz + swayZ * 1.15f;
                float rMid = MathHelper.lerp(0.45f, rBot, rT), gMid = MathHelper.lerp(0.45f, gBot, gT), bMid = MathHelper.lerp(0.45f, bBot, bT);
                float dxMid = dx * 0.52f, dzMid = dz * 0.52f;
                buffer.vertex(matrix, bx - dx, by, bz - dz).color(rBot, gBot, bBot, 1.0f);
                buffer.vertex(matrix, bx + dx, by, bz + dz).color(rBot, gBot, bBot, 1.0f);
                buffer.vertex(matrix, midX + dxMid, midY, midZ + dzMid).color(rMid, gMid, bMid, 1.0f);
                buffer.vertex(matrix, bx - dx, by, bz - dz).color(rBot, gBot, bBot, 1.0f);
                buffer.vertex(matrix, midX + dxMid, midY, midZ + dzMid).color(rMid, gMid, bMid, 1.0f);
                if (isVelvet) {
                    float dxTip = dx * 0.34f, dzTip = dz * 0.34f;
                    buffer.vertex(matrix, tipX + dxTip, tipY, tipZ + dzTip).color(rT, gT, bT, 1.0f);
                    buffer.vertex(matrix, bx - dx, by, bz - dz).color(rBot, gBot, bBot, 1.0f);
                    buffer.vertex(matrix, tipX + dxTip, tipY, tipZ + dzTip).color(rT, gT, bT, 1.0f);
                    buffer.vertex(matrix, tipX - dxTip, tipY, tipZ - dzTip).color(rT, gT, bT, 1.0f);
                } else {
                    buffer.vertex(matrix, tipX, tipY, tipZ).color(rT, gT, bT, 1.0f);
                }
            } else {
                buffer.vertex(matrix, bx - dx, by, bz - dz).color(rBot, gBot, bBot, 1.0f);
                buffer.vertex(matrix, bx + dx, by, bz + dz).color(rBot, gBot, bBot, 1.0f);
                buffer.vertex(matrix, bx + swayX, tipY, bz + swayZ).color(rT, gT, bT, 1.0f);
            }
            i++;
        }
    }
}
