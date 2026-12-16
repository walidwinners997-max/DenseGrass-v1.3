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
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.joml.Matrix4f;

public class DenseGrassClient implements ClientModInitializer {

    private static final int MAX_BLADES = 150000;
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

    private static final int MAX_TRAIL = 80;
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

        entCount = 0;
        if (cfg.physicsEnabled) {
            addEntityCollider(client.player, 0.68f);
            recordStepTrail(client.world, client.player);

            Box scan = client.player.getBoundingBox().expand(22.0, 5.0, 22.0);
            for (Entity e : client.world.getOtherEntities(client.player, scan)) {
                if (e instanceof LivingEntity le && le.isAlive() && entCount < MAX_ENT) {
                    float rad = MathHelper.clamp(le.getWidth() * 0.85f + 0.25f, 0.45f, 1.35f);
                    addEntityCollider(le, rad);
                }
            }
        }

        int px = MathHelper.floor(client.player.getX());
        int py = MathHelper.floor(client.player.getY());
        int pz = MathHelper.floor(client.player.getZ());
        long cfgHash = hashConfig(cfg);

        if (rebuildTimer > 0) rebuildTimer--;
        boolean moved = Math.abs(px - lastCenterX) >= 3 || Math.abs(py - lastCenterY) >= 2 || Math.abs(pz - lastCenterZ) >= 3;

