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
                                renderBlockGrass(matrix, buffer, world, pos, entities, tickDelta, time, wStrength, windDirX, windDirZ, (int) cDist);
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
    private void renderBlockGrass(Matrix4f matrix, BufferBuilder buffer, World world, BlockPos pos, List<Entity> entities, float tickDelta, float time, float wStrength, float windDirX, float windDirZ, int distSq) {
        DenseGrassConfig cfg = DenseGrassConfig.INSTANCE;
        int bxInt = pos.getX(), byInt = pos.getY(), bzInt = pos.getZ();
        int baseSeed = (bxInt * 73856093) ^ (byInt * 19349663) ^ (bzInt * 83492791);
        int baseColor = getCachedGrassColor(world, pos);
        float shade = cfg.grassBrightnessPct * 0.01f;
        float rBase = MathHelper.clamp((((baseColor >> 16) & 0xFF) * 0.003921569f) * shade, 0.05f, 0.90f);
        float gBase = MathHelper.clamp((((baseColor >> 8) & 0xFF) * 0.003921569f) * shade, 0.10f, 0.98f);
        float bBase = MathHelper.clamp(((baseColor & 0xFF) * 0.003921569f) * shade, 0.03f, 0.75f);

        float shadow = MathHelper.clamp(cfg.rootShadowPct * 0.01f, 0.1f, 1.0f);
        float rBot = rBase * shadow, gBot = gBase * (shadow + 0.04f), bBot = bBase * shadow;
        float by = byInt + 1.0f;

        if (distSq < 2304) {
            float uY = by + 0.012f;
            float uR = rBot * 0.88f, uG = gBot * 0.90f, uB = bBot * 0.88f;
            buffer.vertex(matrix, bxInt - 0.02f, uY, bzInt - 0.02f).color(uR, uG, uB, 1.0f);
            buffer.vertex(matrix, bxInt + 1.02f, uY, bzInt - 0.02f).color(uR, uG, uB, 1.0f);
            buffer.vertex(matrix, bxInt + 1.02f, uY, bzInt + 1.02f).color(uR, uG, uB, 1.0f);
            buffer.vertex(matrix, bxInt - 0.02f, uY, bzInt - 0.02f).color(uR, uG, uB, 1.0f);
            buffer.vertex(matrix, bxInt + 1.02f, uY, bzInt + 1.02f).color(uR, uG, uB, 1.0f);
            buffer.vertex(matrix, bxInt - 0.02f, uY, bzInt + 1.02f).color(uR, uG, uB, 1.0f);
        }

        GrassStyle style = cfg.grassStyle;
        MovementStyle moveStyle = cfg.movementStyle;
        int blades = Math.max(1, cfg.grassDensity);
        if (style == GrassStyle.PRISMATIC_3D || style == GrassStyle.TWIN_SPIKES || style == GrassStyle.VELVET_TUFTS) blades = Math.max(1, (int) (blades * 0.75f));
        float lodMult = distSq > 2304 ? 2.15f : (distSq > 484 ? 1.55f : 1.0f);
        if (distSq > 2304) blades = Math.max(4, blades >> 2); else if (distSq > 484) blades = Math.max(6, blades >> 1);

        float styleWidthMult = (style == GrassStyle.VELVET_TUFTS) ? 2.10f : ((style == GrassStyle.RIBBON_FUR) ? 1.95f : (style == GrassStyle.PRISMATIC_3D ? 1.65f : (style == GrassStyle.CLASSIC_BLADES ? 0.70f : 1.15f)));
        float baseWidth = 0.052f * styleWidthMult * (cfg.grassThicknessPct * 0.01f) * lodMult;
        float heightScale = cfg.grassHeightPct * 0.01f;
        float heightVar = MathHelper.clamp(cfg.heightVariationPct * 0.01f, 0.0f, 1.0f);
        float spread = cfg.spreadAnglePct * 0.01f;
        if (style == GrassStyle.WILD_MEADOW) spread *= 1.45f;
        if (style == GrassStyle.CLASSIC_BLADES) spread *= 0.45f;
        if (style == GrassStyle.VELVET_TUFTS) spread *= 0.85f;

        float tipBoost = (style == GrassStyle.VELVET_TUFTS) ? 1.28f : 1.12f;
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
        float cellStep = 1.0f / gridSide;
        float clumpCenterX = bxInt + 0.5f, clumpCenterZ = bzInt + 0.5f, clumpSwayX = 0f, clumpSwayZ = 0f, clumpDrop = 0f;
        float rTip = rTopBase, gTip = gTopBase, bTip = bTopBase;
        for (int i = 0; i < blades; i++) {
            int s = baseSeed + i * 1664525;
            int gx = i % gridSide, gz = (i / gridSide) % gridSide;
            float bx = bxInt + MathHelper.clamp((gx + fastHashFloat(s)) * cellStep, -0.04f, 1.04f);
            float bz = bzInt + MathHelper.clamp((gz + fastHashFloat(s + 1013904223)) * cellStep, -0.04f, 1.04f);

            if ((i & 3) == 0) {
                int clumpSeed = baseSeed + (i >> 2) * 97531;
                clumpCenterX = bx;
                clumpCenterZ = bz;

                float waveCrest, lean;
                if (moveStyle == MovementStyle.SOFT_CARPET) {
                    float smoothWave = 0.5f + 0.5f * MathHelper.sin(time * 0.75f - (clumpCenterX * 0.12f + clumpCenterZ * 0.12f) * freqScale);
                    waveCrest = smoothWave * smoothWave;
                    lean = (0.18f + waveCrest * 0.36f) * wStrength;
                } else if (moveStyle == MovementStyle.GENTLE_BREEZE) {
                    waveCrest = 0.5f + 0.5f * MathHelper.sin(time * 0.55f + clumpCenterX * 0.25f);
                    lean = (0.05f + waveCrest * 0.16f) * wStrength;
                } else if (moveStyle == MovementStyle.STORMY_GUSTS) {
                    float gust = MathHelper.sin(time * 1.85f - (clumpCenterX * 0.22f + clumpCenterZ * 0.18f) * freqScale);
                    waveCrest = Math.max(0f, gust);
                    lean = (0.25f + waveCrest * 0.75f) * wStrength;
                } else {
                    float curve = MathHelper.sin(clumpCenterZ * 0.20f * freqScale + time * 0.42f) * 3.8f + MathHelper.cos(clumpCenterX * 0.16f * freqScale - time * 0.32f) * 2.4f;
                    float waveFront = 0.5f + 0.5f * MathHelper.sin(time * 1.05f - ((clumpCenterX * 0.18f + clumpCenterZ * 0.13f) * freqScale + curve * 0.25f));
                    waveCrest = waveFront * waveFront;
                    lean = (0.14f + waveCrest * 0.52f) * wStrength;
                }

                float entPushX = 0f, entPushZ = 0f, entDrop = 0f;
                if (!entities.isEmpty()) {
                    for (Entity e : entities) {
                        if (Math.abs(e.getY() - by) > 1.8) continue;
                        double dx = clumpCenterX - MathHelper.lerp(tickDelta, e.prevX, e.getX());
                        double dz = clumpCenterZ - MathHelper.lerp(tickDelta, e.prevZ, e.getZ());
                        double dSq = dx * dx + dz * dz;
                        if (dSq < pushRadSq && dSq > 0.0004) {
                            float dist = (float) Math.sqrt(dSq);
                            float falloff = (pushRad - dist) / pushRad;
                            float f = falloff * falloff * pushPower * 1.35f;
                            entPushX += ((float) dx / dist) * f;
                            entPushZ += ((float) dz / dist) * f;
                            entDrop += f * flattenMult;
                        }
                    }
                }

                clumpSwayX = windDirX * lean + entPushX;
                clumpSwayZ = windDirZ * lean + MathHelper.cos(time * 0.85f + clumpCenterX * 0.15f) * 0.05f + entPushZ;
                clumpDrop = lean * 0.28f + entDrop;

                float tintShift = 1.0f + (fastHashFloat(clumpSeed + 77777) - 0.5f) * 2.0f * colorVar;
                float sheenBoost = MathHelper.clamp(waveCrest * wStrength * sheenPower * 0.45f, 0.0f, 0.55f);
                rTip = MathHelper.clamp(rTopBase * tintShift + sheenBoost * 0.95f, 0.0f, 1.0f);
                gTip = MathHelper.clamp(gTopBase * tintShift + sheenBoost * 1.00f, 0.0f, 1.0f);
                bTip = MathHelper.clamp(bTopBase * tintShift + sheenBoost * 0.65f, 0.0f, 1.0f);
            }

                        float hRand = fastHashFloat(s + 374761393);
            float mix = MathHelper.clamp((heightVar + cfg.shortTuftRatioPct * 0.01f) * 0.5f, 0.0f, 1.0f);
            float rawHeight = MathHelper.lerp(mix, 1.0f, 0.14f + (float) Math.pow(hRand, 1.0f + mix * 2.5f) * 1.15f) * heightScale;

            float angle = fastHashFloat(s + 668265263) * 6.2831855f;
            float dirX = MathHelper.cos(angle), dirZ = MathHelper.sin(angle);
            float naturalTilt = (spread * 0.72f + fastHashFloat(s + 91234567) * spread * 0.65f) * rawHeight;
            float heightSq = rawHeight * rawHeight;
            float jitterScale = (moveStyle == MovementStyle.SOFT_CARPET) ? 0.015f : 0.055f;
            float swayX = dirX * naturalTilt + (clumpSwayX + MathHelper.sin(time * 3.4f + i * 2.399f + bx * 1.7f) * jitterScale * wStrength) * heightSq;
            float swayZ = dirZ * naturalTilt + (clumpSwayZ + MathHelper.cos(time * 3.4f + i * 2.399f + bz * 1.9f) * jitterScale * wStrength) * heightSq;
            float tipY = by + Math.max(0.06f, rawHeight - (naturalTilt * 0.24f + clumpDrop * heightSq));
            float dx = dirX * baseWidth, dz = dirZ * baseWidth;

            if (style == GrassStyle.VELVET_TUFTS) {
                float midY = by + (tipY - by) * 0.52f;
                float midX = bx + swayX * 0.36f, midZ = bz + swayZ * 0.36f;
                float tipX = bx + swayX * 1.08f, tipZ = bz + swayZ * 1.08f;
                float rMid = MathHelper.lerp(0.55f, rBot, rTip), gMid = MathHelper.lerp(0.55f, gBot, gTip), bMid = MathHelper.lerp(0.55f, bBot, bTip);
                float dxMid = dx * 0.72f, dzMid = dz * 0.72f, dxTip = dx * 0.26f, dzTip = dz * 0.26f;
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
            } else if (style == GrassStyle.TWIN_SPIKES) {
                buffer.vertex(matrix, bx - dx, by, bz - dz).color(rBot, gBot, bBot, 1.0f);
                buffer.vertex(matrix, bx + dx, by, bz + dz).color(rBot, gBot, bBot, 1.0f);
                buffer.vertex(matrix, bx + swayX - dz * 1.8f, tipY, bz + swayZ + dx * 1.8f).color(rTip, gTip, bTip, 1.0f);
                buffer.vertex(matrix, bx - dz, by, bz + dx).color(rBot * 0.9f, gBot * 0.9f, bBot * 0.9f, 1.0f);
                buffer.vertex(matrix, bx + dz, by, bz - dx).color(rBot * 0.9f, gBot * 0.9f, bBot * 0.9f, 1.0f);
                buffer.vertex(matrix, bx + swayX + dz * 1.8f, tipY * 0.96f, bz + swayZ - dx * 1.8f).color(rTip * 0.92f, gTip * 0.95f, bTip * 0.92f, 1.0f);
            } else {
                buffer.vertex(matrix, bx - dx, by, bz - dz).color(rBot, gBot, bBot, 1.0f);
                buffer.vertex(matrix, bx + dx, by, bz + dz).color(rBot, gBot, bBot, 1.0f);
                buffer.vertex(matrix, bx + swayX, tipY, bz + swayZ).color(rTip, gTip, bTip, 1.0f);
            }
        }
    }
}
