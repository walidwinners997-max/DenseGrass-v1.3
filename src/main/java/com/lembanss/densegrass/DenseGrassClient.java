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
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.entity.Entity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;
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

    private static class LeafParticle {
        float x, y, z, vx, vy, vz, rot, rotSpeed, scale;
        float r, g, b;
        int age, maxAge;
    }

    private static Identifier LEAF_TEX_ID = null;
    private static final List<SurfaceData> CACHED_SURFACE = new ArrayList<>();
    private static final List<TrailNode> TRAIL_NODES = new ArrayList<>();
    private static final List<LeafParticle> LEAF_PARTICLES = new ArrayList<>();
    private static int cacheTickCounter = 0;
    private static double fluidTime = 14.2;
    private static long lastNanoTime = 0L;
    private static double lastPlayerX = 0.0, lastPlayerZ = 0.0;
    private static float snowFrost = 0.0f;
    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.world == null || client.player == null) return;
            DenseGrassConfig cfg = DenseGrassConfig.get();
            if (!cfg.enabled) {
                CACHED_SURFACE.clear();
                TRAIL_NODES.clear();
                LEAF_PARTICLES.clear();
                return;
            }
            cacheTickCounter++;
            if (cacheTickCounter >= 12) {
                cacheTickCounter = 0;
                rebuildSurfaceCache(client, cfg);
            }
            updateTrails(client, cfg);
            updateWeatherAndParticles(client, cfg);
        });

        WorldRenderEvents.AFTER_ENTITIES.register(this::renderDenseGrass);
    }

    private static void ensureLeafTexture(MinecraftClient client) {
        if (LEAF_TEX_ID != null) return;
        NativeImage img = new NativeImage(16, 16, true);
        for (int y = 0; y != 16; y++) {
            float fy = y / 15.0f;
            float centerX = 7.5f + MathHelper.sin(fy * 3.14159f) * 2.5f;
            float halfW = (1.0f - Math.abs(fy - 0.45f) * 1.4f) * 3.2f;
            for (int x = 0; x != 16; x++) {
                float dx = Math.abs(x - centerX);
                if (halfW > dx) {
                    int shade = (int) (220 + (1.0f - (dx / Math.max(0.5f, halfW))) * 35);
                    int abgr = (255 << 24) | (shade << 16) | (shade << 8) | shade;
                    img.setColor(x, y, abgr);
                } else {
                    img.setColor(x, y, 0);
                }
            }
        }
        NativeImageBackedTexture tex = new NativeImageBackedTexture(img);
        LEAF_TEX_ID = client.getTextureManager().registerDynamicTexture("densegrass_leaf", tex);
    }

    private void updateWeatherAndParticles(MinecraftClient client, DenseGrassConfig cfg) {
        BlockPos pPos = client.player.getBlockPos();
        boolean isSnowing = cfg.weatherEffects && client.world.isRaining() && client.world.getBiome(pPos).value().isCold(pPos);
        snowFrost = isSnowing ? Math.min(1.0f, snowFrost + 0.0018f) : Math.max(0.0f, snowFrost - 0.0025f);

        for (int i = LEAF_PARTICLES.size() - 1; i != -1; i--) {
            LeafParticle p = LEAF_PARTICLES.get(i);
            p.age++;
            if (p.age >= p.maxAge) {
                LEAF_PARTICLES.remove(i);
                continue;
            }
            p.x += p.vx;
            p.y += p.vy + MathHelper.sin(p.age * 0.25f) * 0.008f;
            p.z += p.vz;
            p.vy -= 0.0012f;
            p.rot += p.rotSpeed;
        }

        if (!cfg.windParticles || cfg.particleRate == 0 || CACHED_SURFACE.isEmpty() || LEAF_PARTICLES.size() >= 25) return;

        float spawnChance = (cfg.particleRate / 1000.0f) * (client.world.isRaining() ? 1.5f : 0.65f);
        if (client.world.random.nextFloat() > spawnChance) return;

        SurfaceData surf = CACHED_SURFACE.get(client.world.random.nextInt(CACHED_SURFACE.size()));
        double dSq = (surf.x - client.player.getX()) * (surf.x - client.player.getX()) + (surf.z - client.player.getZ()) * (surf.z - client.player.getZ());
        if (dSq > 280.0) return;

        float t = (float) fluidTime;
        float wAngle = 0.55f + MathHelper.sin(t * 0.11f) * 0.32f + MathHelper.cos(t * 0.043f) * 0.24f;
        LeafParticle lp = new LeafParticle();
        lp.x = surf.x + client.world.random.nextFloat();
        lp.y = surf.y + 1.25f + client.world.random.nextFloat() * 0.35f;
        lp.z = surf.z + client.world.random.nextFloat();
        float spd = 0.045f + (cfg.windStrength / 1000.0f) * 0.075f;
        lp.vx = MathHelper.cos(wAngle) * spd;
        lp.vz = MathHelper.sin(wAngle) * spd;
        lp.vy = 0.012f + client.world.random.nextFloat() * 0.015f;
        lp.rot = client.world.random.nextFloat() * 6.28f;
        lp.rotSpeed = (client.world.random.nextFloat() - 0.5f) * 0.18f;
        lp.scale = 0.08f + client.world.random.nextFloat() * 0.04f;
        lp.r = MathHelper.lerp(snowFrost * 0.85f, surf.r, 0.96f);
        lp.g = MathHelper.lerp(snowFrost * 0.85f, surf.g, 0.98f);
        lp.b = MathHelper.lerp(snowFrost * 0.85f, surf.b, 1.00f);
        lp.age = 0;
        lp.maxAge = 50 + client.world.random.nextInt(30);
        LEAF_PARTICLES.add(lp);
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
            if (TRAIL_NODES.size() > 110) {
                TRAIL_NODES.remove(0);
            }
        }
    }

    private static float hash2D(int x, int z) {
        int n = x * 374761393 + z * 668265263;
        n = (n ^ (n >> 13)) * 1274126177;
        return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0f;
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
                        BlockState above = client.world.getBlockState(mPos);
                        if (above.isAir() && above.getFluidState().isEmpty()) {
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
        if (!cfg.enabled || client.world == null || client.player == null) return;

        boolean isRaining = cfg.weatherEffects && client.world.isRaining();
        float rainMult = isRaining ? 1.45f : 1.0f;

        long nowNano = System.nanoTime();
        if (lastNanoTime != 0L && cfg.windSpeed > 0) {
            double dt = Math.min(0.05, (nowNano - lastNanoTime) / 1_000_000_000.0);
            fluidTime += dt * (cfg.windSpeed / 100.0) * rainMult;
        }
        lastNanoTime = nowNano;

        float t = (float) fluidTime;
        Vec3d cam = context.camera().getPos();
        Vector3f lookDir = context.camera().getHorizontalPlane();
        Matrix4f matrix = context.matrixStack().peek().getPositionMatrix();

        float maxDist = cfg.renderChunks * 16.0f;
        float maxDistSq = maxDist * maxDist;
        float meltStart = maxDist * 0.65f;
        float meltRange = maxDist - meltStart;
        int totalBlocks = CACHED_SURFACE.size();

        List<Entity> nearbyEntities = cfg.physicalEnabled ? client.world.getOtherEntities(null,
            new Box(cam.x - 14, cam.y - 6, cam.z - 14, cam.x + 14, cam.y + 6, cam.z + 14)) : List.of();
        long nowMs = System.currentTimeMillis();

        float skyAngle = client.world.getSkyAngle(1.0f);
        float goldenHour = cfg.weatherEffects ? MathHelper.clamp(1.0f - Math.abs(MathHelper.cos(skyAngle * 6.283185f)) * 2.5f, 0.0f, 1.0f) : 0.0f;

        BufferBuilder buffer = null;

        boolean isRibbon = (cfg.grassType == DenseGrassConfig.GrassType.BANDED_RIBBON);
        boolean isWild = (cfg.grassType == DenseGrassConfig.GrassType.WILD_MEADOW);

        float typeH = isWild ? 1.28f : 1.05f;
        float typeW = isRibbon ? 1.15f : 0.95f;
        float baseH = (cfg.bladeHeight / 85.0f) * typeH;
        float baseW = (cfg.bladeWidth / 1050.0f) * typeW;
        float hVar = (cfg.heightVariation / 1000.0f) * 1.15f;
        float patchStr = (cfg.patchContrast / 1000.0f) * 0.85f;
        float windStr = (cfg.windStrength / 600.0f) * rainMult;
        float wavePatchiness = 0.25f + (cfg.waveScale / 1000.0f) * 1.10f;
        float tipSwayStr = (cfg.tipSway / 1000.0f) * 0.24f;

        float baseWindAngle = 0.55f + MathHelper.sin(t * 0.11f) * 0.34f + MathHelper.cos(t * 0.043f) * 0.26f;
        float mainWindX = MathHelper.cos(baseWindAngle);
        float mainWindZ = MathHelper.sin(baseWindAngle);

        float vibrance = (cfg.greenVibrance / 1000.0f) * 0.65f;
        float sunBoost = (cfg.sunHighlight / 1000.0f) * 0.58f;
        float contrastStr = 0.12f + (cfg.bladeShadowContrast / 1000.0f) * 0.42f;
        float warmStr = (cfg.warmTipTint / 1000.0f) * 0.22f + goldenHour * 0.18f;
        float tone = cfg.tipColorTone / 1000.0f;
        for (int i = 0; i != totalBlocks; i++) {
            SurfaceData surf = CACHED_SURFACE.get(i);
            float dx = (surf.x + 0.5f) - (float) cam.x;
            float dz = (surf.z + 0.5f) - (float) cam.z;
            float distSq = dx * dx + dz * dz;
            if (distSq > maxDistSq) continue;

            if (distSq > 16.0f && -3.5f > (dx * lookDir.x + dz * lookDir.z)) continue;

            float dist = MathHelper.sqrt(distSq);
            float horizonFactor = 1.0f;
            if (dist > meltStart && meltRange > 0.001f) {
                float ht = (dist - meltStart) / meltRange;
                horizonFactor = MathHelper.clamp(1.0f - (ht * ht * (3.0f - 2.0f * ht)), 0.0f, 1.0f);
            }
            if (0.01f > horizonFactor) continue;

            float rawDensity = cfg.density * horizonFactor;
            if (dist > 28.0f) {
                rawDensity = Math.min(rawDensity, 10.0f * horizonFactor);
            } else if (dist > 15.0f) {
                rawDensity = Math.min(rawDensity, Math.max(14.0f, cfg.density * 0.38f));
            }
            int count = Math.max(1, Math.min(180, (int) rawDensity));

            float bx = surf.x + 0.5f;
            float bz = surf.z + 0.5f;

            boolean blockNearEntity = false;
            if (cfg.physicalEnabled && 16.0f > dist) {
                for (int e = 0; e != nearbyEntities.size(); e++) {
                    Entity ent = nearbyEntities.get(e);
                    float ex = bx - (float) ent.getX();
                    float ez = bz - (float) ent.getZ();
                    if (6.5f > (ex * ex + ez * ez)) {
                        blockNearEntity = true;
                        break;
                    }
                }
            }

            float baseR = MathHelper.clamp(surf.r * (1.0f - vibrance * 0.42f), 0.0f, 1.0f);
            float baseG = MathHelper.clamp(surf.g * (1.0f + vibrance * 0.35f) + vibrance * 0.05f, 0.0f, 1.0f);
            float baseB = MathHelper.clamp(surf.b * (1.0f - vibrance * 0.45f), 0.0f, 1.0f);

            for (int b = 0; b != count; b++) {
                float u = hash2D(surf.x * 197 + b * 53, surf.z * 233 - b * 29);
                float v = hash2D(surf.x * 251 - b * 37, surf.z * 179 + b * 61);

                float wx = bx + ((u - 0.5f) * 2.95f);
                float wz = bz + ((v - 0.5f) * 2.95f);
                float wy = surf.y + 1.0f;

                float bladeHash = hash2D((int) (wx * 53.0f + b * 11), (int) (wz * 53.0f - b * 13));

                float patchVal = (MathHelper.sin(wx * 0.14f + wz * 0.11f) + MathHelper.cos(wx * 0.09f - wz * 0.16f)) * 0.25f + 0.5f;
                float height = baseH * Math.max(0.22f, (1.0f + (patchVal - 0.5f) * patchStr) * (1.0f + (bladeHash - 0.5f) * hVar)) * horizonFactor;
                if (0.04f > height) continue;

                float angle = bladeHash * 6.283185f;
                float leanMag = (isWild ? 0.22f : 0.11f) * height;
                float leanX = MathHelper.cos(angle) * leanMag;
                float leanZ = MathHelper.sin(angle) * leanMag;

                float proj = wx * mainWindX + wz * mainWindZ;
                float cross = wx * mainWindZ - wz * mainWindX;
                float gust1 = MathHelper.sin(proj * 0.16f - t * 0.85f + MathHelper.cos(cross * 0.12f - t * 0.35f) * 1.4f);
                float gust2 = MathHelper.cos(cross * 0.21f - t * 0.62f + MathHelper.sin(proj * 0.13f - t * 0.41f) * 1.2f);
                float ripple = MathHelper.sin(proj * 0.38f - t * 2.05f + gust1 * 1.8f);

                float gustNorm = (gust1 * 0.55f + gust2 * 0.45f) * 0.5f + 0.5f;
                float localWindAngle = baseWindAngle + ((gust1 * 0.32f + gust2 * 0.22f) * wavePatchiness);
                float bDirX = MathHelper.cos(localWindAngle);
                float bDirZ = MathHelper.sin(localWindAngle);

                float localSurge = 0.34f + (gustNorm * 0.65f + (ripple * 0.5f + 0.5f) * 0.45f) * wavePatchiness;
                float sunWavePocket = MathHelper.clamp((gustNorm * 0.65f + (ripple * 0.5f + 0.5f) * 0.55f - 0.35f) * 2.0f, 0.0f, 1.4f);

                float pushMag = localSurge * windStr * height * 1.15f;
                float bendX = leanX + bDirX * pushMag;
                float bendZ = leanZ + bDirZ * pushMag;

                float dancePhase = t * (2.15f + bladeHash * 0.85f) + wx * 0.68f + wz * 0.59f + bladeHash * 6.28f;
                float danceAngle = localWindAngle + MathHelper.sin(dancePhase) * 1.38f;
                float danceAmp = tipSwayStr * (0.45f + localSurge) * windStr * height;
                float tipX = bendX + MathHelper.cos(danceAngle) * danceAmp;
                float tipZ = bendZ + MathHelper.sin(danceAngle) * danceAmp;
                if (cfg.physicalEnabled && 16.0f > dist) {
                    float pushMult = (cfg.entityPush / 1000.0f) * 1.35f;
                    if (blockNearEntity) {
                        for (int e = 0; e != nearbyEntities.size(); e++) {
                            Entity ent = nearbyEntities.get(e);
                            float ex = wx - (float) ent.getX();
                            float ez = wz - (float) ent.getZ();
                            float ey = Math.abs(wy - (float) ent.getY());
                            float eDistSq = ex * ex + ez * ez;
                            if (1.2f > ey && 0.90f > eDistSq && eDistSq > 0.0001f) {
                                float eDist = MathHelper.sqrt(eDistSq);
                                float push = (1.0f - (eDist / 0.95f)) * height * pushMult;
                                float px = (ex / eDist) * push;
                                float pz = (ez / eDist) * push;
                                bendX += px * 0.6f; bendZ += pz * 0.6f;
                                tipX += px; tipZ += pz;
                                height *= Math.max(0.22f, 1.0f - push * 0.48f);
                            }
                        }
                    }

                    long durMs = Math.max(100L, (long) (cfg.bendDurationSec * 1000.0f));
                    for (int tr = 0; tr != TRAIL_NODES.size(); tr++) {
                        TrailNode node = TRAIL_NODES.get(tr);
                        float tx = wx - node.x;
                        float tz = wz - node.z;
                        float ty = Math.abs(wy - node.y);
                        float tDistSq = tx * tx + tz * tz;
                        if (1.2f > ty && 0.65f > tDistSq) {
                            float ageRatio = 1.0f - MathHelper.clamp((float) (nowMs - node.timeMs) / (float) durMs, 0.0f, 1.0f);
                            float remain = ageRatio * ageRatio;
                            float radial = 1.0f - (MathHelper.sqrt(tDistSq) / 0.81f);
                            float trPush = remain * radial * height * pushMult * 0.95f;
                            bendX += node.dirX * trPush * 0.6f; bendZ += node.dirZ * trPush * 0.6f;
                            tipX += node.dirX * trPush; tipZ += node.dirZ * trPush;
                            height *= Math.max(0.20f, 1.0f - trPush * 0.52f);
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

                float halfW = baseW * 0.52f * (dist > 15.0f ? 1.35f : 1.0f);
                float sideX = -MathHelper.sin(angle) * halfW;
                float sideZ = MathHelper.cos(angle) * halfW;

                float sunFacing = (bDirX * MathHelper.cos(angle) + bDirZ * MathHelper.sin(angle));
                float bladeShade = MathHelper.clamp(1.0f + (sunFacing * contrastStr) + ((bladeHash - 0.5f) * contrastStr * 0.85f), 0.45f, 1.45f);

                float r0 = surf.r;
                float g0 = surf.g;
                float b0 = surf.b;

                float rPure = MathHelper.clamp((baseR * 0.92f + warmStr * 0.35f) * bladeShade, 0.0f, 1.0f);
                float gPure = MathHelper.clamp((baseG * 1.05f + warmStr * 0.22f) * bladeShade, 0.0f, 1.0f);
                float bPure = MathHelper.clamp((baseB * 0.88f) * bladeShade, 0.0f, 1.0f);

                float rDarkG = rPure * 0.24f;
                float gDarkG = Math.max(0.14f, gPure * 0.44f);
                float bDarkG = bPure * 0.20f;

                float rTop, gTop, bTop;
                if (0.25f > tone) {
                    float k = tone / 0.25f;
                    rTop = MathHelper.lerp(k, 0.02f, rDarkG);
                    gTop = MathHelper.lerp(k, 0.03f, gDarkG);
                    bTop = MathHelper.lerp(k, 0.02f, bDarkG);
                } else if (0.50f > tone) {
                    float k = (tone - 0.25f) / 0.25f;
                    rTop = MathHelper.lerp(k, rDarkG, rPure);
                    gTop = MathHelper.lerp(k, gDarkG, gPure);
                    bTop = MathHelper.lerp(k, bDarkG, bPure);
                } else if (0.75f > tone) {
                    float k = (tone - 0.50f) / 0.25f;
                    rTop = MathHelper.lerp(k, rPure, Math.min(1.0f, rPure * 1.15f + 0.06f));
                    gTop = MathHelper.lerp(k, gPure, Math.min(1.0f, gPure * 1.24f + 0.12f));
                    bTop = MathHelper.lerp(k, bPure, Math.min(1.0f, bPure * 1.08f + 0.04f));
                } else {
                    float k = (tone - 0.75f) / 0.25f;
                    rTop = MathHelper.lerp(k, Math.min(1.0f, rPure * 1.15f + 0.06f), 0.97f);
                    gTop = MathHelper.lerp(k, Math.min(1.0f, gPure * 1.24f + 0.12f), 0.99f);
                    bTop = MathHelper.lerp(k, Math.min(1.0f, bPure * 1.08f + 0.04f), 0.97f);
                }

                float glow = sunWavePocket * sunBoost * Math.max(0.3f, sunFacing + 0.7f);
                rTop = MathHelper.clamp(rTop + glow * 0.18f, 0.0f, 1.0f);
                gTop = MathHelper.clamp(gTop + glow * 0.44f, 0.0f, 1.0f);
                bTop = MathHelper.clamp(bTop + glow * 0.10f, 0.0f, 1.0f);

                if (snowFrost > 0.001f) {
                    rTop = MathHelper.lerp(snowFrost, rTop, 0.96f);
                    gTop = MathHelper.lerp(snowFrost, gTop, 0.98f);
                    bTop = MathHelper.lerp(snowFrost, bTop, 1.00f);
                }

                float rMid = MathHelper.lerp(0.18f, r0, rTop);
                float gMid = MathHelper.lerp(0.18f, g0, gTop);
                float bMid = MathHelper.lerp(0.18f, b0, bTop);

                float droop = Math.min(height * 0.38f, (tipX * tipX + tipZ * tipZ) * 0.35f * (isRaining ? 1.25f : 1.0f));

                float midX = rx + bendX * 0.22f;
                float midY = ry + height * 0.30f - droop * 0.12f;
                float midZ = rz + bendZ * 0.22f;
                float midW = isRibbon ? 0.88f : 0.70f;
                float mSX = sideX * midW;
                float mSZ = sideZ * midW;

                float topX = rx + tipX;
                float topY = ry + height - droop;
                float topZ = rz + tipZ;

                if (isRibbon) {
                    float tSX = sideX * 0.58f;
                    float tSZ = sideZ * 0.58f;
                    buffer.vertex(matrix, rx - sideX, ry, rz - sideZ).color(r0, g0, b0, 1.0f);
                    buffer.vertex(matrix, rx + sideX, ry, rz + sideZ).color(r0, g0, b0, 1.0f);
                    buffer.vertex(matrix, midX + mSX, midY, midZ + mSZ).color(r0, g0, b0, 1.0f);

                    buffer.vertex(matrix, rx - sideX, ry, rz - sideZ).color(r0, g0, b0, 1.0f);
                    buffer.vertex(matrix, midX + mSX, midY, midZ + mSZ).color(r0, g0, b0, 1.0f);
                    buffer.vertex(matrix, midX - mSX, midY, midZ - mSZ).color(r0, g0, b0, 1.0f);

                    float slant = ((bladeHash > 0.5f) ? 1.0f : -1.0f) * 0.035f * height;
                    buffer.vertex(matrix, midX - mSX, midY, midZ - mSZ).color(rMid, gMid, bMid, 1.0f);
                    buffer.vertex(matrix, midX + mSX, midY, midZ + mSZ).color(rMid, gMid, bMid, 1.0f);
                    buffer.vertex(matrix, topX + tSX, topY + slant, topZ + tSZ).color(rTop, gTop, bTop, 1.0f);

                    buffer.vertex(matrix, midX - mSX, midY, midZ - mSZ).color(rMid, gMid, bMid, 1.0f);
                    buffer.vertex(matrix, topX + tSX, topY + slant, topZ + tSZ).color(rTop, gTop, bTop, 1.0f);
                    buffer.vertex(matrix, topX - tSX, topY - slant, topZ - tSZ).color(rTop, gTop, bTop, 1.0f);
                } else {
                    buffer.vertex(matrix, rx - sideX, ry, rz - sideZ).color(r0, g0, b0, 1.0f);
                    buffer.vertex(matrix, rx + sideX, ry, rz + sideZ).color(r0, g0, b0, 1.0f);
                    buffer.vertex(matrix, midX + mSX, midY, midZ + mSZ).color(r0, g0, b0, 1.0f);

                    buffer.vertex(matrix, rx - sideX, ry, rz - sideZ).color(r0, g0, b0, 1.0f);
                    buffer.vertex(matrix, midX + mSX, midY, midZ + mSZ).color(r0, g0, b0, 1.0f);
                    buffer.vertex(matrix, midX - mSX, midY, midZ - mSZ).color(r0, g0, b0, 1.0f);

                    buffer.vertex(matrix, midX - mSX, midY, midZ - mSZ).color(rMid, gMid, bMid, 1.0f);
                    buffer.vertex(matrix, midX + mSX, midY, midZ + mSZ).color(rMid, gMid, bMid, 1.0f);
                    buffer.vertex(matrix, topX, topY, topZ).color(rTop, gTop, bTop, 1.0f);
                }
            }
        }

        if (buffer != null) {
            BufferRenderer.drawWithGlobalProgram(buffer.end());
            RenderSystem.enableCull();
        }

        if (!LEAF_PARTICLES.isEmpty()) {
            ensureLeafTexture(client);
            renderLeafParticles(matrix, cam, context);
        }
    }

    private void renderLeafParticles(Matrix4f matrix, Vec3d cam, WorldRenderContext context) {
        if (LEAF_TEX_ID == null) return;
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderTexture(0, LEAF_TEX_ID);
        RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);

BufferBuilder pBuf = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
float yaw = context.camera().getYaw() * 0.01745329f;
float rightX = MathHelper.cos(yaw);
float rightZ = MathHelper.sin(yaw);
for (int i = 0; i != LEAF_PARTICLES.size(); i++) {
LeafParticle p = LEAF_PARTICLES.get(i);
float rx = (float) (p.x - cam.x);
float ry = (float) (p.y - cam.y);
float rz = (float) (p.z - cam.z);
float c = MathHelper.cos(p.rot) * p.scale;
float s = MathHelper.sin(p.rot) * p.scale;
float ux = rightX * c;
float uz = rightZ * c;
float vy = p.scale;
float alpha = 1.0f - ((float) p.age / (float) p.maxAge);
pBuf.vertex(matrix, rx - ux, ry - vy + s, rz - uz).texture(0.0f, 1.0f).color(p.r, p.g, p.b, alpha);
pBuf.vertex(matrix, rx + ux, ry - vy - s, rz + uz).texture(1.0f, 1.0f).color(p.r, p.g, p.b, alpha);
pBuf.vertex(matrix, rx + ux, ry + vy - s, rz + uz).texture(1.0f, 0.0f).color(p.r, p.g, p.b, alpha);
pBuf.vertex(matrix, rx - ux, ry + vy + s, rz - uz).texture(0.0f, 0.0f).color(p.r, p.g, p.b, alpha);
}
BufferRenderer.drawWithGlobalProgram(pBuf.end());
RenderSystem.disableBlend();
RenderSystem.enableCull();
}
}
