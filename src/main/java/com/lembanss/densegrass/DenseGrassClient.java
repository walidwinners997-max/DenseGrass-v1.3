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
            if (cacheTickCounter >= 10) {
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
        if (isSnowing) {
            snowFrost = Math.min(1.0f, snowFrost + 0.0018f);
        } else {
            snowFrost = Math.max(0.0f, snowFrost - 0.0025f);
        }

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

        if (!cfg.windParticles || cfg.particleRate == 0 || CACHED_SURFACE.isEmpty() || LEAF_PARTICLES.size() >= 35) return;

        float spawnChance = (cfg.particleRate / 1000.0f) * (client.world.isRaining() ? 1.6f : 0.7f);
        if (client.world.random.nextFloat() > spawnChance) return;

        SurfaceData surf = CACHED_SURFACE.get(client.world.random.nextInt(CACHED_SURFACE.size()));
        double dSq = (surf.x - client.player.getX()) * (surf.x - client.player.getX()) + (surf.z - client.player.getZ()) * (surf.z - client.player.getZ());
        if (dSq > 320.0) return;

        float t = (float) fluidTime;
        float wAngle = 0.58f + MathHelper.sin(t * 0.113f) * 0.38f + MathHelper.cos(t * 0.047f) * 0.28f;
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
        lp.scale = 0.085f + client.world.random.nextFloat() * 0.045f;
        lp.r = MathHelper.lerp(snowFrost * 0.85f, surf.r, 0.96f);
        lp.g = MathHelper.lerp(snowFrost * 0.85f, surf.g, 0.98f);
        lp.b = MathHelper.lerp(snowFrost * 0.85f, surf.b, 1.00f);
        lp.age = 0;
        lp.maxAge = 55 + client.world.random.nextInt(35);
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
        Matrix4f matrix = context.matrixStack().peek().getPositionMatrix();
        float maxDist = cfg.renderChunks * 16.0f;
        float maxDistSq = maxDist * maxDist;
        float meltStart = maxDist * 0.65f;
        float meltRange = maxDist - meltStart;
        int totalBlocks = CACHED_SURFACE.size();

        List<Entity> nearbyEntities = cfg.physicalEnabled ? client.world.getOtherEntities(null,
            new Box(cam.x - 16, cam.y - 8, cam.z - 16, cam.x + 16, cam.y + 8, cam.z + 16)) : List.of();
        long nowMs = System.currentTimeMillis();

        float skyAngle = client.world.getSkyAngle(1.0f);
        float goldenHour = cfg.weatherEffects ? MathHelper.clamp(1.0f - Math.abs(MathHelper.cos(skyAngle * 6.283185f)) * 2.5f, 0.0f, 1.0f) : 0.0f;

        BufferBuilder buffer = null;

        boolean isRibbon = (cfg.grassType == DenseGrassConfig.GrassType.BANDED_RIBBON);
        boolean isSpire = (cfg.grassType == DenseGrassConfig.GrassType.SILK_SPIRE);
        boolean isWild = (cfg.grassType == DenseGrassConfig.GrassType.WILD_MEADOW);

        float typeH = isSpire ? 1.25f : (isWild ? 1.32f : 1.08f);
        float typeW = isSpire ? 0.68f : 1.08f;
        float typeLean = isWild ? 1.65f : 0.85f;

        float baseH = (cfg.bladeHeight / 85.0f) * typeH;
        float baseW = (cfg.bladeWidth / 1050.0f) * typeW;
        float hVar = (cfg.heightVariation / 1000.0f) * 1.35f;
        float cScale = cfg.clumpScale / 1000.0f;
        float cStr = (cfg.clumpStrength / 1000.0f) * 1.35f;
        float leanStr = (cfg.randomLean / 1000.0f) * typeLean;
        float windStr = (cfg.windStrength / 620.0f) * rainMult;
        float wavePatchiness = 0.25f + (cfg.pocketTurbulence / 1000.0f) * 1.15f;

        float baseWindAngle = 0.58f
            + MathHelper.sin(t * 0.113f) * 0.38f
            + MathHelper.cos(t * 0.047f) * 0.28f;
        float mainWindDirX = MathHelper.cos(baseWindAngle);
        float mainWindDirZ = MathHelper.sin(baseWindAngle);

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
            boolean blockNearEntity = false;
            if (cfg.physicalEnabled) {
                for (int e = 0; e != nearbyEntities.size(); e++) {
                    Entity ent = nearbyEntities.get(e);
                    float ex = (surf.x + 0.5f) - (float) ent.getX();
                    float ez = (surf.z + 0.5f) - (float) ent.getZ();
                    if (6.5f > (ex * ex + ez * ez)) {
                        blockNearEntity = true;
                        break;
                    }
                }
            }

            for (int b = 0; b != count; b++) {
                float u = hash2D(surf.x * 197 + b * 53, surf.z * 233 - b * 29);
                float v = hash2D(surf.x * 251 - b * 37, surf.z * 179 + b * 61);

                float wx = (surf.x + 0.5f) + ((u - 0.5f) * 2.80f);
                float wz = (surf.z + 0.5f) + ((v - 0.5f) * 2.80f);
                float wy = surf.y + 1.0f;

                float bladeHash = hash2D((int) (wx * 47.0f + b * 11), (int) (wz * 47.0f - b * 13));
                float clumpVal = MathHelper.clamp(blockClump + (u - 0.5f) * 0.24f, 0.0f, 1.0f);
                float patchFactor = 1.0f + ((clumpVal - 0.5f) * 2.0f * cStr);
                float fineFactor = 1.0f + ((bladeHash - 0.5f) * 2.0f * hVar);

                float height = baseH * Math.max(0.16f, patchFactor * fineFactor) * horizonFactor;
                if (0.04f > height) continue;

                float angle = bladeHash * 6.283185f;
                float leanMag = (0.06f + leanStr * 0.26f) * height;
                float leanX = MathHelper.cos(angle) * leanMag;
                float leanZ = MathHelper.sin(angle) * leanMag;

                float gustField = valueNoise(
                    (wx * 0.065f) - (t * 0.31f * mainWindDirX) + MathHelper.sin(t * 0.031f) * 1.4f,
                    (wz * 0.065f) - (t * 0.31f * mainWindDirZ) + MathHelper.cos(t * 0.027f) * 1.4f
                );
                float subPatch = valueNoise(
                    (wx * 0.18f) - (t * 0.52f * mainWindDirX) + 11.3f,
                    (wz * 0.18f) - (t * 0.52f * mainWindDirZ) + 6.7f
                );

                float primaryWave = MathHelper.sin((wx * mainWindDirX + wz * mainWindDirZ) * 0.32f - t * 1.85f + gustField * 2.5f);
                float crossWave = MathHelper.cos((wx * 0.21f - wz * 0.25f) - t * 1.27f + subPatch * 2.1f);

                float localAngle = baseWindAngle + ((gustField - 0.5f) * 0.68f + (subPatch - 0.5f) * 0.34f) * wavePatchiness;
                float dirX = MathHelper.cos(localAngle);
                float dirZ = MathHelper.sin(localAngle);

                float waveSurge = 0.34f + (gustField * 0.62f + (primaryWave * 0.5f + 0.5f) * 0.42f + (crossWave * 0.5f + 0.5f) * 0.24f) * wavePatchiness;
                float totalWindPush = waveSurge * windStr * height * 1.15f;

                float bendX = leanX + dirX * totalWindPush;
                float bendZ = leanZ + dirZ * totalWindPush;

                float tipPhase1 = t * (2.35f + bladeHash * 0.85f) + wx * 0.75f + wz * 0.63f + bladeHash * 6.283f;
                float tipPhase2 = t * (1.73f + u * 0.65f) - wx * 0.55f + wz * 0.81f + v * 6.283f;
                float tipDanceAngle = localAngle + MathHelper.sin(tipPhase1) * 1.35f + MathHelper.cos(tipPhase2) * 0.95f;
                float tipDanceAmp = (0.09f + waveSurge * 0.14f) * windStr * height;
                float tipDanceX = MathHelper.cos(tipDanceAngle) * tipDanceAmp;
                float tipDanceZ = MathHelper.sin(tipDanceAngle) * tipDanceAmp;

                float pocketSunlit = MathHelper.clamp((gustField * 0.65f + (primaryWave * 0.5f + 0.5f) * 0.55f - 0.32f) * 2.1f, 0.0f, 1.5f);
                if (cfg.physicalEnabled) {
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
                                bendX += (ex / eDist) * push;
                                bendZ += (ez / eDist) * push;
                                pocketSunlit = Math.min(1.5f, pocketSunlit + push * 0.9f);
                                height *= Math.max(0.20f, 1.0f - push * 0.50f);
                            }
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
                            pocketSunlit = Math.min(1.5f, pocketSunlit + trPush * 0.9f);
                            height *= Math.max(0.18f, 1.0f - trPush * 0.55f);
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

                float halfW = baseW * 0.52f * (isFarLOD ? 1.35f : 1.0f);
                float sideX = -MathHelper.sin(angle) * halfW;
                float sideZ = MathHelper.cos(angle) * halfW;

                float shadeVar = 0.87f + (bladeHash * 0.26f);
                float rootDark = 0.68f - (cfg.rootShadow / 1000.0f) * 0.26f;
                float r0 = surf.r * rootDark * shadeVar;
                float g0 = surf.g * rootDark * shadeVar;
                float b0 = surf.b * rootDark * shadeVar;

                float rich = (cfg.greenSaturation / 1000.0f) * 0.45f;
                float rGreen = MathHelper.clamp(surf.r * (1.0f - rich * 0.38f) * shadeVar, 0.0f, 1.0f);
                float gGreen = MathHelper.clamp((surf.g * (1.0f + rich * 0.48f) + rich * 0.08f) * shadeVar, 0.0f, 1.0f);
                float bGreen = MathHelper.clamp(surf.b * (1.0f - rich * 0.38f) * shadeVar, 0.0f, 1.0f);

                float gold = (cfg.goldenTip / 1000.0f) * (0.55f + clumpVal * 0.45f) + goldenHour * 0.35f;
                rGreen = MathHelper.clamp(rGreen + gold * 0.24f, 0.0f, 1.0f);
                gGreen = MathHelper.clamp(gGreen + gold * 0.18f, 0.0f, 1.0f);

                float tone = cfg.tipColorTone / 1000.0f;
                float rTop, gTop, bTop;
                float rDarkG = rGreen * 0.24f;
                float gDarkG = Math.max(0.14f, gGreen * 0.42f);
                float bDarkG = bGreen * 0.18f;

                if (0.22f > tone) {
                    float k = tone / 0.22f;
                    rTop = MathHelper.lerp(k, 0.02f, rDarkG);
                    gTop = MathHelper.lerp(k, 0.03f, gDarkG);
                    bTop = MathHelper.lerp(k, 0.02f, bDarkG);
                } else if (0.50f > tone) {
                    float k = (tone - 0.22f) / 0.28f;
                    rTop = MathHelper.lerp(k, rDarkG, rGreen);
                    gTop = MathHelper.lerp(k, gDarkG, gGreen);
                    bTop = MathHelper.lerp(k, bDarkG, bGreen);
                } else if (0.78f > tone) {
                    float k = (tone - 0.50f) / 0.28f;
                    rTop = MathHelper.lerp(k, rGreen, Math.min(1.0f, rGreen * 1.25f + 0.12f));
                    gTop = MathHelper.lerp(k, gGreen, Math.min(1.0f, gGreen * 1.22f + 0.14f));
                    bTop = MathHelper.lerp(k, bGreen, Math.min(1.0f, bGreen * 1.05f + 0.05f));
                } else {
                    float k = (tone - 0.78f) / 0.22f;
                    rTop = MathHelper.lerp(k, Math.min(1.0f, rGreen * 1.25f + 0.12f), 0.97f);
                    gTop = MathHelper.lerp(k, Math.min(1.0f, gGreen * 1.22f + 0.14f), 0.99f);
                    bTop = MathHelper.lerp(k, Math.min(1.0f, bGreen * 1.05f + 0.05f), 0.97f);
                }

                float sunSlider = (cfg.sunlitTip - 500.0f) / 500.0f;
                if (sunSlider > 0.0f) {
                    float sunGlow = sunSlider * pocketSunlit * 0.72f;
                    rTop = MathHelper.clamp(rTop + sunGlow * 0.62f, 0.0f, 1.0f);
                    gTop = MathHelper.clamp(gTop + sunGlow * 0.66f, 0.0f, 1.0f);
                    bTop = MathHelper.clamp(bTop + sunGlow * 0.22f, 0.0f, 1.0f);
                } else if (0.0f > sunSlider) {
                    float shade = 1.0f + sunSlider * 0.75f;
                    rTop *= shade;
                    gTop *= shade;
                    bTop *= shade;
                }

                if (snowFrost > 0.001f) {
                    rTop = MathHelper.lerp(snowFrost, rTop, 0.96f);
                    gTop = MathHelper.lerp(snowFrost, gTop, 0.98f);
                    bTop = MathHelper.lerp(snowFrost, bTop, 1.00f);
                }

                float flex = MathHelper.clamp(cfg.silkFlexibility / 1000.0f, 0.0f, 1.0f);
                int segments = isFarLOD ? 1 : (2 + (int) (flex * 5.0f));
                float totalBendSq = bendX * bendX + bendZ * bendZ;
                float rainDroop = isRaining ? 1.25f : 1.0f;
                float maxDroop = Math.min(height * 0.46f, totalBendSq * (0.34f + flex * 0.44f) * rainDroop);
                float curvePower = 1.25f + flex * 1.45f;
                float gradPower = 2.2f - (cfg.bladeGradientCurve / 1000.0f) * 1.85f;

                float prevX = rx, prevY = ry, prevZ = rz;
                float prevSX = sideX, prevSZ = sideZ;
                float prevR = r0, prevG = g0, prevB = b0;
                float slantTilt = ((bladeHash > 0.5f) ? 1.0f : -1.0f) * 0.032f * height;

                for (int s = 1; s != segments + 1; s++) {
                    float frac = (float) s / (float) segments;
                    float bendCurve = (float) Math.pow(frac, curvePower);
                    float tipWeight = (float) Math.pow(frac, 2.2f) * (0.45f + flex * 0.55f);
                    float silkLag = MathHelper.sin(frac * 3.14159f) * flex * 0.12f * height;

                    float curX = rx + bendX * bendCurve - dirX * silkLag * waveSurge + tipDanceX * tipWeight;
                    float curZ = rz + bendZ * bendCurve - dirZ * silkLag * waveSurge + tipDanceZ * tipWeight;
                    float tipVerticalBob = MathHelper.sin(tipPhase1 * 1.3f) * tipDanceAmp * 0.28f * tipWeight;
                    float curY = ry + (height * frac) - (maxDroop * bendCurve * frac) + tipVerticalBob;

                    float wProfile = isRibbon ? (1.0f - frac * 0.42f) : Math.max(0.01f, 1.0f - frac);
                    float curSX = sideX * wProfile;
                    float curSZ = sideZ * wProfile;

                    float colorFrac = (float) Math.pow(frac, gradPower);
                    float curR = MathHelper.lerp(colorFrac, r0, rTop);
                    float curG = MathHelper.lerp(colorFrac, g0, gTop);
                    float curB = MathHelper.lerp(colorFrac, b0, bTop);

                    if (isRibbon && !isFarLOD) {
                        int bandIdx = Math.min(3, (int) (((float) (s - 1) / (float) segments) * 4.0f));
                        float bandStep = (float) Math.pow((bandIdx + 0.5f) / 4.0f, gradPower);
                        float bR = MathHelper.lerp(bandStep, r0, rTop);
                        float bG = MathHelper.lerp(bandStep, g0, gTop);
                        float bB = MathHelper.lerp(bandStep, b0, bTop);
                        float yL = (s == segments) ? (curY - slantTilt) : curY;
                        float yR = (s == segments) ? (curY + slantTilt) : curY;

                        buffer.vertex(matrix, prevX - prevSX, prevY, prevZ - prevSZ).color(bR, bG, bB, 1.0f);
                        buffer.vertex(matrix, prevX + prevSX, prevY, prevZ + prevSZ).color(bR, bG, bB, 1.0f);
                        buffer.vertex(matrix, curX + curSX, yR, curZ + curSZ).color(bR, bG, bB, 1.0f);

buffer.vertex(matrix, prevX - prevSX, prevY, prevZ - prevSZ).color(bR, bG, bB, 1.0f);
buffer.vertex(matrix, curX + curSX, yR, curZ + curSZ).color(bR, bG, bB, 1.0f);
buffer.vertex(matrix, curX - curSX, yL, curZ - curSZ).color(bR, bG, bB, 1.0f);
} else {
buffer.vertex(matrix, prevX - prevSX, prevY, prevZ - prevSZ).color(prevR, prevG, prevB, 1.0f);
buffer.vertex(matrix, prevX + prevSX, prevY, prevZ + prevSZ).color(prevR, prevG, prevB, 1.0f);
buffer.vertex(matrix, curX + curSX, curY, curZ + curSZ).color(curR, curG, curB, 1.0f);
buffer.vertex(matrix, prevX - prevSX, prevY, prevZ - prevSZ).color(prevR, prevG, prevB, 1.0f);
buffer.vertex(matrix, curX + curSX, curY, curZ + curSZ).color(curR, curG, curB, 1.0f);
buffer.vertex(matrix, curX - curSX, curY, curZ - curSZ).color(curR, curG, curB, 1.0f);
}
prevX = curX; prevY = curY; prevZ = curZ;
prevSX = curSX; prevSZ = curSZ;
prevR = curR; prevG = curG; prevB = curB;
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
