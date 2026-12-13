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
        float windAngle = MathHelper.sin(smoothedTime * 0.25f) * 0.65f + 0.45f;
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
            long seedBase = (surf.x * 3129871L) ^ (surf.z * 116129781L);
            for (int b = 0; b != count; b++) {
                float h1 = (((seedBase + b * 1013904223L) & 0xFFFF) / 65535.0f + b * PHI1) % 1.0f;
                float h2 = (((seedBase + b * 1664525L) & 0xFFFF) / 65535.0f + b * PHI2) % 1.0f;

                float wx = (surf.x - 0.50f) + (h1 * 2.0f);
                float wz = (surf.z - 0.50f) + (h2 * 2.0f);
                float wy = surf.y + 1.0f;

                float varFactor = 1.0f + (((h1 - 0.5f) * 2.0f) * (cfg.heightVariation / 100.0f));
                float height = cfg.bladeHeight * varFactor * horizonFactor;
                if (0.04f > height) continue;

                float wavePhase = (wx * dirX + wz * dirZ) * 0.35f - smoothedTime * 2.4f;
                float primaryWave = MathHelper.sin(wavePhase) * 0.5f + 0.5f;
                float gust = MathHelper.sin(wavePhase * 0.4f + h1 * 3.14f) * 0.25f;
                float swayAmount = (primaryWave * 0.65f + gust) * cfg.windStrength * height;

                float bendX = dirX * swayAmount;
                float bendZ = dirZ * swayAmount;

                for (int e = 0; e != nearbyEntities.size(); e++) {
                    Entity ent = nearbyEntities.get(e);
                    float ex = wx - (float) ent.getX();
                    float ez = wz - (float) ent.getZ();
                    float ey = Math.abs(wy - (float) ent.getY());
                    float eDistSq = ex * ex + ez * ez;
                    if (1.2f > ey && 0.85f > eDistSq && eDistSq > 0.0001f) {
                        float push = (1.0f - (MathHelper.sqrt(eDistSq) / 0.92f)) * height * 0.85f;
                        float invDist = 1.0f / MathHelper.sqrt(eDistSq);
                        bendX += ex * invDist * push;
                        bendZ += ez * invDist * push;
                        height *= (1.0f - push * 0.45f);
                    }
                }
                float rx = (float) (wx - cam.x);
                float ry = (float) (wy - cam.y);
                float rz = (float) (wz - cam.z);

                float halfW = cfg.bladeWidth * 0.5f * (isFarLOD ? 1.35f : 1.0f);
                float angle = h2 * 6.283185f;
                float sideX = MathHelper.cos(angle) * halfW;
                float sideZ = MathHelper.sin(angle) * halfW;

                float rBase = surf.r * 0.78f;
                float gBase = surf.g * 0.78f;
                float bBase = surf.b * 0.78f;

                float tipMult = 1.0f + (cfg.goldenTip / 100.0f) * 0.35f;
                float rTip = MathHelper.clamp(surf.r * tipMult + (cfg.goldenTip / 100.0f) * 0.14f, 0.0f, 1.0f);
                float gTip = MathHelper.clamp(surf.g * tipMult + (cfg.goldenTip / 100.0f) * 0.10f, 0.0f, 1.0f);
                float bTip = MathHelper.clamp(surf.b * 0.95f, 0.0f, 1.0f);

                hasVertices = true;
                if (isFarLOD) {
                    buffer.vertex(matrix, rx - sideX, ry, rz - sideZ).color(rBase, gBase, bBase, 1.0f);
                    buffer.vertex(matrix, rx + sideX, ry, rz + sideZ).color(rBase, gBase, bBase, 1.0f);
                    buffer.vertex(matrix, rx + bendX, ry + height, rz + bendZ).color(rTip, gTip, bTip, 1.0f);
                } else {
                    float midY = ry + height * 0.55f;
                    float midX = rx + bendX * 0.35f;
                    float midZ = rz + bendZ * 0.35f;
                    float mSideX = sideX * 0.55f;
                    float mSideZ = sideZ * 0.55f;

                    float rMid = MathHelper.lerp(0.55f, rBase, rTip);
                    float gMid = MathHelper.lerp(0.55f, gBase, gTip);
                    float bMid = MathHelper.lerp(0.55f, bBase, bTip);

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
