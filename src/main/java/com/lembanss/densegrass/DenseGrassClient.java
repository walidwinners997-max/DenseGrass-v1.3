package com.lembanss.densegrass;

import com.lembanss.densegrass.config.DenseGrassConfig;
import com.lembanss.densegrass.config.DenseGrassConfig.GrassStyle;
import com.lembanss.densegrass.config.DenseGrassConfig.MovementStyle;
import com.lembanss.densegrass.render.BladeTextureGenerator;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.VertexBuffer;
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
    private static final Map<Long, VertexBuffer> CHUNK_VBOS = new HashMap<>(128);
    private static final List<BlockPos> NEAR_SURFACE = new ArrayList<>(1024);
    private static long lastCacheClearTick = 0;
    private static long lastNearScanTick = -100;
    private static BlockPos lastNearPos = BlockPos.ORIGIN;
    private static int lastConfigHash = 0;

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

            int cfgHash = Objects.hash(cfg.grassStyle, cfg.grassDensity, cfg.grassHeightPct, cfg.heightVariationPct,
                    cfg.grassThicknessPct, cfg.spreadAnglePct, cfg.grassBrightnessPct, cfg.rootShadowPct,
                    cfg.gradientTipPct, cfg.colorVariationPct, cfg.customTipColorEnabled, cfg.customTipColor,
                    cfg.tipColorBlendPct, cfg.growOnDirt, cfg.distantFadePct);
            if (cfgHash != lastConfigHash) {
                clearAllVbos();
                lastConfigHash = cfgHash;
                lastNearScanTick = -100;
            }

            long worldTime = world.getTime();
            long nowMs = System.currentTimeMillis();
            if (worldTime - lastCacheClearTick > 400) {
                BIOME_COLOR_CACHE.clear(); SNOW_BIOME_CACHE.clear(); lastCacheClearTick = worldTime;
            }

            long recoveryMs = Math.max(500L, cfg.trailRecoverySec * 1000L);
            if (!TRAILS.isEmpty() && (worldTime & 7) == 0) {
                TRAILS.entrySet().removeIf(e -> nowMs - e.getValue()[0] > recoveryMs);
            }

            BlockPos center = camEntity.getBlockPos();
            int renderChunks = MathHelper.clamp(cfg.renderChunks, 1, 16);
            int renderRadius = renderChunks * 16;
            int renderRadiusSq = renderRadius * renderRadius;
            int nearRadius = Math.min(renderRadius, 14);
            int nearRadiusSq = nearRadius * nearRadius;
            if (worldTime - lastNearScanTick >= 10 || center.getSquaredDistance(lastNearPos) > 4.0) {
                lastNearScanTick = worldTime;
                lastNearPos = center;
                NEAR_SURFACE.clear();
                BlockPos.Mutable sp = new BlockPos.Mutable();
                for (int x = -nearRadius; x <= nearRadius; x++) {
                    for (int z = -nearRadius; z <= nearRadius; z++) {
                        if (x * x + z * z > nearRadiusSq) continue;
                        int wx = center.getX() + x, wz = center.getZ() + z;
                                                                int y = -16;
                        while (y != 17) {
                            int wy = center.getY() + y;
                            sp.set(wx, wy, wz);
                            if (isGrassyGround(world.getBlockState(sp))) {
                                sp.setY(wy + 1);
                                BlockState above = world.getBlockState(sp);
                                if (above.isAir() || isVanillaGrassPlant(above)) {
                                    NEAR_SURFACE.add(new BlockPos(wx, wy, wz));
                                }
                            }
                            y++;
                        }
                    }
                }
            }

            float tickDelta = context.tickCounter().getTickDelta(true);
            if (cfg.entityPhysics) {
                List<Entity> entities = world.getOtherEntities(null, camEntity.getBoundingBox().expand(nearRadius));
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
                            if (dSq < pushRadSq && dSq > 0.0001) {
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

            Vec3d camPos = context.camera().getPos();
            float yawRad = context.camera().getYaw() * 0.017453292F;
            double lookX = -MathHelper.sin(yawRad), lookZ = MathHelper.cos(yawRad);

            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.setShaderTexture(0, BladeTextureGenerator.getTexture());
            RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);

            // 1. رسم مقاطع الـ VBO البعيدة مباشرة من ذاكرة كرت الشاشة (GPU) بأقصى سرعة (100+ FPS)
            int camChunkX = center.getX() >> 4, camChunkZ = center.getZ() >> 4;
            int builtThisFrame = 0;
            for (int cx = camChunkX - renderChunks; cx <= camChunkX + renderChunks; cx++) {
                for (int cz = camChunkZ - renderChunks; cz <= camChunkZ + renderChunks; cz++) {
                    int cDistSq = ((cx << 4) + 8 - center.getX()) * ((cx << 4) + 8 - center.getX()) + ((cz << 4) + 8 - center.getZ()) * ((cz << 4) + 8 - center.getZ());
                    if (cDistSq > renderRadiusSq + 256) continue;
                    long cKey = (((long) cx) << 32) ^ (cz & 0xFFFFFFFFL);
                    VertexBuffer vbo = CHUNK_VBOS.get(cKey);
                    if (vbo == null && builtThisFrame < 2) {
                        vbo = buildChunkVbo(world, cx, cz, center.getY(), renderRadiusSq);
                        CHUNK_VBOS.put(cKey, vbo);
                        builtThisFrame++;
                    }
                    if (vbo != null && !vbo.isClosed()) {
                        MatrixStack vboMat = new MatrixStack();
                        vboMat.multiplyPositionMatrix(context.positionMatrix());
                        vboMat.translate((cx << 4) - camPos.x, -camPos.y, (cz << 4) - camPos.z);
                        vbo.bind();
                        vbo.draw(vboMat.peek().getPositionMatrix(), RenderSystem.getProjectionMatrix(), GameRenderer.getPositionTexColorProgram());
                        VertexBuffer.unbind();
                    }
                }
            }
            // 2. رسم المنطقة القريبة الديناميكية بالتفاعل الفوري مع الرياح وآثار المشي
            MatrixStack matrices = context.matrixStack();
            if (matrices != null) {
                matrices.push();
                matrices.translate(-camPos.x, -camPos.y, -camPos.z);
                BufferBuilder buffer = Tessellator.getInstance().begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_TEXTURE_COLOR);
                Matrix4f matrix = matrices.peek().getPositionMatrix();

                float weatherMult = world.isThundering() ? 2.15f : (world.isRaining() ? 1.60f : 1.0f);
                float windSpeed = cfg.windSpeedPct * 0.01f;
                float wStrength = (cfg.windStrengthPct * 0.01f) * weatherMult;
                float time = (worldTime + tickDelta) * 0.065f * windSpeed * (weatherMult > 1.0f ? 1.25f : 1.0f);
                float windRad = cfg.windDirection * 0.017453292F;
                float windDirX = MathHelper.cos(windRad), windDirZ = MathHelper.sin(windRad);

                for (int i = 0, sz = NEAR_SURFACE.size(); i < sz; i++) {
                    BlockPos pos = NEAR_SURFACE.get(i);
                    double dx = pos.getX() + 0.5 - camPos.x, dy = pos.getY() + 1.0 - camPos.y, dz = pos.getZ() + 0.5 - camPos.z;
                    double cDist = dx * dx + dy * dy + dz * dz;
                    if (cDist > nearRadiusSq) continue;
                    if (cDist > 25.0 && (dx * lookX + dz * lookZ) < -Math.sqrt(dx * dx + dz * dz) * 0.25) continue;
                    emitBlades(matrix, buffer, world, pos, 0, 0, true, nowMs, recoveryMs, time, wStrength, windDirX, windDirZ, (int) cDist, renderRadiusSq);
                }

                BuiltBuffer built = buffer.endNullable();
                if (built != null) BufferRenderer.drawWithGlobalProgram(built);
                matrices.pop();
            }

            RenderSystem.enableCull();
            RenderSystem.disableBlend();
        });
    }

    private static void clearAllVbos() {
        for (VertexBuffer vbo : CHUNK_VBOS.values()) {
            if (vbo != null && !vbo.isClosed()) vbo.close();
        }
        CHUNK_VBOS.clear();
    }

    private static VertexBuffer buildChunkVbo(World world, int cx, int cz, int playerY, int maxDistSq) {
        BufferBuilder buf = Tessellator.getInstance().begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_TEXTURE_COLOR);
        Matrix4f identity = new Matrix4f();
        BlockPos.Mutable pos = new BlockPos.Mutable();
        int startX = cx << 4, startZ = cz << 4;
        boolean hasVerts = false;

        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int wx = startX + lx, wz = startZ + lz;
                for (int y = -22; y <= 22; y++) {
                    int wy = playerY + y;
                    pos.set(wx, wy, wz);
                    if (isGrassyGround(world.getBlockState(pos))) {
                        pos.setY(wy + 1);
                        BlockState above = world.getBlockState(pos);
                        if (above.isAir() || isVanillaGrassPlant(above)) {
                            pos.setY(wy);
                            emitBlades(identity, buf, world, pos, startX, startZ, false, 0, 1, 0, 0, 1, 0, 500, maxDistSq);
                            hasVerts = true;
                        }
                    }
                }
            }
        }
        if (!hasVerts) return null;
        BuiltBuffer built = buf.endNullable();
        if (built == null) return null;
        VertexBuffer vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
        vbo.bind();
        vbo.upload(built);
        VertexBuffer.unbind();
        return vbo;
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

    private static void emitBlades(Matrix4f matrix, BufferBuilder buffer, World world, BlockPos pos, int originX, int originZ, boolean isNear, long nowMs, long recoveryMs, float time, float wStrength, float windDirX, float windDirZ, int distSq, int maxDistSq) {
        DenseGrassConfig cfg = DenseGrassConfig.INSTANCE;
        int bxInt = pos.getX(), byInt = pos.getY(), bzInt = pos.getZ();
        int baseSeed = (bxInt * 73856093) ^ (byInt * 19349663) ^ (bzInt * 83492791);

        int blades = Math.max(1, cfg.grassDensity);
        if (!isNear) {
            float fadeFactor = 1.0f - (cfg.distantFadePct * 0.0055f);
            blades = Math.max(4, (int) (blades * fadeFactor * 0.55f));
        }

        GrassStyle style = cfg.grassStyle;
        MovementStyle moveStyle = cfg.movementStyle;
        int baseColor = getCachedGrassColor(world, pos);
        float shade = cfg.grassBrightnessPct * 0.01f;
        float rBase = MathHelper.clamp((((baseColor >> 16) & 0xFF) * 0.003921569f) * shade, 0.05f, 0.92f);
        float gBase = MathHelper.clamp((((baseColor >> 8) & 0xFF) * 0.003921569f) * shade, 0.10f, 0.98f);
        float bBase = MathHelper.clamp(((baseColor & 0xFF) * 0.003921569f) * shade, 0.03f, 0.78f);

        float rootBlend = MathHelper.clamp(cfg.rootShadowPct * 0.01f, 0.40f, 1.0f);
        float rBot = rBase * (0.85f * rootBlend), gBot = gBase * (0.88f * rootBlend), bBot = bBase * (0.82f * rootBlend);
        float by = byInt + 1.0f;

        float styleWidthMult = (style == GrassStyle.RIBBON_FUR) ? 1.55f : ((style == GrassStyle.CLASSIC_BLADES) ? 0.85f : 1.25f);
        float baseWidth = 0.068f * styleWidthMult * (cfg.grassThicknessPct * 0.01f) * (isNear ? 1.0f : 1.35f);
        float heightScale = cfg.grassHeightPct * 0.01f;
        float spread = cfg.spreadAnglePct * 0.01f;
        if (style == GrassStyle.WILD_MEADOW) spread *= 1.40f;
        if (style == GrassStyle.CLASSIC_BLADES) spread *= 0.45f;
        int activeVarPct = cfg.heightVariationPct;
        if (style == GrassStyle.SILK_LAWN) { heightScale *= 0.55f; activeVarPct = 18; }

        float gradBoost = 1.0f + (cfg.gradientTipPct * 0.0055f);
        float rTopBase = Math.min(1f, rBase * gradBoost + (cfg.gradientTipPct * 0.0008f));
        float gTopBase = Math.min(1f, gBase * (gradBoost + 0.03f) + (cfg.gradientTipPct * 0.0009f));
        float bTopBase = Math.min(1f, bBase * (gradBoost - 0.05f));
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

        float flattenMult = cfg.flattenDepthPct * 0.01f;
        float freqScale = 1.0f / Math.max(0.15f, cfg.waveScalePct * 0.01f);
        float colorVar = MathHelper.clamp(cfg.colorVariationPct * 0.01f, 0.0f, 1.0f);
        float sheenPower = cfg.sheenIntensityPct * 0.01f;
        float clumpSwayX = 0f, clumpSwayZ = 0f, clumpDrop = 0f;
        float rTip = rTopBase, gTip = gTopBase, bTip = bTopBase;

        for (int i = 0; i < blades; i++) {
            int s = baseSeed + i * 1664525;
            float bx = (bxInt - originX) - 0.30f + fastHashFloat(s) * 1.60f;
            float bz = (bzInt - originZ) - 0.30f + fastHashFloat(s + 1013904223) * 1.60f;
            float worldX = bx + originX, worldZ = bz + originZ;

            if ((i & 7) == 0) {
                float waveCrest = 0f, lean = 0f;
                if (isNear) {
                    float curve = MathHelper.sin(worldZ * 0.25f * freqScale + time * 0.65f) * 2.5f + MathHelper.cos(worldX * 0.20f * freqScale - time * 0.50f) * 2.0f;
                    float waveFront = 0.5f + 0.5f * MathHelper.sin(time * 1.25f - ((worldX * 0.22f + worldZ * 0.16f) * freqScale + curve * 0.30f));
                    waveCrest = waveFront * waveFront;
                    lean = (moveStyle == MovementStyle.GENTLE_BREEZE) ? (0.10f + waveCrest * 0.28f) * wStrength
                            : ((moveStyle == MovementStyle.STORMY_GUSTS) ? (0.32f + waveCrest * 0.95f) * wStrength
                            : ((moveStyle == MovementStyle.SOFT_CARPET) ? (0.22f + waveCrest * 0.52f) * wStrength
                            : (0.20f + waveCrest * 0.68f) * wStrength));
                }
                clumpSwayX = windDirX * lean;
                clumpSwayZ = windDirZ * lean;
                clumpDrop = lean * 0.30f;

                float macroPatch = MathHelper.sin(worldX * 0.18f) * MathHelper.cos(worldZ * 0.18f);
                float tintShift = 1.0f + macroPatch * colorVar * 0.65f;
                float sheenBoost = MathHelper.clamp(waveCrest * wStrength * sheenPower * 0.45f, 0.0f, 0.50f);
                rTip = MathHelper.clamp(rTopBase * tintShift + sheenBoost * 0.95f, 0.0f, 1.0f);
                gTip = MathHelper.clamp(gTopBase * tintShift + sheenBoost * 1.00f, 0.0f, 1.0f);
                bTip = MathHelper.clamp(bTopBase * tintShift + sheenBoost * 0.60f, 0.0f, 1.0f);
            }

            float trailX = 0f, trailZ = 0f, trailDrop = 0f;
            if (isNear && !TRAILS.isEmpty()) {
                long tKey = (((long) MathHelper.floor(worldX * 4.0f)) << 32) ^ (MathHelper.floor(worldZ * 4.0f) & 0xFFFFFFFFL);
                long[] tr = TRAILS.get(tKey);
                if (tr != null && (nowMs - tr[0]) < recoveryMs) {
                    float p = (float) (nowMs - tr[0]) / (float) recoveryMs;
                    float stayBent = (p < 0.5f) ? 1.0f : (1.0f - MathHelper.square((p - 0.5f) * 2.0f));
                    trailX = Float.intBitsToFloat((int) tr[1]) * stayBent;
                    trailZ = Float.intBitsToFloat((int) tr[2]) * stayBent;
                    trailDrop = (Math.abs(trailX) + Math.abs(trailZ)) * flattenMult * 0.92f;
                }
            }

            float clumpNoise = 0.5f + 0.25f * MathHelper.sin(worldX * 0.65f + worldZ * 0.35f) + 0.25f * MathHelper.cos(worldZ * 0.65f - worldX * 0.35f);
            float hRand = fastHashFloat(s + 374761393);
            float varPower = 1.0f + (activeVarPct * 0.07f);
            float macroScale = (activeVarPct <= 0) ? 1.0f : MathHelper.lerp(MathHelper.clamp(activeVarPct * 0.01f, 0f, 1f), 1.0f, 0.15f + clumpNoise * 0.85f);
            float microScale = (activeVarPct <= 0) ? 1.0f : (0.04f + (float) Math.pow(hRand, varPower) * 0.96f);
            float rawHeight = macroScale * microScale * heightScale;

            float angle = fastHashFloat(s + 668265263) * 6.2831855f;
            float dirX = MathHelper.cos(angle), dirZ = MathHelper.sin(angle);
            float naturalArch = (0.14f + spread * 0.32f + fastHashFloat(s + 91234567) * 0.14f) * rawHeight;
            float indSwayX = 0f, indSwayZ = 0f;
            if (isNear) {
                float bladeWave = MathHelper.sin(time * 2.4f - (worldX * windDirX + worldZ * windDirZ) * 1.5f + fastHashFloat(s + 445566) * 1.8f);
                float bladeFlutter = (0.08f + fastHashFloat(s + 889900) * 0.08f) * wStrength;
                indSwayX = windDirX * (bladeWave * bladeFlutter) - windDirZ * (bladeWave * bladeFlutter * 0.25f);
                indSwayZ = windDirZ * (bladeWave * bladeFlutter) + windDirX * (bladeWave * bladeFlutter * 0.25f);
            }

            float motionScale = Math.max(0.20f, rawHeight);
            float swayX = dirX * naturalArch + (clumpSwayX + indSwayX + trailX) * motionScale;
            float swayZ = dirZ * naturalArch + (clumpSwayZ + indSwayZ + trailZ) * motionScale;
            float totalBend = MathHelper.sqrt(swayX * swayX + swayZ * swayZ);
            float tipY = by + Math.max(0.035f, rawHeight - (totalBend * 0.26f + (clumpDrop + trailDrop) * motionScale));
            float dx = dirX * baseWidth, dz = dirZ * baseWidth;

            float leafShade = 0.88f + fastHashFloat(s + 12345) * 0.24f;
            float rT = Math.min(1f, rTip * leafShade), gT = Math.min(1f, gTip * leafShade), bT = Math.min(1f, bTip * leafShade);

            buffer.vertex(matrix, bx - dx, by, bz - dz).texture(0.0f, 1.0f).color(rBot, gBot, bBot, 1.0f);
            buffer.vertex(matrix, bx + dx, by, bz + dz).texture(1.0f, 1.0f).color(rBot, gBot, bBot, 1.0f);
            buffer.vertex(matrix, bx + dx + swayX, tipY, bz + dz + swayZ).texture(1.0f, 0.0f).color(rT, gT, bT, 1.0f);

            buffer.vertex(matrix, bx - dx, by, bz - dz).texture(0.0f, 1.0f).color(rBot, gBot, bBot, 1.0f);
            buffer.vertex(matrix, bx + dx + swayX, tipY, bz + dz + swayZ).texture(1.0f, 0.0f).color(rT, gT, bT, 1.0f);
            buffer.vertex(matrix, bx - dx + swayX, tipY, bz - dz + swayZ).texture(0.0f, 0.0f).color(rT, gT, bT, 1.0f);
        }
    }
}
