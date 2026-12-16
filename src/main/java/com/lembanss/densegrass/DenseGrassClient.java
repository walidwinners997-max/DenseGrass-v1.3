package com.lembanss.densegrass;

import com.lembanss.densegrass.config.DenseGrassConfig;
import com.lembanss.densegrass.config.DenseGrassConfig.GrassType;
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
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import org.joml.Matrix4f;

public class DenseGrassClient implements ClientModInitializer {

    private static final int MAX_BLADES = 160000;
    private static final float[] B_X = new float[MAX_BLADES];
    private static final float[] B_Y = new float[MAX_BLADES];
    private static final float[] B_Z = new float[MAX_BLADES];
    private static final float[] B_H = new float[MAX_BLADES];
    private static final float[] B_W = new float[MAX_BLADES];
    private static final float[] B_SIN = new float[MAX_BLADES];
    private static final float[] B_COS = new float[MAX_BLADES];
    private static final float[] B_LEAN = new float[MAX_BLADES];
    private static final float[] B_PHASE = new float[MAX_BLADES];
    private static final float[] B_R0 = new float[MAX_BLADES];
    private static final float[] B_G0 = new float[MAX_BLADES];
    private static final float[] B_B0 = new float[MAX_BLADES];
    private static final float[] B_R1 = new float[MAX_BLADES];
    private static final float[] B_G1 = new float[MAX_BLADES];
    private static final float[] B_B1 = new float[MAX_BLADES];

    private static int bladeCount = 0;
    private static int lastCenterX = Integer.MIN_VALUE;
    private static int lastCenterY = Integer.MIN_VALUE;
    private static int lastCenterZ = Integer.MIN_VALUE;
    private static int rebuildTimer = 0;
    private static long lastConfigHash = 0L;

    private static final int MAX_ENT = 48;
    private static final float[] ENT_X = new float[MAX_ENT];
    private static final float[] ENT_Y = new float[MAX_ENT];
    private static final float[] ENT_Z = new float[MAX_ENT];
    private static final float[] ENT_R = new float[MAX_ENT];
    private static int entCount = 0;

    private static final int MAX_TRAIL = 120;
    private static final float[] TR_X = new float[MAX_TRAIL];
    private static final float[] TR_Y = new float[MAX_TRAIL];
    private static final float[] TR_Z = new float[MAX_TRAIL];
    private static final float[] TR_DX = new float[MAX_TRAIL];
    private static final float[] TR_DZ = new float[MAX_TRAIL];
    private static final long[] TR_TICK = new long[MAX_TRAIL];
    private static int trailIdx = 0;
    private static double prevStepX = 0.0, prevStepZ = 0.0;

    private static final BlockPos.Mutable MUT_POS = new BlockPos.Mutable();

    public static void markDirty() {
        lastCenterX = Integer.MIN_VALUE;
    }

    @Override
    public void onInitializeClient() {
        DenseGrassConfig.load();
        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
        WorldRenderEvents.AFTER_ENTITIES.register(this::onRenderWorld);
    }

    private void onClientTick(MinecraftClient client) {
        if (client.world == null || client.player == null || client.isPaused()) return;
        DenseGrassConfig cfg = DenseGrassConfig.get();
        if (!cfg.enabled) {
            bladeCount = 0;
            return;
        }

        entCount = 0;
        if (cfg.physicsEnabled) {
            addEntityCollider(client.player, 0.52f);
            recordStepTrail(client.world, client.player);

            Box scan = client.player.getBoundingBox().expand(22.0, 5.0, 22.0);
            for (Entity e : client.world.getOtherEntities(client.player, scan)) {
                if (e instanceof LivingEntity le && le.isAlive() && entCount != MAX_ENT) {
                    float rad = MathHelper.clamp(le.getWidth() * 0.75f + 0.18f, 0.40f, 1.25f);
                    addEntityCollider(le, rad);
                }
            }
        }

        int px = MathHelper.floor(client.player.getX());
        int py = MathHelper.floor(client.player.getY());
        int pz = MathHelper.floor(client.player.getZ());
        long cfgHash = hashConfig(cfg);

        if (rebuildTimer > 0) rebuildTimer--;
        boolean moved = Math.abs(px - lastCenterX) >= 4 || Math.abs(py - lastCenterY) >= 3 || Math.abs(pz - lastCenterZ) >= 4;

        if (cfgHash != lastConfigHash || (rebuildTimer == 0 && moved)) {
            buildGrassField(client.world, px, py, pz, cfg);
            lastCenterX = px;
            lastCenterY = py;
            lastCenterZ = pz;
            lastConfigHash = cfgHash;
            rebuildTimer = 10;
        }
    }

