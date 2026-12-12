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
    private static final Map<Long, long[]> SUB_TRAILS = new HashMap<>(2048);
    private static final List<float[]> WIND_PARTICLES = new ArrayList<>(96);
    private static long lastCacheClearTick = 0;

    @Override
    public void onInitializeClient() {
        DenseGrassConfig.load();

        WorldRenderEvents.AFTER_TRANSLUCENT.register(context -> {
            if (!DenseGrassConfig.INSTANCE.enabled) return;
            MinecraftClient client = MinecraftClient.getInstance();
            World world = client.world;
            Entity camEntity = client.getCameraEntity();
            if (world == null || camEntity == null) return;

            long worldTime = world.getTime();
            if (worldTime - lastCacheClearTick > 300) {
                BIOME_COLOR_CACHE.clear(); SNOW_BIOME_CACHE.clear(); lastCacheClearTick = worldTime;
            }

            long recoveryTicks = Math.max(1L, DenseGrassConfig.INSTANCE.trailRecoverySec * 20L);
            if (!SUB_TRAILS.isEmpty() && (worldTime & 3) == 0) {
                SUB_TRAILS.entrySet().removeIf(e -> worldTime - e.getValue()[0] > recoveryTicks);
            }

            float weatherMult = world.isThundering() ? 2.15f : (world.isRaining() ? 1.60f : 1.0f);
            Vec3d camPos = context.camera().getPos();
            float yawRad = context.camera().getYaw() * 0.017453292F;
            double lookX = -MathHelper.sin(yawRad), lookZ = MathHelper.cos(yawRad);

            MatrixStack matrices = context.matrixStack();
            if (matrices == null) return;
            matrices.push();
            matrices.translate(-camPos.x, -camPos.y, -camPos.z);

            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.setShader(GameRenderer::getPositionColorProgram);

            BufferBuilder buffer = Tessellator.getInstance().begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_COLOR);
            Matrix4f matrix = matrices.peek().getPositionMatrix();

            BlockPos center = camEntity.getBlockPos();
            int renderRadius = MathHelper.clamp(DenseGrassConfig.INSTANCE.renderChunks, 1, 16) * 16;
            int renderRadiusSq = renderRadius * renderRadius;
            float tickDelta = context.tickCounter().getTickDelta(true);
            float windSpeed = DenseGrassConfig.INSTANCE.windSpeedPct * 0.01f;
            float wStrength = (DenseGrassConfig.INSTANCE.windStrengthPct * 0.01f) * weatherMult;
            float time = (worldTime + tickDelta) * 0.055f * windSpeed * (weatherMult > 1.0f ? 1.25f : 1.0f);

            List<Entity> entities = DenseGrassConfig.INSTANCE.entityPhysics ?
                    world.getOtherEntities(null, camEntity.getBoundingBox().expand(Math.min(renderRadius, 24))) : List.of();
            if (DenseGrassConfig.INSTANCE.entityPhysics && !entities.contains(camEntity)) {
                entities = new ArrayList<>(entities); entities.add(camEntity);
            }
            if (DenseGrassConfig.INSTANCE.entityPhysics && DenseGrassConfig.INSTANCE.trailRecoverySec > 0 && !entities.isEmpty()) {
                float pushPower = DenseGrassConfig.INSTANCE.pushForcePct * 0.01f;
                float pushRad = 1.35f * (DenseGrassConfig.INSTANCE.pushRadiusPct * 0.01f);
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
                            if (dSq < pushRad * pushRad && dSq > 0.0004) {
                                float dist = (float) Math.sqrt(dSq);
                                float falloff = (pushRad - dist) / pushRad;
                                float f = falloff * falloff * pushPower * 1.40f;
                                long key = (((long) (cx + ox)) << 32) ^ ((cz + oz) & 0xFFFFFFFFL);
                                SUB_TRAILS.put(key, new long[]{worldTime, Float.floatToIntBits(((float) dx / dist) * f), Float.floatToIntBits(((float) dz / dist) * f)});
                            }
                        }
                    }
                }
            }

            float windRad = DenseGrassConfig.INSTANCE.windDirection * 0.017453292F;
            float windDirX = MathHelper.cos(windRad), windDirZ = MathHelper.sin(windRad);

            if (DenseGrassConfig.INSTANCE.enableParticles && wStrength > 0.65f && WIND_PARTICLES.size() < 80) {
                if ((0.5f + 0.5f * MathHelper.sin(time * 1.15f)) > 0.72f && world.random.nextFloat() < 0.40f) {
                    int rx = center.getX() + world.random.nextInt(25) - 12, rz = center.getZ() + world.random.nextInt(25) - 12;
                    for (int sy = 5; sy >= -5; sy--) {
                        BlockPos sp = new BlockPos(rx, center.getY() + sy, rz);
                        if (isGrassyGround(world.getBlockState(sp)) && world.getBlockState(sp.up()).isAir()) {
                            int col = getCachedGrassColor(world, sp);
                            float r = MathHelper.clamp(((col >> 16) & 0xFF) / 255f, 0.15f, 0.85f);
                            float g = MathHelper.clamp(((col >> 8) & 0xFF) / 255f, 0.30f, 0.95f);
                            float b = MathHelper.clamp((col & 0xFF) / 255f, 0.10f, 0.65f);
                            float spd = (0.05f + world.random.nextFloat() * 0.05f) * Math.min(2.0f, wStrength);
                            WIND_PARTICLES.add(new float[]{sp.getX() + world.random.nextFloat(), sp.getY() + 1.4f, sp.getZ() + world.random.nextFloat(),
                                windDirX * spd, 0.018f, windDirZ * spd, world.random.nextFloat() * 6.28f, r, g, b, 50f});
                            break;
                        }
                    }
                }
            }

            BlockPos.Mutable pos = new BlockPos.Mutable();
            for (int x = -renderRadius; x <= renderRadius; x++) {
                int xSq = x * x;
                for (int z = -renderRadius; z <= renderRadius; z++) {
                    int distSq = xSq + z * z;
                    if (distSq > renderRadiusSq || (distSq > 36 && (x * lookX + z * lookZ) < -Math.sqrt(distSq) * 0.30)) continue;
                    int wx = center.getX() + x, wz = center.getZ() + z;
                    for (int y = -32; y <= 32; y++) {
                        int wy = center.getY() + y;
                        pos.set(wx, wy, wz);
                        if (isGrassyGround(world.getBlockState(pos))) {
                            pos.setY(wy + 1);
                            BlockState above = world.getBlockState(pos);
                            if (above.isAir() || isVanillaGrassPlant(above)) {
                                pos.setY(wy);
                                double cDist = (wx + 0.5 - camPos.x) * (wx + 0.5 - camPos.x) + (wy + 1.0 - camPos.y) * (wy + 1.0 - camPos.y) + (wz + 0.5 - camPos.z) * (wz + 0.5 - camPos.z);
                                renderBlockGrass(matrix, buffer, world, pos, entities, worldTime, tickDelta, time, wStrength, windDirX, windDirZ, (int) cDist);
                            }
                        }
                    }
                }
            }
            Iterator<float[]> pit = WIND_PARTICLES.iterator();
            while (pit.hasNext()) {
                float[] pt = pit.next();
                pt[0] += pt[3]; pt[1] += pt[4] + MathHelper.sin(pt[6]) * 0.008f; pt[2] += pt[5];
                pt[4] -= 0.0007f; pt[6] += 0.18f; pt[10] -= 1.0f;
                if (pt[10] <= 0) { pit.remove(); continue; }
                float ca = MathHelper.cos(pt[6]) * 0.015f, sa = MathHelper.sin(pt[6]) * 0.015f;
                buffer.vertex(matrix, pt[0] - ca, pt[1], pt[2] - sa).color(pt[7] * 0.75f, pt[8] * 0.8f, pt[9] * 0.75f, 1.0f);
                buffer.vertex(matrix, pt[0] + ca, pt[1], pt[2] + sa).color(pt[7] * 0.75f, pt[8] * 0.8f, pt[9] * 0.75f, 1.0f);
                buffer.vertex(matrix, pt[0] + sa * 1.4f, pt[1] + 0.06f, pt[2] - ca * 1.4f).color(Math.min(1f, pt[7] * 1.25f), Math.min(1f, pt[8] * 1.25f), Math.min(1f, pt[9] * 1.15f), 1.0f);
            }

            BuiltBuffer built = buffer.endNullable();
            if (built != null) BufferRenderer.drawWithGlobalProgram(built);
            RenderSystem.enableCull(); RenderSystem.disableBlend(); matrices.pop();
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
        BIOME_COLOR_CACHE.put(key, color); SNOW_BIOME_CACHE.put(key, biome.getTemperature() < 0.15f);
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

    private void renderBlockGrass(Matrix4f matrix, BufferBuilder buffer, World world, BlockPos pos, List<Entity> entities, long worldTime, float tickDelta, float time, float wStrength, float windDirX, float windDirZ, int distSq) {
        BlockState aboveState = world.getBlockState(pos.up());
        if (!aboveState.isAir() && !isVanillaGrassPlant(aboveState)) return;

        DenseGrassConfig cfg = DenseGrassConfig.INSTANCE;
        int bxInt = pos.getX(), byInt = pos.getY(), bzInt = pos.getZ();
        int baseSeed = (bxInt * 73856093) ^ (byInt * 19349663) ^ (bzInt * 83492791);
        int baseColor = getCachedGrassColor(world, pos);
        float shade = cfg.grassBrightnessPct * 0.01f;
        float rBase = MathHelper.clamp((((baseColor >> 16) & 0xFF) * 0.003921569f) * shade, 0.05f, 0.92f);
        float gBase = MathHelper.clamp((((baseColor >> 8) & 0xFF) * 0.003921569f) * shade, 0.10f, 0.98f);
        float bBase = MathHelper.clamp(((baseColor & 0xFF) * 0.003921569f) * shade, 0.03f, 0.78f);

        float rootBlend = MathHelper.clamp(cfg.rootShadowPct * 0.01f, 0.30f, 1.0f);
        float rBot = rBase * rootBlend, gBot = gBase * rootBlend, bBot = bBase * rootBlend;
        float by = byInt + 1.0f;

        GrassStyle style = cfg.grassStyle;
        MovementStyle moveStyle = cfg.movementStyle;
        int blades = Math.max(1, cfg.grassDensity);
        if (style == GrassStyle.PRISMATIC_3D || style == GrassStyle.TWIN_SPIKES || style == GrassStyle.VELVET_TUFTS) blades = Math.max(1, (int) (blades * 0.75f));
        float lodMult = distSq > 2304 ? 2.15f : (distSq > 484 ? 1.55f : 1.0f);
        if (distSq > 2304) blades = Math.max(4, blades >> 2); else if (distSq > 484) blades = Math.max(6, blades >> 1);

        float styleWidthMult = (style == GrassStyle.VELVET_TUFTS || style == GrassStyle.SILK_LAWN) ? 2.15f : ((style == GrassStyle.RIBBON_FUR) ? 1.95f : (style == GrassStyle.PRISMATIC_3D ? 1.65f : (style == GrassStyle.CLASSIC_BLADES ? 0.70f : 1.15f)));
        float baseWidth = 0.054f * styleWidthMult * (cfg.grassThicknessPct * 0.01f) * lodMult;
        float heightScale = cfg.grassHeightPct * 0.01f;
        float heightVar = MathHelper.clamp(cfg.heightVariationPct * 0.01f, 0.0f, 1.0f);
        float spread = cfg.spreadAnglePct * 0.01f;
        if (style == GrassStyle.WILD_MEADOW) spread *= 1.45f;
        if (style == GrassStyle.CLASSIC_BLADES) spread *= 0.45f;
        if (style == GrassStyle.SILK_LAWN) { heightScale *= 0.58f; heightVar = 0.16f; }
        float tipBoost = (style == GrassStyle.VELVET_TUFTS || style == GrassStyle.SILK_LAWN) ? 1.24f : 1.12f;
        float rTopBase = Math.min(1f, rBase * tipBoost), gTopBase = Math.min(1f, gBase * (tipBoost + 0.04f)), bTopBase = Math.min(1f, bBase * (tipBoost - 0.04f));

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

        float pushPower = cfg.pushForcePct * 0.01f;
        float pushRad = 1.5f * (cfg.pushRadiusPct * 0.01f);
        float pushRadSq = pushRad * pushRad;
        float flattenMult = cfg.flattenDepthPct * 0.01f;
        float freqScale = 1.0f / Math.max(0.15f, cfg.waveScalePct * 0.01f);
        float colorVar = MathHelper.clamp(cfg.colorVariationPct * 0.01f, 0.0f, 1.0f);
        float sheenPower = cfg.sheenIntensityPct * 0.01f;
        int gridSide = Math.max(1, (int) Math.ceil(Math.sqrt(blades)));
        float cellStep = 1.32f / gridSide;
        float clumpSwayX = 0f, clumpSwayZ = 0f, clumpDrop = 0f;
        float rTip = rTopBase, gTip = gTopBase, bTip = bTopBase;
        long recTicks = Math.max(1L, cfg.trailRecoverySec * 20L);

        for (int i = 0; i < blades; i++) {
            int s = baseSeed + i * 1664525;
            int gx = i % gridSide, gz = (i / gridSide) % gridSide;
            float bx = bxInt - 0.16f + (gx + fastHashFloat(s)) * cellStep;
            float bz = bzInt - 0.16f + (gz + fastHashFloat(s + 1013904223)) * cellStep;

            if ((i & 7) == 0) {
                float curve = MathHelper.sin(bz * 0.22f * freqScale + time * 0.55f) * 2.8f + MathHelper.cos(bx * 0.18f * freqScale - time * 0.42f) * 2.1f;
                float waveFront = 0.5f + 0.5f * MathHelper.sin(time * 1.15f - ((bx * 0.20f + bz * 0.15f) * freqScale + curve * 0.30f));
                float waveCrest = waveFront * waveFront;
                float lean = (moveStyle == MovementStyle.GENTLE_BREEZE) ? (0.08f + waveCrest * 0.25f) * wStrength
                        : ((moveStyle == MovementStyle.STORMY_GUSTS) ? (0.30f + waveCrest * 0.95f) * wStrength
                        : ((moveStyle == MovementStyle.SOFT_CARPET) ? (0.20f + waveCrest * 0.48f) * wStrength
                        : (0.18f + waveCrest * 0.65f) * wStrength));

                float entPushX = 0f, entPushZ = 0f, entDrop = 0f;
                if (!entities.isEmpty() && cfg.trailRecoverySec == 0) {
                    for (Entity e : entities) {
                        if (Math.abs(e.getY() - by) > 1.8) continue;
                        double dx = bx - MathHelper.lerp(tickDelta, e.prevX, e.getX());
                        double dz = bz - MathHelper.lerp(tickDelta, e.prevZ, e.getZ());
                        double dSq = dx * dx + dz * dz;
                        if (dSq < pushRadSq && dSq > 0.0004) {
                            float dist = (float) Math.sqrt(dSq);
                            float falloff = (pushRad - dist) / pushRad;
                            float f = falloff * falloff * pushPower * 1.45f;
                            entPushX += ((float) dx / dist) * f;
                            entPushZ += ((float) dz / dist) * f;
                            entDrop += f * flattenMult;
                        }
                    }
                }
                clumpSwayX = windDirX * lean + entPushX;
                clumpSwayZ = windDirZ * lean + entPushZ;
                clumpDrop = lean * 0.32f + entDrop;

                int clumpSeed = baseSeed + (i >> 3) * 97531;
                float tintShift = 1.0f + (fastHashFloat(clumpSeed + 77777) - 0.5f) * 2.0f * colorVar;
                float sheenBoost = MathHelper.clamp(waveCrest * wStrength * sheenPower * 0.48f, 0.0f, 0.55f);
                rTip = MathHelper.clamp(rTopBase * tintShift + sheenBoost * 0.95f, 0.0f, 1.0f);
                gTip = MathHelper.clamp(gTopBase * tintShift + sheenBoost * 1.00f, 0.0f, 1.0f);
                bTip = MathHelper.clamp(bTopBase * tintShift + sheenBoost * 0.65f, 0.0f, 1.0f);
            }

            float trailX = 0f, trailZ = 0f, trailDrop = 0f;
            if (!SUB_TRAILS.isEmpty()) {
                long tKey = (((long) MathHelper.floor(bx * 4.0f)) << 32) ^ (MathHelper.floor(bz * 4.0f) & 0xFFFFFFFFL);
                long[] tr = SUB_TRAILS.get(tKey);
                if (tr != null && (worldTime - tr[0]) < recTicks) {
                    float p = (float) (worldTime - tr[0]) / (float) recTicks;
                    float stayBent = 1.0f - (p * p * (3.0f - 2.0f * p));
                    trailX = Float.intBitsToFloat((int) tr[1]) * stayBent;
                    trailZ = Float.intBitsToFloat((int) tr[2]) * stayBent;
                    trailDrop = (Math.abs(trailX) + Math.abs(trailZ)) * flattenMult * 0.65f;
                }
            }

            float hRand = fastHashFloat(s + 374761393);
            float mix = (style == GrassStyle.SILK_LAWN) ? 0.16f : MathHelper.clamp((heightVar + cfg.shortTuftRatioPct * 0.01f) * 0.5f, 0.0f, 1.0f);
            float rawHeight = MathHelper.lerp(mix, 1.0f, 0.14f + (float) Math.pow(hRand, 1.0f + mix * 2.5f) * 1.15f) * heightScale;
            float angle = fastHashFloat(s + 668265263) * 6.2831855f;
            float dirX = MathHelper.cos(angle), dirZ = MathHelper.sin(angle);
            float naturalArch = (0.04f + spread * 0.22f + fastHashFloat(s + 91234567) * 0.08f) * rawHeight;
            float bladeWave = MathHelper.sin(time * 2.2f - (bx * windDirX + bz * windDirZ) * 1.4f + fastHashFloat(s + 445566) * 1.6f);
            float bladeFlutter = (0.05f + fastHashFloat(s + 889900) * 0.06f) * wStrength;
            float indSwayX = windDirX * (bladeWave * bladeFlutter) - windDirZ * (bladeWave * bladeFlutter * 0.25f);
            float indSwayZ = windDirZ * (bladeWave * bladeFlutter) + windDirX * (bladeWave * bladeFlutter * 0.25f);

            float heightSq = rawHeight * rawHeight;
            float swayX = dirX * naturalArch + (clumpSwayX + indSwayX + trailX) * heightSq;
            float swayZ = dirZ * naturalArch + (clumpSwayZ + indSwayZ + trailZ) * heightSq;
            float totalBend = MathHelper.sqrt(swayX * swayX + swayZ * swayZ);
            float tipY = by + Math.max(0.06f, rawHeight - (totalBend * 0.24f + (clumpDrop + trailDrop) * heightSq));
            float dx = dirX * baseWidth, dz = dirZ * baseWidth;

            if (style == GrassStyle.VELVET_TUFTS || style == GrassStyle.SILK_LAWN) {
                float midY = by + (tipY - by) * 0.54f;
                float midX = bx + swayX * 0.34f, midZ = bz + swayZ * 0.34f;
                float tipX = bx + swayX * 1.12f, tipZ = bz + swayZ * 1.12f;
                float rMid = MathHelper.lerp(0.55f, rBot, rTip), gMid = MathHelper.lerp(0.55f, gBot, gTip), bMid = MathHelper.lerp(0.55f, bBot, bTip);
                float dxMid = dx * 0.68f, dzMid = dz * 0.68f, dxTip = dx * 0.20f, dzTip = dz * 0.20f;
                buffer.vertex(matrix, bx - dx, by, bz - dz).color(rBot, gBot, bBot, 1.0f);
                buffer.vertex(matrix, bx + dx, by, bz + dz).color(rBot, gBot, bBot, 1.0f);
                buffer.vertex(matrix, midX + dxMid, midY, midZ + dzMid).color(rMid, gMid, bMid, 1.0f);
                buffer.vertex(matrix, bx - dx, by, bz - dz).color(rBot, gBot, bBot, 1.0f);
                buffer.vertex(matrix, midX + dxMid, midY, midZ + dzMid).color(rMid, gMid, bMid, 1.0f);
                buffer.vertex(matrix, midX - dxMid, midY, midZ - dzMid).color(rMid, gMid, bMid, 1.0f);
                buffer.vertex(matrix, midX - dxMid, midY, midZ - dzMid).color(rMid, gMid, bMid, 1.0f);
                buffer.vertex(matrix, midX + dxMid, midY, midZ + dzMid).color(rMid, gMid, bMid, 1.0f);
                buffer.vertex(matrix, tipX + dxTip, tipY, tipZ + dzTip).color(rTip, gTip, bTip, 1.0f);
                buffer.vertex(matrix, midX - dxMid, midY, midZ - dzMid).color(rMid, gMid, bMid, 1.0f);
                buffer.vertex(matrix, tipX + dxTip, tipY, tipZ + dzTip).color(rTip, gTip, bTip, 1.0f);
                buffer.vertex(matrix, tipX - dxTip, tipY, tipZ - dzTip).color(rTip, gTip, bTip, 1.0f);
            } else if (style == GrassStyle.PRISMATIC_3D) {
                float perpX = -dz * 0.75f, perpZ = dx * 0.75f;
                float tipX = bx + swayX + perpX * 0.35f, tipZ = bz + swayZ + perpZ * 0.35f;
                buffer.vertex(matrix, bx - dx, by, bz - dz).color(rBot, gBot, bBot, 1.0f);
                buffer.vertex(matrix, bx + perpX, by, bz + perpZ).color(rBot * 1.15f, gBot * 1.15f, bBot * 1.15f, 1.0f);
                buffer.vertex(matrix, tipX, tipY, tipZ).color(Math.min(1f, rTip * 1.08f), Math.min(1f, gTip * 1.06f), Math.min(1f, bTip * 1.04f), 1.0f);
                buffer.vertex(matrix, bx + perpX, by, bz + perpZ).color(rBot * 1.15f, gBot * 1.15f, bBot * 1.15f, 1.0f);
                buffer.vertex(matrix, bx + dx, by, bz + dz).color(rBot * 0.85f, gBot * 0.88f, bBot * 0.85f, 1.0f);
                buffer.vertex(matrix, tipX, tipY, tipZ).color(rTip * 0.75f, gTip * 0.80f, bTip * 0.75f, 1.0f);
            } else {
                buffer.vertex(matrix, bx - dx, by, bz - dz).color(rBot, gBot, bBot, 1.0f);
                buffer.vertex(matrix, bx + dx, by, bz + dz).color(rBot, gBot, bBot, 1.0f);
buffer.vertex(matrix, bx + swayX, tipY, bz + swayZ).color(rTip, gTip, bTip, 1.0f);
}
}
}
}
