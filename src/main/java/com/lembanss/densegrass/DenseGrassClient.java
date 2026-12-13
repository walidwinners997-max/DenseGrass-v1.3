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

    private static class SurfaceData {
        final int x, y, z;
        final float r, g, b;
        SurfaceData(int x, int y, int z, float r, float g, float b) {
            this.x = x; this.y = y; this.z = z;
            this.r = r; this.g = g; this.b = b;
        }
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

    private static final List<SurfaceData> CACHED_SURFACE = new ArrayList<>();
    private static final List<TrailNode> TRAIL_NODES = new ArrayList<>();
    private static int cacheTickCounter = 0;
    private static double fluidTime = 14.2;
    private static long lastNanoTime = 0L;
    private static double lastPlayerX = 0.0, lastPlayerZ = 0.0;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.world == null || client.player == null) return;
            DenseGrassConfig cfg = DenseGrassConfig.get();
            if (!cfg.enabled) {
                CACHED_SURFACE.clear();
                TRAIL_NODES.clear();
                return;
            }
            cacheTickCounter++;
            if (cacheTickCounter >= 10) {
                cacheTickCounter = 0;
                rebuildSurfaceCache(client, cfg);
            }
            updateTrails(client, cfg);
        });

        WorldRenderEvents.AFTER_ENTITIES.register(this::renderDenseGrass);
    }

    private void updateTrails(MinecraftClient client, DenseGrassConfig cfg) {
        long now = System.currentTimeMillis();
        long maxAgeMs = (long) (cfg.bendDurationSec * 1000.0f);
        for (int i = TRAIL_NODES.size() - 1; i != -1; i--) {
            if ((now - TRAIL_NODES.get(i).timeMs) > maxAgeMs) {
                TRAIL_NODES.remove(i);
            }
        }
        if (!cfg.physicalEnabled || client.player == null) return;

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
            if (TRAIL_NODES.size() > 140) {
                TRAIL_NODES.remove(0);
            }
        }
    }

    private static float hash2D(int x, int z) {
        int n = x * 374761393 + z * 668265263;
        n = (n ^ (n >> 13)) * 1274126177;
        return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0f;
    }

    private static float valueNoise(float x, float z) {
        int ix = MathHelper.floor(x);
        int iz = MathHelper.floor(z);
        float fx = x - ix;
        float fz = z - iz;
        float ux = fx * fx * (3.0f - 2.0f * fx);
        float uz = fz * fz * (3.0f - 2.0f * fz);
        return MathHelper.lerp(uz,
            MathHelper.lerp(ux, hash2D(ix, iz), hash2D(ix + 1, iz)),
            MathHelper.lerp(ux, hash2D(ix, iz + 1), hash2D(ix + 1, iz + 1)));
    }

    private static float sampleClumpField(float wx, float wz, float scale) {
        float macro = valueNoise(wx * scale * 0.42f, wz * scale * 0.42f);
        float micro = valueNoise(wx * scale * 1.75f + 13.7f, wz * scale * 1.75f + 9.2f);
        return macro * 0.65f + micro * 0.35f;
    }

    private void rebuildSurfaceCache(MinecraftClient client, DenseGrassConfig cfg) {
        CACHED_SURFACE.clear();
        BlockPos pPos = client.player.getBlockPos();
        int radius = cfg.renderChunks * 16;
        int minX = pPos.getX() - radius;
        int maxX = pPos.getX() + radius;
        int minZ = pPos.getZ() - radius;
        int maxZ = pPos.getZ() + radius;
        int minY = Math.max(client.world.getBottomY(), pPos.getY() - 12);
        int maxY = Math.min(client.world.getTopY() - 1, pPos.getY() + 12);
        BlockPos.Mutable mPos = new BlockPos.Mutable();

        for (int x = minX; x != maxX + 1; x++) {
            for (int z = minZ; z != maxZ + 1; z++) {
                for (int y = maxY; y != minY - 1; y--) {
                    mPos.set(x, y, z);
                    BlockState state = client.world.getBlockState(mPos);
                    if (state.isOf(Blocks.GRASS_BLOCK)) {
                        mPos.set(x, y + 1, z);
                        if (client.world.getBlockState(mPos).isAir()) {
                            mPos.set(x, y, z);
                            int color = BiomeColors.getGrassColor(client.world, mPos);
                            float r = ((color >> 16) & 255) / 255.0f;
                            float g = ((color >> 8) & 255) / 255.0f;
                            float b = (color & 255) / 255.0f;
                            CACHED_SURFACE.add(new SurfaceData(x, y, z, r, g, b));
                        }
                        break;
                    }
                }
            }
        }
    }

    private void renderDenseGrass(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        DenseGrassConfig cfg = DenseGrassConfig.get();
        if (!cfg.enabled || client.world == null || client.player == null || CACHED_SURFACE.isEmpty()) return;

        long nowNano = System.nanoTime();
        if (lastNanoTime != 0L && cfg.windSpeed > 0) {
            double dt = Math.min(0.05, (nowNano - lastNanoTime) / 1_000_000_000.0);
            fluidTime += dt * (cfg.windSpeed / 100.0);
        }
        lastNanoTime = nowNano;

        float t = (float) fluidTime;
        float windAngle = 0.62f + MathHelper.sin(t * 0.12f) * 0.28f;
        float dirX = MathHelper.cos(windAngle);
        float dirZ = MathHelper.sin(windAngle);
        float perpX = -dirZ;
        float perpZ = dirX;

        Vec3d cam = context.camera().getPos();
        Matrix4f matrix = context.matrixStack().peek().getPositionMatrix();
        float maxDist = cfg.renderChunks * 16.0f;
        float maxDistSq = maxDist * maxDist;
        float meltStart = maxDist * 0.65f;
        float meltRange = maxDist - meltStart;
        int totalBlocks = CACHED_SURFACE.size();

        List<Entity> nearbyEntities = cfg.physicalEnabled ? client.world.getOtherEntities(null,
            new Box(cam.x - 16, cam.y - 8, cam.z - 16, cam.x + 16, cam.y + 8, cam.z + 16)) : List.of();
        long nowMs = System.currentTimeMillis();

        BufferBuilder buffer = null;

        float styleH = 1.0f, styleW = 1.0f, styleLean = 1.0f, styleWind = 1.0f;
        if (cfg.grassStyle == DenseGrassConfig.GrassStyle.SILK) {
            styleH = 1.25f; styleW = 0.85f; styleLean = 1.25f; styleWind = 1.35f;
        } else if (cfg.grassStyle == DenseGrassConfig.GrassStyle.WILD) {
            styleH = 1.15f; styleW = 1.05f; styleLean = 1.75f; styleWind = 1.15f;
        } else if (cfg.grassStyle == DenseGrassConfig.GrassStyle.SHORT) {
            styleH = 0.55f; styleW = 1.15f; styleLean = 0.80f; styleWind = 0.70f;
        } else if (cfg.grassStyle == DenseGrassConfig.GrassStyle.VELVET) {
            styleH = 0.95f; styleW = 1.10f; styleLean = 1.10f; styleWind = 1.05f;
        }

        float baseH = (cfg.bladeHeight / 100.0f) * styleH;
        float baseW = (cfg.bladeWidth / 1200.0f) * styleW;
        float hVar = cfg.heightVariation / 1000.0f;
        float cScale = cfg.clumpScale / 1000.0f;
        float cStr = cfg.clumpStrength / 1000.0f;
        float leanStr = (cfg.randomLean / 1000.0f) * styleLean;
        float windStr = (cfg.windStrength / 1000.0f) * styleWind;
        float freq = 0.18f + (1.0f - (cfg.waveFluidity / 1000.0f)) * 0.22f;
        float turbStr = cfg.gustTurbulence / 1000.0f;

        for (int i = 0; i != totalBlocks; i++) {
            SurfaceData surf = CACHED_SURFACE.get(i);
            float dx = (surf.x + 0.5f) - (float) cam.x;
            float dz = (surf.z + 0.5f) - (float) cam.z;
            float distSq = dx * dx + dz * dz;
            if (distSq > maxDistSq) continue;

            float dist = MathHelper.sqrt(distSq);
            float horizonFactor = 1.0f;
            if (dist > meltStart && meltRange > 0.001f) {
                float ht = (dist - meltStart) / meltRange;
                horizonFactor = MathHelper.clamp(1.0f - (ht * ht * (3.0f - 2.0f * ht)), 0.0f, 1.0f);
            }
            if (0.01f > horizonFactor) continue;

            float rawDensity = cfg.density * horizonFactor;
            if (dist > 26.0f) {
                rawDensity = Math.min(rawDensity, 12.0f * horizonFactor);
            } else if (dist > 14.0f) {
                rawDensity = Math.min(rawDensity, Math.max(16.0f, cfg.density * 0.42f));
            }
            int count = Math.max(1, Math.min(180, (int) rawDensity));
            boolean isFarLOD = dist > 16.0f;

            float blockClump = sampleClumpField(surf.x + 0.5f, surf.z + 0.5f, cScale);

            for (int b = 0; b != count; b++) {
                float u = hash2D(surf.x * 197 + b * 53, surf.z * 233 - b * 29);
                float v = hash2D(surf.x * 251 - b * 37, surf.z * 179 + b * 61);

                float wx = (surf.x + 0.5f) + ((u - 0.5f) * 2.80f);
                float wz = (surf.z + 0.5f) + ((v - 0.5f) * 2.80f);
                float wy = surf.y + 1.0f;

                float bladeHash = hash2D((int) (wx * 47.0f + b * 11), (int) (wz * 47.0f - b * 13));
                float clumpVal = MathHelper.clamp(blockClump + (u - 0.5f) * 0.22f, 0.0f, 1.0f);
                float patchFactor = 1.0f + ((clumpVal - 0.5f) * 2.0f * cStr);
                float fineFactor = 1.0f + ((bladeHash - 0.5f) * 2.0f * hVar);

                float height = baseH * Math.max(0.18f, patchFactor * fineFactor) * horizonFactor;
                if (0.04f > height) continue;

                float angle = bladeHash * 6.283185f;
                float leanMag = (0.14f + leanStr * 0.35f) * height;
                float leanX = MathHelper.cos(angle) * leanMag;
                float leanZ = MathHelper.sin(angle) * leanMag;

                float projMain = wx * dirX + wz * dirZ;
                float projCross = wx * perpX + wz * perpZ;

                float swell = MathHelper.sin(projMain * freq - t * 2.4f) * 0.5f + 0.5f;
                float ripple = MathHelper.sin((projMain * 0.75f + projCross * 0.65f) * (freq * 1.45f) - t * 1.85f) * 0.5f + 0.5f;
                float flutter = MathHelper.sin(projMain * (freq * 2.6f) - t * 3.4f + (wx + wz) * 0.25f) * 0.18f * turbStr;

                float mainPush = (0.22f + swell * 0.58f + ripple * 0.28f + flutter) * windStr * height;
                float sideSway = (MathHelper.cos(projCross * (freq * 1.2f) - t * 1.7f) * 0.24f * (0.4f + turbStr)) * windStr * height;

                float bendX = leanX + dirX * mainPush + perpX * sideSway;
                float bendZ = leanZ + dirZ * mainPush + perpZ * sideSway;

                if (cfg.physicalEnabled) {
                    float pushMult = cfg.entityPush / 1000.0f;
                    for (int e = 0; e != nearbyEntities.size(); e++) {
                        Entity ent = nearbyEntities.get(e);
                        float ex = wx - (float) ent.getX();
                        float ez = wz - (float) ent.getZ();
                        float ey = Math.abs(wy - (float) ent.getY());
                        float eDistSq = ex * ex + ez * ez;
                        if (1.2f > ey && 0.90f > eDistSq && eDistSq > 0.0001f) {
                            float eDist = MathHelper.sqrt(eDistSq);
                            float push = (1.0f - (eDist / 0.95f)) * height * pushMult;
                            bendX += (ex / eDist) * push;
                            bendZ += (ez / eDist) * push;
                            height *= Math.max(0.22f, 1.0f - push * 0.50f);
                        }
                    }

                    long durMs = Math.max(100L, (long) (cfg.bendDurationSec * 1000.0f));
                    float smoothExp = 1.0f + (cfg.recoverySmoothness / 1000.0f) * 2.0f;
                    for (int tr = 0; tr != TRAIL_NODES.size(); tr++) {
                        TrailNode node = TRAIL_NODES.get(tr);
                        float tx = wx - node.x;
                        float tz = wz - node.z;
                        float ty = Math.abs(wy - node.y);
                        float tDistSq = tx * tx + tz * tz;
                        if (1.2f > ty && 0.65f > tDistSq) {
                            float ageRatio = MathHelper.clamp((float) (nowMs - node.timeMs) / (float) durMs, 0.0f, 1.0f);
                            float remain = (float) Math.pow(1.0f - ageRatio, smoothExp);
                            float radial = 1.0f - (MathHelper.sqrt(tDistSq) / 0.81f);
                            float trPush = remain * radial * height * pushMult * 0.95f;
                            bendX += node.dirX * trPush;
                            bendZ += node.dirZ * trPush;
                            height *= Math.max(0.20f, 1.0f - trPush * 0.55f);
                        }
                    }
                }

                if (buffer == null) {
                    RenderSystem.enableDepthTest();
                    RenderSystem.disableCull();
                    RenderSystem.disableBlend();
                    RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
                    RenderSystem.setShader(GameRenderer::getPositionColorProgram);
                    buffer = Tessellator.getInstance().begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_COLOR);
                }

                float rx = (float) (wx - cam.x);
                float ry = (float) (wy - cam.y);
                float rz = (float) (wz - cam.z);

                float halfW = baseW * 0.55f * (isFarLOD ? 1.35f : 1.0f);
                float sideX = -MathHelper.sin(angle) * halfW;
                float sideZ = MathHelper.cos(angle) * halfW;

                float shadeVar = 0.85f + (bladeHash * 0.30f);
                float rootDark = 0.65f - (cfg.rootShadow / 1000.0f) * 0.25f;
                float rBase = surf.r * rootDark * shadeVar;
                float gBase = surf.g * rootDark * shadeVar;
                float bBase = surf.b * rootDark * shadeVar;

                float rich = (cfg.greenSaturation / 1000.0f) * 0.35f;
                float rGreen = MathHelper.clamp(surf.r * (1.0f - rich * 0.35f) * shadeVar, 0.0f, 1.0f);
                float gGreen = MathHelper.clamp((surf.g * (1.0f + rich * 0.45f) + rich * 0.08f) * shadeVar, 0.0f, 1.0f);
                float bGreen = MathHelper.clamp(surf.b * (1.0f - rich * 0.35f) * shadeVar, 0.0f, 1.0f);

                float gold = (cfg.goldenTip / 1000.0f) * (0.60f + clumpVal * 0.40f);
                rGreen = MathHelper.clamp(rGreen + gold * 0.22f, 0.0f, 1.0f);
                gGreen = MathHelper.clamp(gGreen + gold * 0.16f, 0.0f, 1.0f);

                float sun = (cfg.sunlitTip - 500.0f) / 500.0f;
                float sunMult = 1.0f + sun * 0.48f;
                rGreen = MathHelper.clamp(rGreen * sunMult + Math.max(0.0f, sun) * 0.14f, 0.0f, 1.0f);
                gGreen = MathHelper.clamp(gGreen * sunMult + Math.max(0.0f, sun) * 0.16f, 0.0f, 1.0f);
                bGreen = MathHelper.clamp(bGreen * sunMult + Math.max(0.0f, sun) * 0.06f, 0.0f, 1.0f);

                float tone = cfg.tipColorTone / 1000.0f;
                float rTip, gTip, bTip;
                if (0.5f > tone) {
                    float k = tone * 2.0f;
                    rTip = MathHelper.lerp(k, 0.03f, rGreen);
                    gTip = MathHelper.lerp(k, 0.04f, gGreen);
                    bTip = MathHelper.lerp(k, 0.03f, bGreen);
                } else {
                    float k = (tone - 0.5f) * 2.0f;
                    rTip = MathHelper.lerp(k, rGreen, 0.96f);
                    gTip = MathHelper.lerp(k, gGreen, 0.98f);
                    bTip = MathHelper.lerp(k, bGreen, 0.96f);
                }

                if (isFarLOD) {
                    buffer.vertex(matrix, rx - sideX, ry, rz - sideZ).color(rBase, gBase, bBase, 1.0f);
                    buffer.vertex(matrix, rx + sideX, ry, rz + sideZ).color(rBase, gBase, bBase, 1.0f);
                    buffer.vertex(matrix, rx + bendX, ry + height, rz + bendZ).color(rTip, gTip, bTip, 1.0f);
                } else {
                    float arch = 0.42f + (cfg.curveArch / 1000.0f) * 0.20f;
                    float y1 = ry + height * 0.36f;
                    float x1 = rx + bendX * (arch * 0.55f);
                    float z1 = rz + bendZ * (arch * 0.55f);

                    float y2 = ry + height * 0.70f;
                    float x2 = rx + bendX * arch;
                    float z2 = rz + bendZ * arch;

                    float topTaper = (cfg.grassStyle == DenseGrassConfig.GrassStyle.RIBBON) ? 0.68f : (0.55f - (cfg.tipSharpness / 1000.0f) * 0.45f);
                    float s1X = sideX * 0.92f, s1Z = sideZ * 0.92f;
                    float s2X = sideX * 0.80f, s2Z = sideZ * 0.80f;
                    float s3X = sideX * topTaper, s3Z = sideZ * topTaper;

                    float rB1 = MathHelper.lerp(0.32f, rBase, rTip);
                    float gB1 = MathHelper.lerp(0.32f, gBase, gTip);
                    float bB1 = MathHelper.lerp(0.32f, bBase, bTip);

                    float rB2 = MathHelper.lerp(0.68f, rBase, rTip);
                    float gB2 = MathHelper.lerp(0.68f, gBase, gTip);
                    float bB2 = MathHelper.lerp(0.68f, bBase, bTip);

                    buffer.vertex(matrix, rx - sideX, ry, rz - sideZ).color(rBase, gBase, bBase, 1.0f);
                    buffer.vertex(matrix, rx + sideX, ry, rz + sideZ).color(rBase, gBase, bBase, 1.0f);
                    buffer.vertex(matrix, x1 + s1X, y1, z1 + s1Z).color(rB1, gB1, bB1, 1.0f);
                    buffer.vertex(matrix, rx - sideX, ry, rz - sideZ).color(rBase, gBase, bBase, 1.0f);
                    buffer.vertex(matrix, x1 + s1X, y1, z1 + s1Z).color(rB1, gB1, bB1, 1.0f);
                    buffer.vertex(matrix, x1 - s1X, y1, z1 - s1Z).color(rB1, gB1, bB1, 1.0f);

                    buffer.vertex(matrix, x1 - s1X, y1, z1 - s1Z).color(rB1, gB1, bB1, 1.0f);
                    buffer.vertex(matrix, x1 + s1X, y1, z1 + s1Z).color(rB1, gB1, bB1, 1.0f);
                    buffer.vertex(matrix, x2 + s2X, y2, z2 + s2Z).color(rB2, gB2, bB2, 1.0f);
                    buffer.vertex(matrix, x1 - s1X, y1, z1 - s1Z).color(rB1, gB1, bB1, 1.0f);
                    buffer.vertex(matrix, x2 + s2X, y2, z2 + s2Z).color(rB2, gB2, bB2, 1.0f);
                    buffer.vertex(matrix, x2 - s2X, y2, z2 - s2Z).color(rB2, gB2, bB2, 1.0f);

                    buffer.vertex(matrix, x2 - s2X, y2, z2 - s2Z).color(rB2, gB2, bB2, 1.0f);
                    buffer.vertex(matrix, x2 + s2X, y2, z2 + s2Z).color(rB2, gB2, bB2, 1.0f);
                    buffer.vertex(matrix, rx + bendX + s3X, ry + height, rz + bendZ + s3Z).color(rTip, gTip, bTip, 1.0f);
                    buffer.vertex(matrix, x2 - s2X, y2, z2 - s2Z).color(rB2, gB2, bB2, 1.0f);
                    buffer.vertex(matrix, rx + bendX + s3X, ry + height, rz + bendZ + s3Z).color(rTip, gTip, bTip, 1.0f);
                    buffer.vertex(matrix, rx + bendX - s3X, ry + height, rz + bendZ - s3Z).color(rTip, gTip, bTip, 1.0f);
                }
            }
        }

        if (buffer != null) {
            BufferRenderer.drawWithGlobalProgram(buffer.end());
            RenderSystem.enableCull();
        }
    }
}