    private void addEntityCollider(LivingEntity entity, float radius) {
        ENT_X[entCount] = (float) entity.getX();
        ENT_Y[entCount] = (float) entity.getY();
        ENT_Z[entCount] = (float) entity.getZ();
        ENT_R[entCount] = radius;
        entCount++;
    }

    private void recordStepTrail(World world, LivingEntity player) {
        double x = player.getX();
        double z = player.getZ();
        double dSq = (x - prevStepX) * (x - prevStepX) + (z - prevStepZ) * (z - prevStepZ);
        if (0.06 > dSq) return;

        double len = Math.sqrt(dSq);
        TR_X[trailIdx] = (float) x;
        TR_Y[trailIdx] = (float) player.getY();
        TR_Z[trailIdx] = (float) z;
        TR_DX[trailIdx] = (float) ((x - prevStepX) / len);
        TR_DZ[trailIdx] = (float) ((z - prevStepZ) / len);
        TR_TICK[trailIdx] = world.getTime();
        trailIdx = (trailIdx + 1) % MAX_TRAIL;
        prevStepX = x;
        prevStepZ = z;
    }

    private void buildGrassField(World world, int cx, int cy, int cz, DenseGrassConfig cfg) {
        bladeCount = 0;
        int radius = MathHelper.clamp(cfg.viewRadiusBlocks, 16, 128);
        int radSq = radius * radius;
        int targetPerBlock = MathHelper.clamp(cfg.strandsPerBlock, 1, 240);
        boolean isWild = cfg.grassType == GrassType.WILD_MEADOW;
        boolean isBand = cfg.grassType == GrassType.BANDED_RIBBON;

        for (int ox = -radius; ox <= radius; ox++) {
            for (int oz = -radius; oz <= radius; oz++) {
                int distSq = ox * ox + oz * oz;
                if (distSq > radSq) continue;

                int bx = cx + ox;
                int bz = cz + oz;
                int by = findGrassTop(world, bx, cy, bz);
                if (by == Integer.MIN_VALUE) continue;

                if (cfg.meadowSparsity > 0.005f) {
                    float patch = hashFloat(bx >> 2, 17, bz >> 2);
                    if (cfg.meadowSparsity > patch) continue;
                }

                int count = targetPerBlock;
                if (distSq > 1600) count = Math.max(4, targetPerBlock / 4);
                else if (distSq > 576) count = Math.max(8, targetPerBlock / 2);

                int grid = Math.max(1, MathHelper.ceil(MathHelper.sqrt(count)));
                float cell = 1.0f / grid;
                long blockHash = hashBlock(bx, by, bz);

                int placed = 0;
                for (int gx = 0; gx != grid && placed != count; gx++) {
                    for (int gz = 0; gz != grid && placed != count; gz++) {
                        if (bladeCount == MAX_BLADES) return;
                        long s = mix(blockHash, (gx * 37L + gz) * 2654435761L);

                        float jx = (gx + 0.12f + nextFloat(s, 1) * 0.76f) * cell;
                        float jz = (gz + 0.12f + nextFloat(s, 2) * 0.76f) * cell;
                        float ang = nextFloat(s, 3) * 6.283185f;

                        float baseH = 0.42f + nextFloat(s, 4) * 0.34f;
                        if (cfg.heightVariance > 1.01f && 0.15f > nextFloat(s, 5)) {
                            float boost = 1.0f + nextFloat(s, 6) * (cfg.heightVariance - 1.0f) * 0.22f;
                            baseH *= Math.min(boost, 8.5f);
                        }
                        if (isWild) baseH *= (1.15f + nextFloat(s, 7) * 0.35f);

                        float baseW = isBand ? 0.044f : (isWild ? 0.028f : 0.024f);
                        float lean = isWild ? (0.18f + nextFloat(s, 8) * 0.28f) : (0.07f + nextFloat(s, 8) * 0.14f);

                        int idx = bladeCount++;
                        B_X[idx] = bx + jx;
                        B_Y[idx] = by + 1.0f;
                        B_Z[idx] = bz + jz;
                        B_H[idx] = baseH * cfg.strandHeight;
                        B_W[idx] = baseW * cfg.strandWidth;
                        B_SIN[idx] = MathHelper.sin(ang);
                        B_COS[idx] = MathHelper.cos(ang);
                        B_LEAN[idx] = lean;
                        B_PHASE[idx] = nextFloat(s, 9) * 6.283185f;
                        computeColors(world, bx, by + 1, bz, idx, nextFloat(s, 10), cfg);
                        placed++;
                    }
                }
            }
        }
    }