        if (cfgHash != lastConfigHash || (rebuildTimer == 0 && moved)) {
            buildGrassField(client.world, px, py, pz, cfg);
            lastCenterX = px;
            lastCenterY = py;
            lastCenterZ = pz;
            lastConfigHash = cfgHash;
            rebuildTimer = 8;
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
        if (dSq < 0.09) return;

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
        int radius = MathHelper.clamp(cfg.viewRadiusBlocks, 16, 96);
        int radSq = radius * radius;
        int targetPerBlock = MathHelper.clamp(cfg.strandsPerBlock, 8, 96);
        float hMult = MathHelper.clamp(cfg.strandHeight, 0.30f, 1.80f);
        float wMult = MathHelper.clamp(cfg.strandWidth, 0.45f, 1.85f);
        float varNorm = MathHelper.clamp((cfg.heightVariance - 1.0f) / 12.0f, 0.0f, 1.0f);

        for (int ox = -radius; ox <= radius; ox++) {
            for (int oz = -radius; oz <= radius; oz++) {
                int distSq = ox * ox + oz * oz;
                if (distSq > radSq) continue;

                int bx = cx + ox;
                int bz = cz + oz;
                int by = findGrassTop(world, bx, cy, bz);
                if (by == Integer.MIN_VALUE) continue;

                if (cfg.meadowSparsity > 0.001f) {
                    float meadowMask = hashFloat(bx >> 2, 17, bz >> 2);
                    if (meadowMask < cfg.meadowSparsity) continue;
                }

                int count = distSq > 484 ? Math.max(6, targetPerBlock / 3) : targetPerBlock;
                int grid = Math.max(3, MathHelper.ceil(MathHelper.sqrt(count)));
                float cell = 1.0f / grid;
                long blockHash = hashBlock(bx, by, bz);

                int placed = 0;
                for (int gx = 0; gx < grid && placed < count; gx++) {
                    for (int gz = 0; gz < grid && placed < count; gz++) {
                        if (bladeCount >= MAX_BLADES) return;
                        long s = mix(blockHash, (gx * 31L + gz) * 2654435761L);

                        float jx = (gx + 0.15f + nextFloat(s, 1) * 0.70f) * cell;
                        float jz = (gz + 0.15f + nextFloat(s, 2) * 0.70f) * cell;

                        float ang = nextFloat(s, 3) * 6.283185f;
                        boolean isTall = nextFloat(s, 4) < (0.10f + varNorm * 0.22f);
                        float rawH = isTall
                                ? (0.68f + nextFloat(s, 5) * (0.38f + varNorm * 0.55f))
                                : (0.34f + nextFloat(s, 5) * 0.28f);

                        int idx = bladeCount++;
                        B_X[idx] = bx + jx;
                        B_Y[idx] = by + 1.0f;
                        B_Z[idx] = bz + jz;
                        B_H[idx] = rawH * hMult;
                        B_W[idx] = (0.018f + nextFloat(s, 6) * 0.010f) * wMult;
                        B_SIN[idx] = MathHelper.sin(ang);
                        B_COS[idx] = MathHelper.cos(ang);
                        B_LEAN[idx] = 0.06f + nextFloat(s, 7) * 0.14f;
                        B_PHASE[idx] = nextFloat(s, 8) * 6.283185f;
                        computeSilkColors(world, bx, by + 1, bz, idx, nextFloat(s, 9), cfg);
                        placed++;
                    }
                }
            }
        }
    }
    private int findGrassTop(World world, int bx, int cy, int bz) {
        for (int dy = 6; dy >= -8; dy--) {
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

    private void computeSilkColors(World world, int bx, int by, int bz, int idx, float hueVar, DenseGrassConfig cfg) {
        MUT_POS.set(bx, by, bz);
        int grassCol = BiomeColors.getGrassColor(world, MUT_POS);

        float r = ((grassCol >> 16) & 0xFF) / 255.0f;
        float g = ((grassCol >> 8) & 0xFF) / 255.0f;
        float b = (grassCol & 0xFF) / 255.0f;

        float shift = (hueVar - 0.5f) * (cfg.leafHueShiftDeg / 220.0f);
        float bright = MathHelper.clamp(cfg.fieldBrightness, 0.5f, 1.35f);
        r = MathHelper.clamp((r + shift * 0.28f) * bright, 0.0f, 1.0f);
        g = MathHelper.clamp((g + Math.abs(shift) * 0.12f) * bright, 0.0f, 1.0f);
        b = MathHelper.clamp((b - shift * 0.22f) * bright, 0.0f, 1.0f);

        float rootM = MathHelper.clamp(cfg.rootTintMult, 0.35f, 1.15f);
        float tipM = MathHelper.clamp(cfg.tipGlowMult, 0.85f, 1.45f);

        B_R0[idx] = MathHelper.clamp(r * rootM * 0.72f, 0.0f, 1.0f);
        B_G0[idx] = MathHelper.clamp(g * rootM * 0.80f, 0.0f, 1.0f);
        B_B0[idx] = MathHelper.clamp(b * rootM * 0.65f, 0.0f, 1.0f);

        B_R1[idx] = MathHelper.clamp(r * tipM * 1.10f, 0.0f, 1.0f);
        B_G1[idx] = MathHelper.clamp(g * tipM * 1.14f, 0.0f, 1.0f);
        B_B1[idx] = MathHelper.clamp(b * tipM * 0.94f, 0.0f, 1.0f);
    }
    private void onRenderWorld(WorldRenderContext context) {
        if (bladeCount == 0 || context.world() == null || context.camera() == null) return;
        DenseGrassConfig cfg = DenseGrassConfig.get();

        Vec3d cam = context.camera().getPos();
        float camX = (float) cam.x;
        float camY = (float) cam.y;
        float camZ = (float) cam.z;
        float maxR = MathHelper.clamp(cfg.viewRadiusBlocks, 16, 96);
        float maxRSq = maxR * maxR;

        long nowTick = context.world().getTime();
        float tSec = (nowTick + context.tickCounter().getTickDelta(false)) * 0.05f;
        float speed = MathHelper.clamp(cfg.breezeSpeedCap, 0.1f, 2.0f) * 2.4f;
        float force = MathHelper.clamp(cfg.breezeForce / 1000.0f, 0.0f, 1.2f) * 0.32f;
        float waveFreq = MathHelper.clamp(220.0f / Math.max(90.0f, cfg.waveLength), 0.18f, 1.2f);
        float flutter = MathHelper.clamp(cfg.tipFlutter / 1000.0f, 0.0f, 1.0f) * 0.06f;
        float recTicks = Math.max(12.0f, cfg.recoveryTimeSec * 20.0f);
        float trampleStr = MathHelper.clamp(cfg.trampleForce / 900.0f, 0.0f, 1.5f);

        MatrixStack matrices = context.matrixStack();
        matrices.push();
        matrices.translate(-camX, -camY, -camZ);
        Matrix4f mat = matrices.peek().getPositionMatrix();

        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);

        BufferBuilder buf = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        int drawn = 0;

        for (int i = 0; i < bladeCount; i++) {
            float bx = B_X[i];
            float bz = B_Z[i];
            float dx = bx - camX;
            float dz = bz - camZ;
            float distSq = dx * dx + dz * dz;
            if (distSq > maxRSq) continue;

            float by = B_Y[i];
            float h = B_H[i];
            float w = B_W[i];
            float sinA = B_SIN[i];
            float cosA = B_COS[i];

            float flow = (bx * 0.85f + bz * 0.52f) * waveFreq - tSec * speed;
            float wave = MathHelper.sin(flow) * 0.72f + MathHelper.sin(flow * 1.75f + B_PHASE[i] * 0.2f) * 0.28f;
            float tipFlut = MathHelper.sin(tSec * speed * 2.3f + B_PHASE[i]) * flutter;

            float bendX = cosA * B_LEAN[i] * h + (wave * force + tipFlut) * h;
            float bendZ = sinA * B_LEAN[i] * h + (wave * force * 0.62f - tipFlut) * h;
            float squash = 0.0f;

            if (cfg.physicsEnabled && distSq < 576.0f) {
                for (int e = 0; e < entCount; e++) {
                    float ex = bx - ENT_X[e];
                    float ez = bz - ENT_Z[e];
                    float eDistSq = ex * ex + ez * ez;
                    float er = ENT_R[e];
                    if (eDistSq < er * er && Math.abs(by - ENT_Y[e]) < 1.4f) {
                        float dist = Math.max(0.05f, MathHelper.sqrt(eDistSq));
                        float push = (1.0f - dist / er) * trampleStr;
                        bendX += (ex / dist) * push * h * 0.95f;
                        bendZ += (ez / dist) * push * h * 0.95f;
                        squash = Math.max(squash, push * 0.62f);
                    }
                }
                for (int t = 0; t < MAX_TRAIL; t++) {
                    long age = nowTick - TR_TICK[t];
                    if (age < 0 || age > recTicks) continue;
                    float tx = bx - TR_X[t];
                    float tz = bz - TR_Z[t];
                    float tDistSq = tx * tx + tz * tz;
                    if (tDistSq < 0.38f && Math.abs(by - TR_Y[t]) < 1.2f) {
                        float f = (1.0f - MathHelper.sqrt(tDistSq) / 0.616f) * (1.0f - age / recTicks) * trampleStr * 0.65f;
                        float side = (tx * TR_DZ[t] - tz * TR_DX[t]) >= 0.0f ? 1.0f : -1.0f;
                        bendX += (-TR_DZ[t] * side) * f * h * 0.75f;
                        bendZ += (TR_DX[t] * side) * f * h * 0.75f;
                        squash = Math.max(squash, f * 0.48f);
                    }
                }
            }

            float topY = by + h * (1.0f - squash);
            float px = -sinA * w;
            float pz = cosA * w;
            float r0 = B_R0[i], g0 = B_G0[i], b0 = B_B0[i];
            float r1 = B_R1[i], g1 = B_G1[i], b1 = B_B1[i];

            if (distSq > 225.0f) {
                buf.vertex(mat, bx - px, by, bz - pz).color(r0, g0, b0, 1.0f);
                buf.vertex(mat, bx + px, by, bz + pz).color(r0, g0, b0, 1.0f);
                buf.vertex(mat, bx + bendX, topY, bz + bendZ).color(r1, g1, b1, 1.0f);
                buf.vertex(mat, bx + bendX, topY, bz + bendZ).color(r1, g1, b1, 1.0f);
            } else {
                float midY = by + (topY - by) * 0.54f;
                float midX = bx + bendX * 0.36f;
                float midZ = bz + bendZ * 0.36f;
                float mpx = px * 0.55f;
                float mpz = pz * 0.55f;
                float mr = (r0 + r1) * 0.5f, mg = (g0 + g1) * 0.5f, mb = (b0 + b1) * 0.5f;

                buf.vertex(mat, bx - px, by, bz - pz).color(r0, g0, b0, 1.0f);
                buf.vertex(mat, bx + px, by, bz + pz).color(r0, g0, b0, 1.0f);
                buf.vertex(mat, midX + mpx, midY, midZ + mpz).color(mr, mg, mb, 1.0f);
                buf.vertex(mat, midX - mpx, midY, midZ - mpz).color(mr, mg, mb, 1.0f);

                buf.vertex(mat, midX - mpx, midY, midZ - mpz).color(mr, mg, mb, 1.0f);
                buf.vertex(mat, midX + mpx, midY, midZ + mpz).color(mr, mg, mb, 1.0f);
                buf.vertex(mat, bx + bendX, topY, bz + bendZ).color(r1, g1, b1, 1.0f);
                buf.vertex(mat, bx + bendX, topY, bz + bendZ).color(r1, g1, b1, 1.0f);
            }
            drawn++;
        }

        if (drawn > 0) {
            BufferRenderer.drawWithGlobalProgram(buf.end());
        }
        RenderSystem.enableCull();
        matrices.pop();
    }
    private static long hashConfig(DenseGrassConfig cfg) {
        long h = 1469598103934665603L;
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
        return h;
    }

    private static long hashBlock(int x, int y, int z) {
        long h = x * 341873128712L + z * 132897987541L + y * 42317861L;
        return mix(h, 0x9E3779B97F4A7C15L);
    }

    private static long mix(long a, long b) {
        long z = a ^ b;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static float nextFloat(long seed, int salt) {
        long z = mix(seed, salt * 0x517CC1B727220A95L);
        return ((z >>> 40) & 0xFFFFFF) / (float) 0x1000000;
    }

    private static float hashFloat(int x, int y, int z) {
        return nextFloat(hashBlock(x, y, z), 99);
    }
}
