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

    private static final List<SurfaceData> CACHED_SURFACE = new ArrayList<>();
    private static int cacheTickCounter = 0;
    private static float smoothedTime = 0.0f;
    private static final float PHI1 = 0.75487766f;
    private static final float PHI2 = 0.56984029f;


    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.world == null || client.player == null) return;
            DenseGrassConfig cfg = DenseGrassConfig.get();
            if (!cfg.enabled) {
                CACHED_SURFACE.clear();
                return;
            }
            cacheTickCounter++;
            if (cacheTickCounter >= 10) {
                cacheTickCounter = 0;
                rebuildSurfaceCache(client, cfg);
            }
        });

        WorldRenderEvents.AFTER_ENTITIES.register(this::renderDenseGrass);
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

        float a = hash2D(ix, iz);
        float b = hash2D(ix + 1, iz);
        float c = hash2D(ix, iz + 1);
        float d = hash2D(ix + 1, iz + 1);

        return MathHelper.lerp(uz, MathHelper.lerp(ux, a, b), MathHelper.lerp(ux, c, d));
    }

    private static float sampleClumpField(float wx, float wz, float scale) {
        float macro = valueNoise(wx * scale * 0.45f, wz * scale * 0.45f);
        float micro = valueNoise(wx * scale * 1.65f + 11.3f, wz * scale * 1.65f + 7.9f);
        return macro * 0.68f + micro * 0.32f;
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

        Vec3d cam = context.camera().getPos();
        Matrix4f matrix = context.matrixStack().peek().getPositionMatrix();
        float maxDist = cfg.renderChunks * 16.0f;
        float maxDistSq = maxDist * maxDist;
        float meltStart = maxDist * 0.70f;
        float meltRange = maxDist - meltStart;

        smoothedTime += context.tickCounter().getTickDelta(true) * 0.05f * cfg.windSpeed;
        float windAngle = MathHelper.sin(smoothedTime * 0.22f) * 0.75f + 0.50f;
        float dirX = MathHelper.cos(windAngle);
        float dirZ = MathHelper.sin(windAngle);

        List<Entity> nearbyEntities = client.world.getOtherEntities(null,
            new Box(cam.x - 16, cam.y - 8, cam.z - 16, cam.x + 16, cam.y + 8, cam.z + 16));

        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.disableBlend();
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);

        BufferBuilder buffer = Tessellator.getInstance().begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_COLOR);
        boolean hasVertices = false;


        float styleHMult = 1.0f;
        float styleWMult = 1.0f;
        float styleLeanMult = 1.0f;
        float styleWindMult = 1.0f;
        if (cfg.grassStyle == DenseGrassConfig.GrassStyle.SILK) {
            styleHMult = 1.25f; styleWMult = 0.80f; styleLeanMult = 1.20f; styleWindMult = 1.35f;
        } else if (cfg.grassStyle == DenseGrassConfig.GrassStyle.WILD) {
            styleHMult = 1.15f; styleWMult = 1.05f; styleLeanMult = 1.65f; styleWindMult = 1.10f;
        } else if (cfg.grassStyle == DenseGrassConfig.GrassStyle.SHORT) {
            styleHMult = 0.58f; styleWMult = 1.15f; styleLeanMult = 0.65f; styleWindMult = 0.65f;
        }

        for (int i = 0; i != CACHED_SURFACE.size(); i++) {
            SurfaceData surf = CACHED_SURFACE.get(i);
            float dx = (surf.x + 0.5f) - (float) cam.x;
            float dz = (surf.z + 0.5f) - (float) cam.z;
            float distSq = dx * dx + dz * dz;
            if (distSq > maxDistSq) continue;

            float dist = MathHelper.sqrt(distSq);
            float horizonFactor = 1.0f;
            if (dist > meltStart && meltRange > 0.001f) {
                float t = (dist - meltStart) / meltRange;
                horizonFactor = MathHelper.clamp(1.0f - (t * t * (3.0f - 2.0f * t)), 0.0f, 1.0f);
            }
            if (horizonFactor == 0.0f) continue;

            int count = Math.max(1, (int) (cfg.density * horizonFactor));
            boolean isFarLOD = dist > (maxDist * 0.45f);
            int seedBase = (surf.x * 73856093) ^ (surf.z * 19349663);
            float baseU = ((seedBase >>> 16) & 0xFFFF) / 65535.0f;
            float baseV = (seedBase & 0xFFFF) / 65535.0f;

            for (int b = 0; b != count; b++) {
                float u = (baseU + b * PHI1) % 1.0f;
                float v = (baseV + b * PHI2) % 1.0f;

                float wx = (surf.x - 0.50f) + (u * 2.0f);
                float wz = (surf.z - 0.50f) + (v * 2.0f);
                float wy = surf.y + 1.0f;

                float clumpVal = sampleClumpField(wx, wz, cfg.clumpScale);
                float patchFactor = 1.0f + ((clumpVal - 0.5f) * 2.0f * (cfg.clumpStrength / 100.0f));
                float bladeHash = hash2D((int) (wx * 31.0f + b), (int) (wz * 31.0f - b));
                float fineFactor = 1.0f + ((bladeHash - 0.5f) * 2.0f * (cfg.heightVariation / 100.0f));

                float height = cfg.bladeHeight * styleHMult * Math.max(0.18f, patchFactor * fineFactor) * horizonFactor;
                if (0.04f > height) continue;

                float angle = bladeHash * 6.283185f;
                float leanMag = (cfg.randomLean / 100.0f) * styleLeanMult * 0.38f * height;
                float leanX = MathHelper.cos(angle) * leanMag;
                float leanZ = MathHelper.sin(angle) * leanMag;

                float wavePhase = (wx * dirX + wz * dirZ) * 0.32f - smoothedTime * 2.3f;
                float primarySwell = MathHelper.sin(wavePhase) * 0.5f + 0.5f;
                float ripple = MathHelper.sin(wavePhase * 2.1f + clumpVal * 4.0f) * 0.18f;
                float swayAmount = (primarySwell * 0.72f + ripple) * cfg.windStrength * styleWindMult * height;

                float bendX = leanX + dirX * swayAmount;
                float bendZ = leanZ + dirZ * swayAmount;

                for (int e = 0; e != nearbyEntities.size(); e++) {
                    Entity ent = nearbyEntities.get(e);
                    float ex = wx - (float) ent.getX();
                    float ez = wz - (float) ent.getZ();
                    float ey = Math.abs(wy - (float) ent.getY());
                    float eDistSq = ex * ex + ez * ez;
                    if (1.2f > ey && 0.90f > eDistSq && eDistSq > 0.0001f) {
                        float eDist = MathHelper.sqrt(eDistSq);
                        float push = (1.0f - (eDist / 0.95f)) * height * (cfg.entityPush / 100.0f);
                        bendX += (ex / eDist) * push;
                        bendZ += (ez / eDist) * push;
                        height *= Math.max(0.25f, 1.0f - push * 0.45f);
                    }
                }


                float rx = (float) (wx - cam.x);
                float ry = (float) (wy - cam.y);
                float rz = (float) (wz - cam.z);

                float halfW = cfg.bladeWidth * styleWMult * 0.5f * (isFarLOD ? 1.35f : 1.0f);
                float sideX = -MathHelper.sin(angle) * halfW;
                float sideZ = MathHelper.cos(angle) * halfW;

                float vib = (cfg.vibrancy / 100.0f) * (clumpVal - 0.45f);
                float rCol = MathHelper.clamp(surf.r + vib * 0.35f, 0.0f, 1.0f);
                float gCol = MathHelper.clamp(surf.g + vib * 0.45f, 0.0f, 1.0f);
                float bCol = MathHelper.clamp(surf.b - vib * 0.15f, 0.0f, 1.0f);

                float rootMult = 1.0f - (cfg.rootShadow / 100.0f);
                float rBase = rCol * rootMult;
                float gBase = gCol * rootMult;
                float bBase = bCol * rootMult;

                float gold = (cfg.goldenTip / 100.0f) * (0.65f + clumpVal * 0.35f);
                float rTip = MathHelper.clamp(rCol * (1.0f + gold * 0.32f) + gold * 0.14f, 0.0f, 1.0f);
                float gTip = MathHelper.clamp(gCol * (1.0f + gold * 0.28f) + gold * 0.11f, 0.0f, 1.0f);
                float bTip = MathHelper.clamp(bCol * 0.94f, 0.0f, 1.0f);

                hasVertices = true;
                if (isFarLOD) {
                    buffer.vertex(matrix, rx - sideX, ry, rz - sideZ).color(rBase, gBase, bBase, 1.0f);
                    buffer.vertex(matrix, rx + sideX, ry, rz + sideZ).color(rBase, gBase, bBase, 1.0f);
                    buffer.vertex(matrix, rx + bendX, ry + height, rz + bendZ).color(rTip, gTip, bTip, 1.0f);
                } else {
                    float midY = ry + height * 0.52f;
                    float midX = rx + bendX * 0.30f;
                    float midZ = rz + bendZ * 0.30f;
                    float mSideX = sideX * 0.52f;
                    float mSideZ = sideZ * 0.52f;

                    float rMid = MathHelper.lerp(0.50f, rBase, rTip);
                    float gMid = MathHelper.lerp(0.50f, gBase, gTip);
                    float bMid = MathHelper.lerp(0.50f, bBase, bTip);

                    buffer.vertex(matrix, rx - sideX, ry, rz - sideZ).color(rBase, gBase, bBase, 1.0f);
                    buffer.vertex(matrix, rx + sideX, ry, rz + sideZ).color(rBase, gBase, bBase, 1.0f);
                    buffer.vertex(matrix, midX + mSideX, midY, midZ + mSideZ).color(rMid, gMid, bMid, 1.0f);

                    buffer.vertex(matrix, rx - sideX, ry, rz - sideZ).color(rBase, gBase, bBase, 1.0f);
                    buffer.vertex(matrix, midX + mSideX, midY, midZ + mSideZ).color(rMid, gMid, bMid, 1.0f);
                    buffer.vertex(matrix, midX - mSideX, midY, midZ - mSideZ).color(rMid, gMid, bMid, 1.0f);

                    buffer.vertex(matrix, midX - mSideX, midY, midZ - mSideZ).color(rMid, gMid, bMid, 1.0f);
                    buffer.vertex(matrix, midX + mSideX, midY, midZ + mSideZ).color(rMid, gMid, bMid, 1.0f);
                    buffer.vertex(matrix, rx + bendX, ry + height, rz + bendZ).color(rTip, gTip, bTip, 1.0f);
                }
            }
        }

        if (hasVertices) {
            BufferRenderer.drawWithGlobalProgram(buffer.end());
        } else {
            buffer.end();
        }
        RenderSystem.enableCull();
    }
}