    private int findGrassTop(World world, int bx, int cy, int bz) {
        for (int dy = 7; dy >= -9; dy--) {
            int y = cy + dy;
            MUT_POS.set(bx, y, bz);
            BlockState ground = world.getBlockState(MUT_POS);
            if (!ground.isOf(Blocks.GRASS_BLOCK) && !ground.isOf(Blocks.MOSS_BLOCK)) continue;

            MUT_POS.set(bx, y + 1, bz);
            BlockState above = world.getBlockState(MUT_POS);
            if (above.isAir() || above.isOf(Blocks.SHORT_GRASS) || above.isOf(Blocks.TALL_GRASS)
                    || above.isOf(Blocks.FERN) || above.isOf(Blocks.LARGE_FERN)) {
                return y;
            }
        }
        return Integer.MIN_VALUE;
    }

    private void computeColors(World world, int bx, int by, int bz, int idx, float hueVar, DenseGrassConfig cfg) {
        MUT_POS.set(bx, by, bz);
        int grassCol = BiomeColors.getGrassColor(world, MUT_POS);

        float r = ((grassCol >> 16) & 0xFF) / 255.0f;
        float g = ((grassCol >> 8) & 0xFF) / 255.0f;
        float b = (grassCol & 0xFF) / 255.0f;

        float shade = 1.0f;
        if (cfg.shaderShadowSync) {
            int sky = world.getLightLevel(LightType.SKY, MUT_POS);
            shade = 0.45f + (sky / 15.0f) * 0.55f;
        }

        float shift = (hueVar - 0.5f) * (cfg.leafHueShiftDeg / 90.0f);
        float bright = cfg.fieldBrightness * shade;
        r = MathHelper.clamp((r + shift * 0.35f) * bright, 0.0f, 1.0f);
        g = MathHelper.clamp((g + Math.abs(shift) * 0.14f) * bright, 0.0f, 1.0f);
        b = MathHelper.clamp((b - shift * 0.25f) * bright, 0.0f, 1.0f);

        B_R0[idx] = MathHelper.clamp(r * cfg.rootTintMult * 0.76f, 0.0f, 1.0f);
        B_G0[idx] = MathHelper.clamp(g * cfg.rootTintMult * 0.84f, 0.0f, 1.0f);
        B_B0[idx] = MathHelper.clamp(b * cfg.rootTintMult * 0.68f, 0.0f, 1.0f);

        B_R1[idx] = MathHelper.clamp(r * cfg.tipGlowMult * 1.12f, 0.0f, 1.0f);
        B_G1[idx] = MathHelper.clamp(g * cfg.tipGlowMult * 1.16f, 0.0f, 1.0f);
        B_B1[idx] = MathHelper.clamp(b * cfg.tipGlowMult * 0.94f, 0.0f, 1.0f);
    }

    private void onRenderWorld(WorldRenderContext context) {
        DenseGrassConfig cfg = DenseGrassConfig.get();
        if (!cfg.enabled || bladeCount == 0 || context.world() == null || context.camera() == null) return;

        Vec3d cam = context.camera().getPos();
        float camX = (float) cam.x;
        float camY = (float) cam.y;
        float camZ = (float) cam.z;
        float maxR = MathHelper.clamp(cfg.viewRadiusBlocks, 16, 128);
        float maxRSq = maxR * maxR;
        float fadeStartSq = (maxR * 0.82f) * (maxR * 0.82f);

        long nowTick = context.world().getTime();
        float tSec = (nowTick + context.tickCounter().getTickDelta(false)) * 0.05f;
        float speed = cfg.breezeSpeedCap * 3.1f;
        float force = (cfg.breezeForce / 1000.0f) * 0.62f;
        float waveFreq = 0.22f + (1.0f - MathHelper.clamp(cfg.waveLength / 1000.0f, 0.0f, 1.0f)) * 0.95f;
        float flutter = (cfg.tipFlutter / 1000.0f) * 0.14f;
        float recTicks = Math.max(10.0f, cfg.recoveryTimeSec * 20.0f);
        float trampleStr = (cfg.trampleForce / 1000.0f) * 1.65f;
        float curvePow = MathHelper.clamp(cfg.gradientCurve, 0.20f, 3.50f);
        boolean isBand = cfg.grassType == GrassType.BANDED_RIBBON;

        MatrixStack matrices = context.matrixStack();
        matrices.push();
        matrices.translate(-camX, -camY, -camZ);
        Matrix4f mat = matrices.peek().getPositionMatrix();

        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);

