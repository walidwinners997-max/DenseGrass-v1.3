package com.lembanss.densegrass;

import com.lembanss.densegrass.config.DenseGrassConfig;
import com.lembanss.densegrass.config.DenseGrassConfig.GrassStyle;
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
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public class DenseGrassClient implements ClientModInitializer {

    private static final Identifier SILK_BLADE_TEX = Identifier.of("densegrass", "textures/blade/silk_blade.png");

    private static final int MAX_BLADES = 140000;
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
    private static final float[] B_MIN_X = new float[MAX_BLADES];
    private static final float[] B_MAX_X = new float[MAX_BLADES];
    private static final float[] B_MIN_Z = new float[MAX_BLADES];
    private static final float[] B_MAX_Z = new float[MAX_BLADES];
    private static int bladeCount = 0;
    private static int lastCenterX = Integer.MIN_VALUE;
    private static int lastCenterY = Integer.MIN_VALUE;
    private static int lastCenterZ = Integer.MIN_VALUE;
    private static int rebuildTimer = 0;
    private static long lastConfigHash = 0L;
    private static boolean lastReplaceVanilla = true;

    private static final int MAX_TRAIL = 140;
    private static final float[] TR_X = new float[MAX_TRAIL];
    private static final float[] TR_Y = new float[MAX_TRAIL];
    private static final float[] TR_Z = new float[MAX_TRAIL];
    private static final float[] TR_DX = new float[MAX_TRAIL];
    private static final float[] TR_DZ = new float[MAX_TRAIL];
    private static final long[] TR_TICK = new long[MAX_TRAIL];
    private static int trailIdx = 0;
    private static double prevStepX = 0.0, prevStepZ = 0.0;

    private static float playerMinX, playerMaxX, playerMinY, playerMaxY, playerMinZ, playerMaxZ;
    private static boolean hasPlayerBox = false;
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

        if (cfg.replaceVanillaGrass != lastReplaceVanilla) {
            lastReplaceVanilla = cfg.replaceVanillaGrass;
            if (client.worldRenderer != null) client.worldRenderer.reload();
        }

        if (!cfg.enabled) {
            bladeCount = 0;
            hasPlayerBox = false;
            return;
        }

        Box pBox = client.player.getBoundingBox().expand(0.04, 0.0, 0.04);
        playerMinX = (float) pBox.minX;
        playerMaxX = (float) pBox.maxX;
        playerMinY = (float) pBox.minY;
        playerMaxY = (float) pBox.maxY;
        playerMinZ = (float) pBox.minZ;
        playerMaxZ = (float) pBox.maxZ;
        hasPlayerBox = true;

        if (cfg.carvedFootpath) {
            recordFootstep(client.world, client.player);
        }

        int px = MathHelper.floor(client.player.getX());
        int py = MathHelper.floor(client.player.getY());
        int pz = MathHelper.floor(client.player.getZ());
        long cfgHash = hashConfig(cfg);

        if (rebuildTimer > 0) rebuildTimer--;
        boolean moved = Math.abs(px - lastCenterX) >= 5 || Math.abs(py - lastCenterY) >= 3 || Math.abs(pz - lastCenterZ) >= 5;

        if (cfgHash != lastConfigHash || (rebuildTimer == 0 && moved)) {
            buildGrassField(client.world, px, py, pz, cfg);
            lastCenterX = px;
            lastCenterY = py;
            lastCenterZ = pz;
            lastConfigHash = cfgHash;
            rebuildTimer = 14;
        }
    }

    private void recordFootstep(World world, LivingEntity player) {
        double x = player.getX();
        double z = player.getZ();
        double dSq = (x - prevStepX) * (x - prevStepX) + (z - prevStepZ) * (z - prevStepZ);
        if (0.04 > dSq) return;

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
        int targetPerBlock = MathHelper.clamp(cfg.strandsPerBlock, 8, 160);

        for (int ox = -radius; ox <= radius; ox++) {
            for (int oz = -radius; oz <= radius; oz++) {
                int distSq = ox * ox + oz * oz;
                if (distSq > radSq) continue;

                int bx = cx + ox;
                int bz = cz + oz;
                int by = findGrassTop(world, bx, cy, bz);
                if (by == Integer.MIN_VALUE) continue;

                int count = distSq > 900 ? Math.max(5, targetPerBlock / 4) : (distSq > 289 ? Math.max(10, targetPerBlock / 2) : targetPerBlock);
                long blockHash = hashBlock(bx, by, bz);

                int clumpCount = Math.max(5, Math.min(9, count / 5));
                for (int c = 0; c != clumpCount; c++) {
                    long cSeed = mix(blockHash, (c + 1L) * 918273645L);
                    float clumpX = bx - 0.14f + nextFloat(cSeed, 1) * 1.28f;
                    float clumpZ = bz - 0.14f + nextFloat(cSeed, 2) * 1.28f;
                    float clumpRadius = 0.22f + nextFloat(cSeed, 3) * 0.24f;

                    int inClump = (count / clumpCount) + (c == 0 ? (count % clumpCount) : 0);
                    for (int b = 0; b != inClump; b++) {
                        if (bladeCount == MAX_BLADES) return;
                        long s = mix(cSeed, (b + 1L) * 2654435761L);

                        float rNorm = (nextFloat(s, 1) + nextFloat(s, 2)) * 0.5f;
                        float theta = nextFloat(s, 3) * 6.283185f;
                        float wx = clumpX + MathHelper.cos(theta) * (rNorm * clumpRadius);
                        float wz = clumpZ + MathHelper.sin(theta) * (rNorm * clumpRadius);

                        float worldNoise = 0.5f + 0.5f * (MathHelper.sin(wx * 0.42f + wz * 0.31f) * MathHelper.cos(wx * 0.27f - wz * 0.49f));
                        if (nextFloat(s, 11) > (0.86f + worldNoise * 0.14f)) continue;

                        int realBx = MathHelper.floor(wx);
                        int realBz = MathHelper.floor(wz);
                        int realBy = (realBx == bx && realBz == bz) ? by : findGrassTop(world, realBx, by, realBz);
                        if (realBy == Integer.MIN_VALUE) continue;

                        // منع تداخل الشعيرة مع حافة جرف أو بلوكة مجاورة
                        float localX = wx - realBx;
                        float localZ = wz - realBz;
                        if (0.06f > localX && !hasSameLevelGrass(world, realBx - 1, realBy, realBz)) wx = realBx + 0.06f;
                        if (localX > 0.94f && !hasSameLevelGrass(world, realBx + 1, realBy, realBz)) wx = realBx + 0.94f;
                        if (0.06f > localZ && !hasSameLevelGrass(world, realBx, realBy, realBz - 1)) wz = realBz + 0.06f;
                        if (localZ > 0.94f && !hasSameLevelGrass(world, realBx, realBy, realBz + 1)) wz = realBz + 0.94f;

                        float ang = nextFloat(s, 4) * 6.283185f;
                        float baseH = (0.44f + nextFloat(s, 5) * 0.26f) * (0.88f + worldNoise * 0.24f);
                        float wMult = 1.0f;
                        float extraLean = 0.0f;

                        if (cfg.heightVariance > 1.01f && 0.20f > nextFloat(s, 6)) {
                            baseH *= (1.15f + nextFloat(s, 7) * (cfg.heightVariance - 1.0f) * 0.55f);
                            wMult = 1.15f;
                            extraLean = 0.12f + nextFloat(s, 8) * 0.14f;
                        }

                        int idx = bladeCount++;
                        B_X[idx] = wx;
                        B_Y[idx] = realBy + 1.0f;
                        B_Z[idx] = wz;
                        B_H[idx] = baseH * cfg.strandHeight;
                        B_W[idx] = 0.062f * cfg.strandWidth * wMult;
                        B_SIN[idx] = MathHelper.sin(ang);
                        B_COS[idx] = MathHelper.cos(ang);
                        B_LEAN[idx] = 0.10f + nextFloat(s, 9) * 0.15f + extraLean;
                        B_PHASE[idx] = nextFloat(s, 10) * 6.283185f;
                        B_MIN_X[idx] = isBlockedSide(world, realBx - 1, realBy + 1, realBz) ? realBx + 0.04f : realBx - 2.0f;
                        B_MAX_X[idx] = isBlockedSide(world, realBx + 1, realBy + 1, realBz) ? realBx + 0.96f : realBx + 3.0f;
                        B_MIN_Z[idx] = isBlockedSide(world, realBx, realBy + 1, realBz - 1) ? realBz + 0.04f : realBz - 2.0f;
                        B_MAX_Z[idx] = isBlockedSide(world, realBx, realBy + 1, realBz + 1) ? realBz + 0.96f : realBz + 3.0f;
                        computeRootAndTipColors(world, realBx, realBy + 1, realBz, idx, nextFloat(s, 12), cfg);
                    }
                }
            }
        }
    }
    private boolean isBlockedSide(World world, int x, int y, int z) {
        MUT_POS.set(x, y, z);
        BlockState st = world.getBlockState(MUT_POS);
        return st.isOpaqueFullCube(world, MUT_POS) || !st.getFluidState().isEmpty();
    }

    private boolean hasSameLevelGrass(World world, int x, int y, int z) {
        MUT_POS.set(x, y, z);
        BlockState g = world.getBlockState(MUT_POS);
        return g.isOf(Blocks.GRASS_BLOCK) || g.isOf(Blocks.MOSS_BLOCK);
    }

    private int findGrassTop(World world, int bx, int cy, int bz) {
        for (int dy = 7; dy >= -9; dy--) {
            int y = cy + dy;
            MUT_POS.set(bx, y, bz);
            BlockState ground = world.getBlockState(MUT_POS);
            if (!ground.isOf(Blocks.GRASS_BLOCK) && !ground.isOf(Blocks.MOSS_BLOCK)) continue;

            MUT_POS.set(bx, y + 1, bz);
            BlockState above = world.getBlockState(MUT_POS);
            if (!above.getFluidState().isEmpty()) continue;
            if (above.isAir() || above.isOf(Blocks.SHORT_GRASS) || above.isOf(Blocks.TALL_GRASS)
                    || above.isOf(Blocks.FERN) || above.isOf(Blocks.LARGE_FERN)) {
                return y;
            }
        }
        return Integer.MIN_VALUE;
    }

    private void computeRootAndTipColors(World world, int bx, int by, int bz, int idx, float hueVar, DenseGrassConfig cfg) {
        MUT_POS.set(bx, by, bz);
        int grassCol = BiomeColors.getGrassColor(world, MUT_POS);

        float r = ((grassCol >> 16) & 0xFF) / 255.0f;
        float g = ((grassCol >> 8) & 0xFF) / 255.0f;
        float b = (grassCol & 0xFF) / 255.0f;

        B_R0[idx] = r * 0.64f;
        B_G0[idx] = g * 0.70f;
        B_B0[idx] = b * 0.58f;

        float shift = (hueVar - 0.5f) * (cfg.hueShiftDeg / 90.0f);
        B_R1[idx] = MathHelper.clamp((r + shift * 0.30f) * cfg.tipBrightness, 0.0f, 1.0f);
        B_G1[idx] = MathHelper.clamp((g + Math.abs(shift) * 0.12f) * cfg.tipBrightness, 0.0f, 1.0f);
        B_B1[idx] = MathHelper.clamp((b - shift * 0.22f) * cfg.tipBrightness, 0.0f, 1.0f);
    }

    private void onRenderWorld(WorldRenderContext context) {
        DenseGrassConfig cfg = DenseGrassConfig.get();
        if (!cfg.enabled || bladeCount == 0 || context.world() == null || context.camera() == null) return;

        Vec3d cam = context.camera().getPos();
        float camX = (float) cam.x, camY = (float) cam.y, camZ = (float) cam.z;
        Vector3f look = context.camera().getHorizontalPlane();
        float lookX = look.x, lookZ = look.z;

        float maxR = MathHelper.clamp(cfg.viewRadiusBlocks, 16, 96);
        float maxRSq = maxR * maxR;
        float fadeSq = (maxR * 0.84f) * (maxR * 0.84f);

        long nowTick = context.world().getTime();
        float tSec = (nowTick + context.tickCounter().getTickDelta(false)) * 0.05f;
        float speed = cfg.rippleSpeed * 3.1f;
        float force = cfg.rippleStrength * 0.68f;
        float flutter = cfg.tipFlutter * 0.11f;
        float recTicks = Math.max(10.0f, cfg.pathRecoverySec * 20.0f);
        float reach = MathHelper.clamp(cfg.tipColorReach, 0.0f, 0.70f);
        float curvePow = MathHelper.clamp(cfg.gradientCurve, 0.40f, 2.50f);
        boolean isRibbon = cfg.grassStyle == GrassStyle.CLASSIC_RIBBON;

        MatrixStack matrices = context.matrixStack();
        matrices.push();
        matrices.translate(-camX, -camY, -camZ);
        Matrix4f mat = matrices.peek().getPositionMatrix();

        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderTexture(0, SILK_BLADE_TEX);
        RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);

        BufferBuilder buf = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
        int drawn = 0;

        for (int i = 0; i != bladeCount; i++) {
            float bx = B_X[i], bz = B_Z[i];
            float dx = bx - camX, dz = bz - camZ;
            float distSq = dx * dx + dz * dz;
            if (distSq > maxRSq) continue;

            // استبعاد الشعيرات البعيدة خلف ظهر الكاميرا لرفع الفريمات فوراً
            if (distSq > 16.0f && -2.5f > (dx * lookX + dz * lookZ)) continue;

            float h = B_H[i];
            if (distSq > fadeSq) {
                h *= Math.max(0.05f, 1.0f - (distSq - fadeSq) / (maxRSq - fadeSq));
            }

            float by = B_Y[i], w = B_W[i], sinA = B_SIN[i], cosA = B_COS[i];

            float curlPhase = tSec * speed * 0.65f + (bx * 0.75f + bz * 0.65f) + B_PHASE[i] * 0.35f;
            float driftX = MathHelper.cos(curlPhase) * 0.085f;
            float driftZ = MathHelper.sin(curlPhase) * 0.085f;

            float g1 = MathHelper.sin((bx * 0.78f + bz * 0.62f) * 1.15f - tSec * speed * 1.35f);
            float g2 = MathHelper.sin((bx * -0.45f + bz * 0.89f) * 0.95f - tSec * speed * 1.10f + 1.7f);
            float rawGust = Math.max(0.0f, (g1 * 0.60f + g2 * 0.40f));
            float gustPush = rawGust * rawGust * force;

            float flutX = MathHelper.sin(tSec * speed * 3.2f + B_PHASE[i]) * flutter * h;
            float flutZ = MathHelper.cos(tSec * speed * 2.9f + B_PHASE[i]) * flutter * h;

            float bendX = (cosA * B_LEAN[i] + driftX + gustPush * 0.82f) * h;
            float bendZ = (sinA * B_LEAN[i] + driftZ + gustPush * 0.57f) * h;
            float squash = Math.min(0.22f, gustPush * 0.26f);

            float sheen = 1.0f + gustPush * 0.24f;
            float r1 = Math.min(1.0f, B_R1[i] * sheen);
            float g1c = Math.min(1.0f, B_G1[i] * sheen);
            float b1 = Math.min(1.0f, B_B1[i] * sheen);

            if (cfg.carvedFootpath && 576.0f > distSq) {
                for (int t = 0; t != MAX_TRAIL; t++) {
                    long age = nowTick - TR_TICK[t];
                    if (0 > age || age > recTicks) continue;
                    float tx = bx - TR_X[t], tz = bz - TR_Z[t];
                    float tDistSq = tx * tx + tz * tz;
                    if (0.24f > tDistSq && 1.1f > Math.abs(by - TR_Y[t])) {
                        float f = (1.0f - MathHelper.sqrt(tDistSq) / 0.49f) * (1.0f - age / recTicks);
                        float side = (tx * TR_DZ[t] - tz * TR_DX[t]) >= 0.0f ? 1.0f : -1.0f;
                        bendX += (-TR_DZ[t] * side) * f * h * 1.05f;
                        bendZ += (TR_DX[t] * side) * f * h * 1.05f;
                        squash = Math.max(squash, Math.min(0.88f, f * 0.85f));
                    }
                }
            }

            if (cfg.antiClipping) {
                float tipX = MathHelper.clamp(bx + bendX + flutX, B_MIN_X[i], B_MAX_X[i]);
                float tipZ = MathHelper.clamp(bz + bendZ + flutZ, B_MIN_Z[i], B_MAX_Z[i]);
                if (hasPlayerBox && 9.0f > distSq && by + h > playerMinY && playerMaxY > by) {
                    if (tipX > playerMinX && playerMaxX > tipX && tipZ > playerMinZ && playerMaxZ > tipZ) {
                        float dL = tipX - playerMinX, dR = playerMaxX - tipX;
                        float dF = tipZ - playerMinZ, dB = playerMaxZ - tipZ;
                        float m = Math.min(Math.min(dL, dR), Math.min(dF, dB));
                        if (m == dL) tipX = playerMinX;
                        else if (m == dR) tipX = playerMaxX;
                        else if (m == dF) tipZ = playerMinZ;
                        else tipZ = playerMaxZ;
                        squash = Math.max(squash, 0.35f);
                    }
                }
                bendX = tipX - bx - flutX;
                bendZ = tipZ - bz - flutZ;
            }

            drawTexturedArcBlade(buf, mat, bx, by, bz, h * (1.0f - squash), w, sinA, cosA, bendX, bendZ,
                    flutX, flutZ, B_R0[i], B_G0[i], B_B0[i], r1, g1c, b1,
                    reach, curvePow, isRibbon, distSq > 144.0f);
            drawn++;
        }

        if (drawn > 0) BufferRenderer.drawWithGlobalProgram(buf.end());
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        matrices.pop();
    }
    private static void drawTexturedArcBlade(BufferBuilder buf, Matrix4f mat, float bx, float by, float bz,
                                             float h, float w, float sinA, float cosA, float bendX, float bendZ,
                                             float flutX, float flutZ, float r0, float g0, float b0,
                                             float r1, float g1, float b1, float reach, float curvePow,
                                             boolean isRibbon, boolean farLod) {
        float px = -sinA * w, pz = cosA * w;
        float lockEnd = 1.0f - reach;

        float f1 = 0.36f, f2 = 0.72f;
        float m1 = lockEnd >= f1 ? 0.0f : (float) Math.pow((f1 - lockEnd) / Math.max(0.01f, reach), curvePow);
        float m2 = lockEnd >= f2 ? 0.0f : (float) Math.pow((f2 - lockEnd) / Math.max(0.01f, reach), curvePow);

        float rA = r0 + (r1 - r0) * m1, gA = g0 + (g1 - g0) * m1, bA = b0 + (b1 - b0) * m1;
        float rB = r0 + (r1 - r0) * m2, gB = g0 + (g1 - g0) * m2, bB = b0 + (b1 - b0) * m2;

        float uMin = isRibbon ? 0.25f : 0.0f;
        float uMax = isRibbon ? 0.75f : 1.0f;

        if (farLod) {
            buf.vertex(mat, bx - px, by, bz - pz).texture(uMin, 1.0f).color(r0, g0, b0, 1.0f);
            buf.vertex(mat, bx + px, by, bz + pz).texture(uMax, 1.0f).color(r0, g0, b0, 1.0f);
            buf.vertex(mat, bx + bendX + flutX + px, by + h, bz + bendZ + flutZ + pz).texture(uMax, 0.0f).color(r1, g1, b1, 1.0f);
            buf.vertex(mat, bx + bendX + flutX - px, by + h, bz + bendZ + flutZ - pz).texture(uMin, 0.0f).color(r1, g1, b1, 1.0f);
            return;
        }

        float x1 = bx + bendX * 0.14f, y1 = by + h * f1, z1 = bz + bendZ * 0.14f;
        float x2 = bx + bendX * 0.50f, y2 = by + h * f2, z2 = bz + bendZ * 0.50f;
        float x3 = bx + bendX + flutX, y3 = by + h,      z3 = bz + bendZ + flutZ;

        float v1 = 1.0f - f1;
        float v2 = 1.0f - f2;

        buf.vertex(mat, bx - px, by, bz - pz).texture(uMin, 1.0f).color(r0, g0, b0, 1.0f);
        buf.vertex(mat, bx + px, by, bz + pz).texture(uMax, 1.0f).color(r0, g0, b0, 1.0f);
        buf.vertex(mat, x1 + px, y1, z1 + pz).texture(uMax, v1).color(rA, gA, bA, 1.0f);
        buf.vertex(mat, x1 - px, y1, z1 - pz).texture(uMin, v1).color(rA, gA, bA, 1.0f);

        buf.vertex(mat, x1 - px, y1, z1 - pz).texture(uMin, v1).color(rA, gA, bA, 1.0f);
        buf.vertex(mat, x1 + px, y1, z1 + pz).texture(uMax, v1).color(rA, gA, bA, 1.0f);
        buf.vertex(mat, x2 + px, y2, z2 + pz).texture(uMax, v2).color(rB, gB, bB, 1.0f);
        buf.vertex(mat, x2 - px, y2, z2 - pz).texture(uMin, v2).color(rB, gB, bB, 1.0f);

        buf.vertex(mat, x2 - px, y2, z2 - pz).texture(uMin, v2).color(rB, gB, bB, 1.0f);
        buf.vertex(mat, x2 + px, y2, z2 + pz).texture(uMax, v2).color(rB, gB, bB, 1.0f);
        buf.vertex(mat, x3 + px, y3, z3 + pz).texture(uMax, 0.0f).color(r1, g1, b1, 1.0f);
        buf.vertex(mat, x3 - px, y3, z3 - pz).texture(uMin, 0.0f).color(r1, g1, b1, 1.0f);
    }

    private static long hashConfig(DenseGrassConfig cfg) {
        long h = 1469598103934665603L;
        h = (h ^ (cfg.enabled ? 1 : 0)) * 1099511628211L;
        h = (h ^ cfg.grassStyle.ordinal()) * 1099511628211L;
        h = (h ^ cfg.strandsPerBlock) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.strandHeight)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.strandWidth)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.heightVariance)) * 1099511628211L;
        h = (h ^ cfg.viewRadiusBlocks) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.tipBrightness)) * 1099511628211L;
        h = (h ^ cfg.hueShiftDeg) * 1099511628211L;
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
}
