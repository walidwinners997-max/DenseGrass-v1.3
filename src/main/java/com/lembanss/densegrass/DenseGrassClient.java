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
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import java.util.ArrayList;
import java.util.List;

public class DenseGrassClient implements ClientModInitializer {

    private static final int MAX_BLADES = 150000;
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

    private static float hash1D(int n) {
        n = (n << 13) ^ n;
        n = n * (n * n * 15731 + 789221) + 1376312589;
        return (n & 0x7FFFFF) / (float) 0x7FFFFF;
    }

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

    private static final List<TrailNode> TRAIL_NODES = new ArrayList<>();

    private static int lastBuildX = Integer.MAX_VALUE;
    private static int lastBuildZ = Integer.MAX_VALUE;
    private static int lastConfigHash = 0;
    private static boolean forceRebuild = false;
    private static double fluidTime = 14.2;
    private static long lastNanoTime = 0L;
    private static double lastPlayerX = 0.0;
    private static double lastPlayerZ = 0.0;

    private static int getEffectiveRadius(DenseGrassConfig cfg) {
        return MathHelper.clamp(cfg.viewRadiusBlocks, 16, 128);
    }

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.world == null || client.player == null) {
                activeBlades = 0;
                TRAIL_NODES.clear();
                return;
            }
            DenseGrassConfig cfg = DenseGrassConfig.get();
            if (!cfg.enabled) {
                activeBlades = 0;
                TRAIL_NODES.clear();
                return;
            }

            int cfgHash = computeConfigHash(cfg);
            int px = client.player.getBlockX();
            int pz = client.player.getBlockZ();
            int moveDist = Math.abs(px - lastBuildX) + Math.abs(pz - lastBuildZ);

            if (activeBlades == 0 || forceRebuild || cfgHash != lastConfigHash || moveDist >= 7) {
                lastBuildX = px;
                lastBuildZ = pz;
                lastConfigHash = cfgHash;
                forceRebuild = false;
                rebuildBladeField(client, cfg);
            }
            updateTrails(client, cfg);
        });

        WorldRenderEvents.AFTER_ENTITIES.register(this::renderDenseGrass);
    }

    private static int computeConfigHash(DenseGrassConfig cfg) {
        int h = cfg.strandsPerBlock * 31 + Float.floatToIntBits(cfg.meadowSparsity);
        h = h * 31 + Float.floatToIntBits(cfg.strandHeight);
        h = h * 31 + Float.floatToIntBits(cfg.heightVariance);
        h = h * 31 + Float.floatToIntBits(cfg.strandWidth);
        h = h * 31 + getEffectiveRadius(cfg);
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
        float centerX = pPos.getX() + 0.5f;
        float centerZ = pPos.getZ() + 0.5f;

        int radius = getEffectiveRadius(cfg);
        float maxDist = radius;
        float meltStart = maxDist * 0.78f;
        float meltRange = maxDist - meltStart;

        int minY = Math.max(client.world.getBottomY(), pPos.getY() - 18);
        int maxY = Math.min(client.world.getTopY() - 1, pPos.getY() + 18);

        boolean isWild = (cfg.grassType == DenseGrassConfig.GrassType.WILD_MEADOW);
        float baseH = cfg.strandHeight * (isWild ? 1.25f : 1.00f);
        float sparsity = MathHelper.clamp(cfg.meadowSparsity, 0.0f, 0.98f);
        float bright = cfg.fieldBrightness * (cfg.shaderShadowSync ? 0.84f : 1.00f);
        float hueShiftRad = (cfg.leafHueShiftDeg / 180.0f) * 3.14159f;
        float rootMult = cfg.rootTintMult;
        float tipMult = cfg.tipGlowMult;
        float gradPow = Math.max(0.20f, cfg.gradientCurve);
        float varScale = Math.max(1.0f, cfg.heightVariance);

        float area = 3.14159f * maxDist * maxDist;
        int targetSamples = Math.min(MAX_BLADES, Math.max(3000, (int) (area * cfg.strandsPerBlock * 0.25f)));
        float goldenAngle = 2.3999632f;

        BlockPos.Mutable mPos = new BlockPos.Mutable();
        for (int n = 0; n != targetSamples; n++) {
            // إزاحة المركز (+ 5.5f) لمنع تكتل العشب على شكل وردة تحت اللاعب
            float tNorm = (n + 5.5f) / (float) (targetSamples + 5.5f);
            float r = maxDist * (float) Math.pow(tNorm, 0.54);
            float theta = n * goldenAngle + hash1D(n) * 0.85f;

            float wx = centerX + MathHelper.cos(theta) * r;
            float wz = centerZ + MathHelper.sin(theta) * r;

            int bx = MathHelper.floor(wx);
            int bz = MathHelper.floor(wz);
            if (!client.world.isChunkLoaded(bx >> 4, bz >> 4)) continue;

            if (sparsity > 0.01f) {
                float sparseField = valueNoise(wx * 0.14f + 41.0f, wz * 0.14f - 19.0f);
                if (sparsity > sparseField) continue;
            }
            for (int y = maxY; y != minY - 1; y--) {
                mPos.set(bx, y, bz);
                BlockState state = client.world.getBlockState(mPos);
                if (state.isOf(Blocks.GRASS_BLOCK)) {
                    mPos.set(bx, y + 1, bz);
                    BlockState above = client.world.getBlockState(mPos);
                    boolean validTop = (above.isAir() && above.getFluidState().isEmpty())
                        || (cfg.replaceVanillaGrass && (above.isOf(Blocks.SHORT_GRASS) || above.isOf(Blocks.TALL_GRASS)));
                    if (validTop) {
                        float localX = wx - bx;
                        float localZ = wz - bz;
                        float wallMargin = 0.14f;
                        if (localX < wallMargin) {
                            mPos.set(bx - 1, y + 1, bz);
                            if (!client.world.getBlockState(mPos).getCollisionShape(client.world, mPos).isEmpty()) break;
                        } else if (localX > 1.0f - wallMargin) {
                            mPos.set(bx + 1, y + 1, bz);
                            if (!client.world.getBlockState(mPos).getCollisionShape(client.world, mPos).isEmpty()) break;
                        }
                        if (localZ < wallMargin) {
                            mPos.set(bx, y + 1, bz - 1);
                            if (!client.world.getBlockState(mPos).getCollisionShape(client.world, mPos).isEmpty()) break;
                        } else if (localZ > 1.0f - wallMargin) {
                            mPos.set(bx, y + 1, bz + 1);
                            if (!client.world.getBlockState(mPos).getCollisionShape(client.world, mPos).isEmpty()) break;
                        }

                        float horizon = 1.0f;
                        if (r > meltStart && meltRange > 0.001f) {
                            float ht = (r - meltStart) / meltRange;
                            horizon = MathHelper.clamp(1.0f - (ht * ht * (3.0f - 2.0f * ht)), 0.0f, 1.0f);
                        }

                        mPos.set(bx, y, bz);
                        int color = BiomeColors.getGrassColor(client.world, mPos);
                        float rBlock = ((color >> 16) & 255) / 255.0f;
                        float gBlock = ((color >> 8) & 255) / 255.0f;
                        float bBlock = (color & 255) / 255.0f;

                        float bHash = hash1D(n * 31 + bx * 17);
                        float rHeight = hash1D(n * 73 - bz * 29);
                        float shadeHash = hash1D(n * 97 + bx * 13);

                        // إصلاح Height Variation: 85% من العشب يبقى على طولك الطبيعي، و15% فقط يرتفع حتى varScale (50x)
                        float mult;
                        if (varScale <= 1.01f) {
                            mult = 1.0f;
                        } else if (rHeight < 0.85f) {
                            float normT = rHeight / 0.85f;
                            mult = 0.85f + normT * 0.30f;
                        } else {
                            float spikeT = (rHeight - 0.85f) / 0.15f;
                            mult = MathHelper.lerp(spikeT * spikeT, 1.15f, varScale);
                        }
                        float h = Math.max(0.15f, baseH * mult * Math.max(0.45f, horizon));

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
                        B_Y[idx] = y + 1.0f;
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
                    break;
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

        if (moveSq > 0.015) {
            float dist = MathHelper.sqrt((float) moveSq);
            TRAIL_NODES.add(new TrailNode((float) px, (float) py, (float) pz, (float) (dx / dist), (float) (dz / dist), now));
            lastPlayerX = px;
            lastPlayerZ = pz;
            if (TRAIL_NODES.size() > 140) {
                TRAIL_NODES.remove(0);
            }
        }
    }

    private void renderDenseGrass(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        DenseGrassConfig cfg = DenseGrassConfig.get();
        if (!cfg.enabled || activeBlades == 0 || client.world == null || client.player == null) return;

        float rainMult = client.world.isRaining() ? 1.40f : 1.0f;

        long nowNano = System.nanoTime();
        if (lastNanoTime != 0L && cfg.breezeSpeedCap > 0.001f) {
            double dt = Math.min(0.05, (nowNano - lastNanoTime) / 1_000_000_000.0);
            fluidTime += dt * cfg.breezeSpeedCap * 1.25 * rainMult;
        }
        lastNanoTime = nowNano;

        float t = (float) fluidTime;
        Vec3d cam = context.camera().getPos();
        float camX = (float) cam.x;
        float camY = (float) cam.y;
        float camZ = (float) cam.z;
        Matrix4f baseMatrix = context.matrixStack().peek().getPositionMatrix();

        float maxDist = (float) getEffectiveRadius(cfg);
        float maxDistSq = maxDist * maxDist;

        boolean isRibbon = (cfg.grassType == DenseGrassConfig.GrassType.BANDED_RIBBON);
        boolean isWild = (cfg.grassType == DenseGrassConfig.GrassType.WILD_MEADOW);
        float baseW = 0.115f * cfg.strandWidth * (isRibbon ? 1.48f : 1.00f);
        float leanFactor = isWild ? 0.14f : 0.06f;

        // مضاعفة قوة الأشرطة (Sliders) ليكون لها فرق قوي وواضح جداً
        float windStrength = (cfg.breezeForce / 180.0f) * rainMult;
        float wiggleAmp = (0.04f + (cfg.tipFlutter / 420.0f)) * rainMult;

        List<Entity> nearbyEntities = cfg.physicsEnabled ? client.world.getOtherEntities(null,
            new Box(cam.x - 16, cam.y - 5, cam.z - 16, cam.x + 16, cam.y + 5, cam.z + 16)) : List.of();
        List<Entity> allEntities = new ArrayList<>(nearbyEntities);
        if (cfg.physicsEnabled && !allEntities.contains(client.player)) {
            allEntities.add(client.player);
        }

        long nowMs = System.currentTimeMillis();
        long durMs = Math.max(100L, (long) (cfg.recoveryTimeSec * 1000.0f));
        float pushMult = (cfg.trampleForce / 420.0f) * 1.65f;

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

            float flex = MathHelper.clamp(h * 0.85f, 0.20f, 3.20f);
            float cellScale = 0.34f - (cfg.waveLength / 1000.0f) * 0.24f;

            float w1 = MathHelper.sin(wx * cellScale + wz * cellScale * 0.45f - t * 1.45f);
            float w2 = MathHelper.cos(wz * cellScale * 1.15f - wx * cellScale * 0.55f - t * 1.15f + 1.7f);
            float w3 = MathHelper.sin((wx - wz) * cellScale * 0.75f + t * 1.85f);

            float waveX = (w1 * 0.55f + w3 * 0.45f);
            float waveZ = (w2 * 0.55f - w3 * 0.45f);

            float streamPush = (windStrength * 0.65f + 0.08f) * flex;
            float tipFlutterX = MathHelper.sin(t * 2.2f + bHash * 12.56f + wx * 0.6f) * wiggleAmp * 0.50f * flex;
            float tipFlutterZ = MathHelper.cos(t * 2.0f + bHash * 12.56f + wz * 0.6f) * wiggleAmp * 0.50f * flex;

            float cleanLean = leanFactor * h;
            float tipX = cosA * cleanLean + (waveX * streamPush) + tipFlutterX;
            float tipZ = sinA * cleanLean + (waveZ * streamPush) + tipFlutterZ;
            if (cfg.physicsEnabled && 324.0f > distSq) {
                for (int e = 0; e != allEntities.size(); e++) {
                    Entity ent = allEntities.get(e);
                    float ex = wx - (float) ent.getX();
                    float ez = wz - (float) ent.getZ();
                    float ey = Math.abs(wy - (float) ent.getY());
                    float eDistSq = ex * ex + ez * ez;
                    if (1.6f > ey && 1.35f > eDistSq && eDistSq > 0.0001f) {
                        float eDist = MathHelper.sqrt(eDistSq);
                        float push = (1.0f - (eDist / 1.16f)) * h * pushMult * 1.45f;
                        tipX = (ex / eDist) * push + (waveX * streamPush) * 0.15f;
                        tipZ = (ez / eDist) * push + (waveZ * streamPush) * 0.15f;
                        h *= Math.max(0.14f, 1.0f - push * 0.60f);
                    }
                }

                for (int tr = 0; tr != TRAIL_NODES.size(); tr++) {
                    TrailNode node = TRAIL_NODES.get(tr);
                    float tx = wx - node.x;
                    float tz = wz - node.z;
                    float ty = Math.abs(wy - node.y);
                    float tDistSq = tx * tx + tz * tz;
                    if (1.4f > ty && 1.15f > tDistSq) {
                        float ageRatio = 1.0f - MathHelper.clamp((float) (nowMs - node.timeMs) / (float) durMs, 0.0f, 1.0f);
                        float remain = ageRatio * ageRatio;
                        float radial = 1.0f - (MathHelper.sqrt(tDistSq) / 1.07f);
                        float trPush = remain * radial * h * pushMult * 1.35f;
                        float sideSign = ((tx * -node.dirZ + tz * node.dirX) >= 0.0f) ? 1.0f : -1.0f;
                        tipX += (-node.dirZ * sideSign * 0.78f + node.dirX * 0.45f) * trPush;
                        tipZ += (node.dirX * sideSign * 0.78f + node.dirZ * 0.45f) * trPush;
                        h *= Math.max(0.12f, 1.0f - trPush * 0.65f);
                    }
                }
            }

            if (256.0f > distSq) {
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
                buf = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
            }
            float rx = wx - camX;
            float ry = wy - camY;
            float rz = wz - camZ;

            float farWiden = 1.0f + Math.min(0.65f, distSq * 0.00035f);
            float halfW = baseW * 0.52f * farWiden;
            float sX = -sinA * halfW;
            float sZ = cosA * halfW;

            float bendSq = tipX * tipX + tipZ * tipZ;
            float droop = Math.min(h * 0.45f, bendSq * 0.32f);

            float r0 = B_R0[i];
            float g0 = B_G0[i];
            float b0 = B_B0[i];
            float rTop = B_RTOP[i];
            float gTop = B_GTOP[i];
            float bTop = B_BTOP[i];

            if (distSq > 144.0f && !isRibbon) {
                buf.vertex(baseMatrix, rx - sX, ry, rz - sZ).color(r0, g0, b0, 1.0f);
                buf.vertex(baseMatrix, rx + sX, ry, rz + sZ).color(r0, g0, b0, 1.0f);
                buf.vertex(baseMatrix, rx + tipX + sX * 0.15f, ry + h - droop, rz + tipZ + sZ * 0.15f).color(rTop, gTop, bTop, 1.0f);
                buf.vertex(baseMatrix, rx + tipX - sX * 0.15f, ry + h - droop, rz + tipZ - sZ * 0.15f).color(rTop, gTop, bTop, 1.0f);
            } else {
                float x1 = rx + tipX * 0.12f;
                float y1 = ry + h * 0.33f - droop * 0.10f;
                float z1 = rz + tipZ * 0.12f;

                float x2 = rx + tipX * 0.48f;
                float y2 = ry + h * 0.66f - droop * 0.42f;
                float z2 = rz + tipZ * 0.48f;

                float x3 = rx + tipX;
                float y3 = ry + h - droop;
                float z3 = rz + tipZ;

                float bw1 = isRibbon ? 1.0f : 0.68f;
                float bw2 = isRibbon ? 1.0f : 0.34f;
                float bw3 = isRibbon ? 1.0f : 0.04f;

                float c1R = MathHelper.lerp(0.33f, r0, rTop);
                float c1G = MathHelper.lerp(0.33f, g0, gTop);
                float c1B = MathHelper.lerp(0.33f, b0, bTop);

                float c2R = MathHelper.lerp(0.68f, r0, rTop);
                float c2G = MathHelper.lerp(0.68f, g0, gTop);
                float c2B = MathHelper.lerp(0.68f, b0, bTop);

                if (isRibbon) {
                    int pat = B_PAT[i];
                    float m1 = (pat == 0) ? 0.90f : ((pat == 1) ? 1.08f : 0.94f);
                    float m2 = (pat == 0) ? 1.12f : ((pat == 1) ? 0.88f : 1.14f);
                    float m3 = (pat == 0) ? 0.96f : ((pat == 1) ? 1.15f : 0.92f);
                    c1R = MathHelper.clamp(c1R * m1, 0.0f, 1.0f); c1G = MathHelper.clamp(c1G * m1, 0.0f, 1.0f); c1B = MathHelper.clamp(c1B * m1, 0.0f, 1.0f);
                    c2R = MathHelper.clamp(c2R * m2, 0.0f, 1.0f); c2G = MathHelper.clamp(c2G * m2, 0.0f, 1.0f); c2B = MathHelper.clamp(c2B * m2, 0.0f, 1.0f);
                    rTop = MathHelper.clamp(rTop * m3, 0.0f, 1.0f); gTop = MathHelper.clamp(gTop * m3, 0.0f, 1.0f); bTop = MathHelper.clamp(bTop * m3, 0.0f, 1.0f);
                }

                buf.vertex(baseMatrix, rx - sX, ry, rz - sZ).color(r0, g0, b0, 1.0f);
                buf.vertex(baseMatrix, rx + sX, ry, rz + sZ).color(r0, g0, b0, 1.0f);
                buf.vertex(baseMatrix, x1 + sX * bw1, y1, z1 + sZ * bw1).color(c1R, c1G, c1B, 1.0f);
                buf.vertex(baseMatrix, x1 - sX * bw1, y1, z1 - sZ * bw1).color(c1R, c1G, c1B, 1.0f);

                buf.vertex(baseMatrix, x1 - sX * bw1, y1, z1 - sZ * bw1).color(c1R, c1G, c1B, 1.0f);
                buf.vertex(baseMatrix, x1 + sX * bw1, y1, z1 + sZ * bw1).color(c1R, c1G, c1B, 1.0f);
                buf.vertex(baseMatrix, x2 + sX * bw2, y2, z2 + sZ * bw2).color(c2R, c2G, c2B, 1.0f);
                buf.vertex(baseMatrix, x2 - sX * bw2, y2, z2 - sZ * bw2).color(c2R, c2G, c2B, 1.0f);

                buf.vertex(baseMatrix, x2 - sX * bw2, y2, z2 - sZ * bw2).color(c2R, c2G, c2B, 1.0f);
                buf.vertex(baseMatrix, x2 + sX * bw2, y2, z2 + sZ * bw2).color(c2R, c2G, c2B, 1.0f);
                buf.vertex(baseMatrix, x3 + sX * bw3, y3, z3 + sZ * bw3).color(rTop, gTop, bTop, 1.0f);
                buf.vertex(baseMatrix, x3 - sX * bw3, y3, z3 - sZ * bw3).color(rTop, gTop, bTop, 1.0f);
            }
        }

        if (buf != null) {
            BuiltBuffer built = buf.endNullable();
            if (built != null) {
                BufferRenderer.drawWithGlobalProgram(built);
            }
            RenderSystem.enableCull();
        }
    }
}