        BufferBuilder buf = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        int drawn = 0;

        for (int i = 0; i != bladeCount; i++) {
            float bx = B_X[i];
            float bz = B_Z[i];
            float dx = bx - camX;
            float dz = bz - camZ;
            float distSq = dx * dx + dz * dz;
            if (distSq > maxRSq) continue;

            float h = B_H[i];
            if (distSq > fadeStartSq) {
                float melt = 1.0f - (distSq - fadeStartSq) / (maxRSq - fadeStartSq);
                h *= Math.max(0.05f, melt);
            }

            float by = B_Y[i];
            float w = B_W[i];
            float sinA = B_SIN[i];
            float cosA = B_COS[i];

            float w1 = MathHelper.sin((bx * 0.90f + bz * 0.45f) * waveFreq - tSec * speed);
            float w2 = MathHelper.sin((bx * 0.40f - bz * 0.85f) * (waveFreq * 1.65f) - tSec * speed * 1.35f + B_PHASE[i] * 0.3f);
            float gust = w1 * 0.62f + w2 * 0.38f;
            float flut = MathHelper.sin(tSec * speed * 2.8f + B_PHASE[i]) * flutter;

            float bendX = cosA * B_LEAN[i] * h + (gust * force + flut) * h;
            float bendZ = sinA * B_LEAN[i] * h + (gust * force * 0.72f - flut) * h;
            float squash = 0.0f;

            if (cfg.physicsEnabled && 625.0f > distSq) {
                for (int e = 0; e != entCount; e++) {
                    float ex = bx - ENT_X[e];
                    float ez = bz - ENT_Z[e];
                    float eDistSq = ex * ex + ez * ez;
                    float er = ENT_R[e];
                    if (er * er > eDistSq && 1.4f > Math.abs(by - ENT_Y[e])) {
                        float dist = Math.max(0.04f, MathHelper.sqrt(eDistSq));
                        float push = (1.0f - dist / er) * trampleStr;
                        bendX += (ex / dist) * push * h * 0.85f;
                        bendZ += (ez / dist) * push * h * 0.85f;
                        squash = Math.max(squash, Math.min(0.82f, push * 0.68f));
                    }
                }
                for (int t = 0; t != MAX_TRAIL; t++) {
                    long age = nowTick - TR_TICK[t];
                    if (0 > age || age > recTicks) continue;
                    float tx = bx - TR_X[t];
                    float tz = bz - TR_Z[t];
                    float tDistSq = tx * tx + tz * tz;
                    if (0.58f > tDistSq && 1.3f > Math.abs(by - TR_Y[t])) {
                        float f = (1.0f - MathHelper.sqrt(tDistSq) / 0.761f) * (1.0f - age / recTicks) * trampleStr;
                        float side = (tx * TR_DZ[t] - tz * TR_DX[t]) >= 0.0f ? 1.0f : -1.0f;
                        bendX += (-TR_DZ[t] * side + tx * 0.35f) * f * h * 0.85f;
                        bendZ += (TR_DX[t] * side + tz * 0.35f) * f * h * 0.85f;
                        squash = Math.max(squash, Math.min(0.84f, f * 0.72f));
                    }
                }
            }

            drawBlade(buf, mat, bx, by, bz, h * (1.0f - squash), w, sinA, cosA, bendX, bendZ,
                    B_R0[i], B_G0[i], B_B0[i], B_R1[i], B_G1[i], B_B1[i], curvePow, isBand, distSq > 256.0f);
            drawn++;
        }

        if (drawn > 0) BufferRenderer.drawWithGlobalProgram(buf.end());
        RenderSystem.enableCull();
        matrices.pop();
    }

    private static void drawBlade(BufferBuilder buf, Matrix4f mat, float bx, float by, float bz,
                                  float h, float w, float sinA, float cosA, float bendX, float bendZ,
                                  float r0, float g0, float b0, float r1, float g1, float b1,
                                  float curvePow, boolean isBand, boolean farLod) {
        float px = -sinA * w;
        float pz = cosA * w;

        if (farLod) {
            float tw = isBand ? 0.85f : 0.25f;
            buf.vertex(mat, bx - px, by, bz - pz).color(r0, g0, b0, 1.0f);
            buf.vertex(mat, bx + px, by, bz + pz).color(r0, g0, b0, 1.0f);
            buf.vertex(mat, bx + bendX + px * tw, by + h, bz + bendZ + pz * tw).color(r1, g1, b1, 1.0f);
            buf.vertex(mat, bx + bendX - px * tw, by + h, bz + bendZ - pz * tw).color(r1, g1, b1, 1.0f);
            return;
        }

        float t1 = (float) Math.pow(0.36f, curvePow);
        float t2 = (float) Math.pow(0.72f, curvePow);

        float rA = r0 + (r1 - r0) * t1, gA = g0 + (g1 - g0) * t1, bA = b0 + (b1 - b0) * t1;
        float rB = r0 + (r1 - r0) * t2, gB = g0 + (g1 - g0) * t2, bB = b0 + (b1 - b0) * t2;

        float x1 = bx + bendX * 0.16f, y1 = by + h * 0.36f, z1 = bz + bendZ * 0.16f;
        float x2 = bx + bendX * 0.52f, y2 = by + h * 0.72f, z2 = bz + bendZ * 0.52f;
        float x3 = bx + bendX,         y3 = by + h,         z3 = bz + bendZ;

        float w1 = isBand ? 1.00f : 0.76f;
        float w2 = isBand ? 0.95f : 0.44f;
        float w3 = isBand ? 0.85f : 0.12f;

        buf.vertex(mat, bx - px, by, bz - pz).color(r0, g0, b0, 1.0f);
        buf.vertex(mat, bx + px, by, bz + pz).color(r0, g0, b0, 1.0f);
        buf.vertex(mat, x1 + px * w1, y1, z1 + pz * w1).color(rA, gA, bA, 1.0f);
        buf.vertex(mat, x1 - px * w1, y1, z1 - pz * w1).color(rA, gA, bA, 1.0f);

        buf.vertex(mat, x1 - px * w1, y1, z1 - pz * w1).color(isBand ? r0 : rA, isBand ? g0 : gA, isBand ? b0 : bA, 1.0f);
        buf.vertex(mat, x1 + px * w1, y1, z1 + pz * w1).color(isBand ? r0 : rA, isBand ? g0 : gA, isBand ? b0 : bA, 1.0f);
        buf.vertex(mat, x2 + px * w2, y2, z2 + pz * w2).color(rB, gB, bB, 1.0f);
        buf.vertex(mat, x2 - px * w2, y2, z2 - pz * w2).color(rB, gB, bB, 1.0f);

        buf.vertex(mat, x2 - px * w2, y2, z2 - pz * w2).color(isBand ? rA : rB, isBand ? gA : gB, isBand ? bA : bB, 1.0f);
        buf.vertex(mat, x2 + px * w2, y2, z2 + pz * w2).color(isBand ? rA : rB, isBand ? gA : gB, isBand ? bA : bB, 1.0f);
        buf.vertex(mat, x3 + px * w3, y3, z3 + pz * w3).color(r1, g1, b1, 1.0f);
        buf.vertex(mat, x3 - px * w3, y3, z3 - pz * w3).color(r1, g1, b1, 1.0f);
    }

    private static long hashConfig(DenseGrassConfig cfg) {
        long h = 1469598103934665603L;
        h = (h ^ (cfg.enabled ? 1 : 0)) * 1099511628211L;
        h = (h ^ cfg.grassType.ordinal()) * 1099511628211L;
        h = (h ^ cfg.strandsPerBlock) * 1099511628211L;
        h = (h ^ cfg.viewRadiusBlocks) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.meadowSparsity)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.strandHeight)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.heightVariance)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.strandWidth)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.fieldBrightness)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.rootTintMult)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.tipGlowMult)) * 1099511628211L;
        h = (h ^ cfg.leafHueShiftDeg) * 1099511628211L;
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

