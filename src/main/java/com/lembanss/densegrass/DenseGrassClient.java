package com.lembanss.densegrass;

import com.lembanss.densegrass.config.DenseGrassConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;
import net.minecraft.world.biome.Biome;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

@Environment(EnvType.CLIENT)
public class DenseGrassClient implements ClientModInitializer {
    private static final class TrailZone {
        final double x;
        final double y;
        final double z;
        final float radius;
        final float strength;
        final long createdTick;

        TrailZone(double x, double y, double z, float radius, float strength, long createdTick) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.radius = radius;
            this.strength = strength;
            this.createdTick = createdTick;
        }
    }

    private static final List<TrailZone> TRAILS = new ArrayList<>();
    private static long clientTickCounter = 0L;
    private static float smoothedWindDirDeg = 45.0f;

    @Override
    public void onInitializeClient() {
        DenseGrassConfig.load();
        smoothedWindDirDeg = (float) DenseGrassConfig.INSTANCE.windDirection;

        ClientTickEvents.END_CLIENT_TICK.register(this::onEndClientTick);
        WorldRenderEvents.AFTER_TRANSLUCENT.register(this::onAfterTranslucent);
    }

    private void onEndClientTick(MinecraftClient client) {
        clientTickCounter++;
        DenseGrassConfig cfg = DenseGrassConfig.INSTANCE;
        if (!cfg.enabled) {
            TRAILS.clear();
            return;
        }

        if ((client.world == null) || (client.player == null) || client.isPaused()) {
            return;
        }

        float targetDir = (float) cfg.windDirection + (float) Math.sin(clientTickCounter * 0.012) * 10.0f;
        float diff = MathHelper.wrapDegrees(targetDir - smoothedWindDirDeg);
        smoothedWindDirDeg = MathHelper.wrapDegrees(smoothedWindDirDeg + diff * 0.04f);

        long maxAgeTicks = Math.max(80L, cfg.trailRecoverySec * 20L);
        Iterator<TrailZone> it = TRAILS.iterator();
        while (it.hasNext()) {
            TrailZone zone = it.next();
            if ((clientTickCounter - zone.createdTick) > maxAgeTicks) {
                it.remove();
            }
        }

        if (cfg.entityPhysics) {
            recordEntityTrails(client.world, cfg);
        }

        if (cfg.enableParticles && ((clientTickCounter % 4L) == 0L)) {
            spawnWindParticles(client.world, client.player, cfg);
        }
    }

    private void recordEntityTrails(ClientWorld world, DenseGrassConfig cfg) {
        float pushRadius = Math.max(0.5f, 1.35f * (cfg.pushRadiusPct / 100.0f));
        float pushStrength = Math.max(0.0f, Math.min(1.0f, 0.85f * (cfg.pushForcePct / 100.0f)));
        if (0.01f >= pushStrength) {
            return;
        }

        for (Entity entity : world.getEntities()) {
            if (!(entity instanceof LivingEntity)) {
                continue;
            }
            Vec3d vel = entity.getVelocity();
            double speedSq = (vel.x * vel.x) + (vel.z * vel.z);
            if ((speedSq > 0.0004) || ((clientTickCounter % 4L) == 0L)) {
                TRAILS.add(new TrailZone(
                        entity.getX(),
                        entity.getY(),
                        entity.getZ(),
                        pushRadius,
                        pushStrength,
                        clientTickCounter
                ));
                if (TRAILS.size() > 256) {
                    TRAILS.remove(0);
                }
            }
        }
    }

    private void spawnWindParticles(ClientWorld world, Entity player, DenseGrassConfig cfg) {
        Random rnd = new Random(clientTickCounter * 1315423911L);
        double rad = Math.toRadians(smoothedWindDirDeg);
        double vx = Math.cos(rad) * 0.05 * (cfg.windSpeedPct / 100.0);
        double vz = Math.sin(rad) * 0.05 * (cfg.windSpeedPct / 100.0);

        int count = Math.min(3, 1 + (cfg.windStrengthPct / 90));
        int i = 0;
        while (i != count) {
            double px = player.getX() + (rnd.nextDouble() - 0.5) * 16.0;
            double pz = player.getZ() + (rnd.nextDouble() - 0.5) * 16.0;
            double py = player.getY() + 0.6 + rnd.nextDouble() * 2.0;
            world.addParticle(ParticleTypes.SPORE_BLOSSOM_AIR, px, py, pz, vx, 0.01, vz);
            i++;
        }
    }

    private void onAfterTranslucent(WorldRenderContext context) {
        DenseGrassConfig cfg = DenseGrassConfig.INSTANCE;
        if (!cfg.enabled) {
            return;
        }

        MinecraftClient client = MinecraftClient.getInstance();
        ClientWorld world = context.world();
        if ((client == null) || (world == null) || (client.player == null)) {
            return;
        }

        Vec3d camPos = context.camera().getPos();
        Matrix4f positionMatrix = context.positionMatrix();
        if (positionMatrix == null) {
            return;
        }

        int chunkRadius = Math.max(1, Math.min(cfg.renderChunks, client.options.getViewDistance().getValue()));
        int centerChunkX = MathHelper.floor(camPos.x) >> 4;
        int centerChunkZ = MathHelper.floor(camPos.z) >> 4;
        float maxDist = chunkRadius * 16.0f;
        float meltStart = maxDist * 0.75f;

        float tickDelta = client.getRenderTickCounter().getTickDelta(true);
        float timeSec = (clientTickCounter + tickDelta) / 20.0f;
        float rainBoost = world.hasRain(client.player.getBlockPos()) ? 1.25f : 1.0f;
        float windSpeed = (cfg.windSpeedPct / 100.0f) * rainBoost;
        float windStrength = (cfg.windStrengthPct / 100.0f) * rainBoost;
        float waveScale = Math.max(0.25f, cfg.waveScalePct / 100.0f);
        double windRad = Math.toRadians(smoothedWindDirDeg);
        float windDirX = (float) Math.cos(windRad);
        float windDirZ = (float) Math.sin(windRad);

        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);

        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_COLOR);
        boolean[] hasVertices = new boolean[]{false};

        int maxBlades = Math.max(1, Math.min(96, cfg.grassDensity));
        float baseHeight = Math.max(0.15f, getStyleHeightMultiplier(cfg.grassStyle) * (cfg.grassHeightPct / 100.0f));
        float baseWidth = Math.max(0.02f, getStyleWidthMultiplier(cfg.grassStyle) * (cfg.grassThicknessPct / 100.0f));
        float heightVar = Math.max(0.0f, cfg.heightVariationPct / 100.0f);
        float spreadRad = (float) Math.toRadians(55.0 * Math.max(0.0, cfg.spreadAnglePct / 100.0));
        long maxAgeTicks = Math.max(80L, cfg.trailRecoverySec * 20L);

        int cz = centerChunkZ - chunkRadius;
        while (cz != (centerChunkZ + chunkRadius + 1)) {
            int cx = centerChunkX - chunkRadius;
            while (cx != (centerChunkX + chunkRadius + 1)) {
                int startX = cx * 16;
                int startZ = cz * 16;
                int bz = startZ;
                while (bz != (startZ + 16)) {
                    int bx = startX;
                    while (bx != (startX + 16)) {
                        processBlockColumn(
                                world,
                                bx,
                                bz,
                                camPos,
                                maxDist,
                                meltStart,
                                timeSec,
                                windSpeed,
                                windStrength,
                                waveScale,
                                windDirX,
                                windDirZ,
                                maxBlades,
                                baseHeight,
                                baseWidth,
                                heightVar,
                                spreadRad,
                                maxAgeTicks,
                                cfg,
                                buffer,
                                hasVertices
                        );
                        bx++;
                    }
                    bz++;
                }
                cx++;
            }
            cz++;
        }

        if (hasVertices[0]) {
            RenderSystem.getModelViewStack().pushMatrix();
            RenderSystem.getModelViewStack().mul(positionMatrix);
            RenderSystem.applyModelViewMatrix();
            BufferRenderer.drawWithGlobalProgram(buffer.end());
            RenderSystem.getModelViewStack().popMatrix();
            RenderSystem.applyModelViewMatrix();
        }

        RenderSystem.enableCull();
    }

    private void processBlockColumn(
            ClientWorld world,
            int bx,
            int bz,
            Vec3d camPos,
            float maxDist,
            float meltStart,
            float timeSec,
            float windSpeed,
            float windStrength,
            float waveScale,
            float windDirX,
            float windDirZ,
            int maxBlades,
            float baseHeight,
            float baseWidth,
            float heightVar,
            float spreadRad,
            long maxAgeTicks,
            DenseGrassConfig cfg,
            BufferBuilder buffer,
            boolean[] hasVertices
    ) {
        int playerY = MathHelper.floor(camPos.y);
        int topY = Math.min(world.getTopY() - 1, playerY + 12);
        int botY = Math.max(world.getBottomY(), playerY - 10);

        BlockPos.Mutable groundPos = new BlockPos.Mutable();
        BlockPos.Mutable abovePos = new BlockPos.Mutable();

        int y = topY;
        while (y != (botY - 1)) {
            groundPos.set(bx, y, bz);
            abovePos.set(bx, y + 1, bz);
            BlockState groundState = world.getBlockState(groundPos);
            BlockState aboveState = world.getBlockState(abovePos);

            if (isValidGround(groundState, cfg.growOnDirt) && aboveState.isAir()) {
                double wx = bx + 0.5;
                double wy = y + 1.0;
                double wz = bz + 0.5;

                double dx = wx - camPos.x;
                double dz = wz - camPos.z;
                double distSqHoriz = (dx * dx) + (dz * dz);
                double maxDistSq = maxDist * maxDist;

                if (maxDistSq > distSqHoriz) {
                    double dist = Math.sqrt(distSqHoriz);
                    float meltFactor = computeHorizonMelt(dist, meltStart, maxDist);

                    if (meltFactor > 0.01f) {
                        int lodTier = resolveLodTier(dist);
                        float lodDensityMult = (lodTier == 0) ? 1.0f : ((lodTier == 1) ? 0.5f : 0.25f);
                        int bladesHere = Math.max(1, Math.round(maxBlades * meltFactor * lodDensityMult));

                        int lightLevel = Math.max(
                                world.getLightLevel(LightType.BLOCK, abovePos),
                                world.getLightLevel(LightType.SKY, abovePos)
                        );
                        float lightMult = 0.55f + (lightLevel / 15.0f) * 0.45f;
                        int baseColor = computeGrassBaseColor(world, groundPos, groundState, cfg, lightMult);

                        emitBladesAtPos(
                                bx,
                                wy,
                                bz,
                                camPos,
                                timeSec,
                                windSpeed,
                                windStrength,
                                waveScale,
                                windDirX,
                                windDirZ,
                                bladesHere,
                                baseHeight * meltFactor,
                                baseWidth,
                                heightVar,
                                spreadRad,
                                maxAgeTicks,
                                lodTier,
                                baseColor,
                                cfg,
                                buffer,
                                hasVertices
                        );
                    }
                }
                break;
            }
            y--;
        }
    }

    private int resolveLodTier(double dist) {
        if (12.0 >= dist) {
            return 0;
        }
        if (24.0 >= dist) {
            return 1;
        }
        return 2;
    }

    private float computeHorizonMelt(double dist, float meltStart, float maxDist) {
        if (meltStart >= dist) {
            return 1.0f;
        }
        if (dist >= maxDist) {
            return 0.0f;
        }
        float t = (float) ((dist - meltStart) / Math.max(0.001, (maxDist - meltStart)));
        float clamped = Math.max(0.0f, Math.min(1.0f, t));
        return 1.0f - (clamped * clamped * (3.0f - 2.0f * clamped));
    }

    private void emitBladesAtPos(
            int bx,
            double wy,
            int bz,
            Vec3d camPos,
            float timeSec,
            float windSpeed,
            float windStrength,
            float waveScale,
            float windDirX,
            float windDirZ,
            int bladesHere,
            float bladeHeight,
            float bladeWidth,
            float heightVar,
            float spreadRad,
            long maxAgeTicks,
            int lodTier,
            int baseColor,
            DenseGrassConfig cfg,
            BufferBuilder buffer,
            boolean[] hasVertices
    ) {
        long seed = ((long) bx * 341873128712L) ^ ((long) bz * 132897987541L) ^ ((long) Math.floor(wy) * 42517L);
        Random rnd = new Random(seed);

        int tipColor = computeTipColor(baseColor, cfg);
        float animScale = (lodTier == 2) ? 0.0f : (cfg.animateDistantGrass ? 1.0f : 0.35f);

        double patchNoise = (Math.sin(bx * 0.16 + bz * 0.14) + Math.cos(bx * 0.11 - bz * 0.18)) * 0.5;
        float patchScale = 1.0f + (float) (patchNoise * Math.min(1.0f, heightVar) * 0.35);

        int i = 0;
        while (i != bladesHere) {
            float ox = 0.12f + rnd.nextFloat() * 0.76f;
            float oz = 0.12f + rnd.nextFloat() * 0.76f;
            double px = bx + ox;
            double pz = bz + oz;

            float hRand = rnd.nextFloat();
            float h;
            if (0.001f > heightVar) {
                h = Math.max(0.08f, bladeHeight);
            } else if (heightVar > 1.0f) {
                double extra = heightVar - 1.0;
                double exp = 2.0 + Math.min(2.5, extra * 1.5);
                double tuftMult = 0.25 + (Math.pow(hRand, exp) * 1.60);
                h = Math.max(0.08f, (float) (bladeHeight * patchScale * tuftMult));
            } else {
                float jitter = 0.75f + (hRand * 0.50f);
                float varied = (float) (bladeHeight * patchScale * jitter);
                h = Math.max(0.08f, MathHelper.lerp(heightVar, bladeHeight, varied));
            }
            float w = bladeWidth;

            float yaw = (float) (rnd.nextDouble() * Math.PI * 2.0);
            float tilt = rnd.nextFloat() * spreadRad;

            float phase = (float) ((px * 0.12 + pz * 0.12) / Math.max(0.25f, waveScale));
            float wave = (float) Math.sin((timeSec * 1.25 * windSpeed) + phase);
            float gust = wave * windStrength * animScale * 0.16f * h;

            float bendX = (windDirX * gust) + ((float) Math.cos(yaw) * (float) Math.sin(tilt) * h * 0.25f);
            float bendZ = (windDirZ * gust) + ((float) Math.sin(yaw) * (float) Math.sin(tilt) * h * 0.25f);

            float pushOffsetX = 0.0f;
            float pushOffsetZ = 0.0f;
            float flattenAmount = 0.0f;

            if (cfg.entityPhysics && !TRAILS.isEmpty()) {
                int tIdx = 0;
                while (tIdx != TRAILS.size()) {
                    TrailZone zone = TRAILS.get(tIdx);
                    double dx = px - zone.x;
                    double dz = pz - zone.z;
                    double distSq = (dx * dx) + (dz * dz);
                    double rad = zone.radius;
                    if (((rad * rad) > distSq) && (distSq > 0.0001)) {
                        double dist = Math.sqrt(distSq);
                        float ageRatio = Math.min(1.0f, (float) (clientTickCounter - zone.createdTick) / (float) maxAgeTicks);
                        float recovery = 1.0f - ageRatio;
                        float falloff = (float) (1.0 - (dist / rad)) * zone.strength * recovery;
                        float pushMag = falloff * (cfg.pushForcePct / 100.0f) * 0.45f;
                        pushOffsetX += (float) (dx / dist) * pushMag;
                        pushOffsetZ += (float) (dz / dist) * pushMag;
                        flattenAmount = Math.max(flattenAmount, falloff * (cfg.flattenDepthPct / 100.0f) * 0.70f);
                    }
                    tIdx++;
                }
            }

            float tipX = bendX + pushOffsetX;
            float tipZ = bendZ + pushOffsetZ;
            float horizMag = Math.min(h * 0.80f, (float) Math.sqrt((tipX * tipX) + (tipZ * tipZ)));
            float bendY = (float) Math.sqrt(Math.max(0.0025f, (h * h) - (horizMag * horizMag)));
            float tipY = Math.max(0.04f, bendY * (1.0f - Math.min(0.85f, flattenAmount)));

            float perpX = -(float) Math.sin(yaw) * w * 0.5f;
            float perpZ = (float) Math.cos(yaw) * w * 0.5f;

            float r0x = (float) (px - camPos.x - perpX);
            float r0y = (float) (wy - camPos.y);
            float r0z = (float) (pz - camPos.z - perpZ);

            float r1x = (float) (px - camPos.x + perpX);
            float r1y = (float) (wy - camPos.y);
            float r1z = (float) (pz - camPos.z + perpZ);

            int rootCol = applyBrightnessAndJitter(baseColor, rnd, cfg);
            int tipCol = applyBrightnessAndJitter(tipColor, rnd, cfg);

            if (lodTier == 0) {
                float midX = tipX * 0.55f;
                float midZ = tipZ * 0.55f;
                float midY = tipY * 0.58f;
                float midWidthScale = 0.68f;

                float m0x = (float) (px - camPos.x + midX - (perpX * midWidthScale));
                float m0y = (float) (wy - camPos.y + midY);
                float m0z = (float) (pz - camPos.z + midZ - (perpZ * midWidthScale));

                float m1x = (float) (px - camPos.x + midX + (perpX * midWidthScale));
                float m1y = (float) (wy - camPos.y + midY);
                float m1z = (float) (pz - camPos.z + midZ + (perpZ * midWidthScale));

                float tx = (float) (px - camPos.x + tipX);
                float ty = (float) (wy - camPos.y + tipY);
                float tz = (float) (pz - camPos.z + tipZ);

                int midCol = lerpColor(rootCol, tipCol, 0.5f);

                buffer.vertex(r0x, r0y, r0z).color(rootCol);
                buffer.vertex(r1x, r1y, r1z).color(rootCol);
                buffer.vertex(m0x, m0y, m0z).color(midCol);

                buffer.vertex(r1x, r1y, r1z).color(rootCol);
                buffer.vertex(m1x, m1y, m1z).color(midCol);
                buffer.vertex(m0x, m0y, m0z).color(midCol);

                buffer.vertex(m0x, m0y, m0z).color(midCol);
                buffer.vertex(m1x, m1y, m1z).color(midCol);
                buffer.vertex(tx, ty, tz).color(tipCol);
            } else {
                float tx = (float) (px - camPos.x + tipX);
                float ty = (float) (wy - camPos.y + tipY);
                float tz = (float) (pz - camPos.z + tipZ);

                buffer.vertex(r0x, r0y, r0z).color(rootCol);
                buffer.vertex(r1x, r1y, r1z).color(rootCol);
                buffer.vertex(tx, ty, tz).color(tipCol);
            }
            hasVertices[0] = true;

            i++;
        }
    }

    private boolean isValidGround(BlockState state, boolean growOnDirt) {
        Block block = state.getBlock();
        if ((block == Blocks.GRASS_BLOCK) || (block == Blocks.MOSS_BLOCK)) {
            return true;
        }
        if (growOnDirt && ((block == Blocks.DIRT) || (block == Blocks.COARSE_DIRT) || (block == Blocks.ROOTED_DIRT))) {
            return true;
        }
        return false;
    }

    private float getStyleHeightMultiplier(DenseGrassConfig.GrassStyle style) {
        if (style == DenseGrassConfig.GrassStyle.SHORT_LAWN) return 0.45f;
        if (style == DenseGrassConfig.GrassStyle.WILD_MEADOW) return 1.35f;
        if (style == DenseGrassConfig.GrassStyle.VELVET_RIBBONS) return 1.10f;
        return 0.90f;
    }

    private float getStyleWidthMultiplier(DenseGrassConfig.GrassStyle style) {
        if (style == DenseGrassConfig.GrassStyle.VELVET_RIBBONS) return 0.11f;
        if (style == DenseGrassConfig.GrassStyle.WILD_MEADOW) return 0.075f;
        if (style == DenseGrassConfig.GrassStyle.SHORT_LAWN) return 0.055f;
        return 0.05f;
    }

    private int computeGrassBaseColor(ClientWorld world, BlockPos pos, BlockState groundState, DenseGrassConfig cfg, float lightMult) {
        int biomeColor = 0x7CBD6B;
        try {
            RegistryEntry<Biome> entry = world.getBiome(pos);
            int raw = entry.value().getFoliageColor();
            if (raw != 0) {
                biomeColor = raw;
            }
        } catch (Exception ignored) {
        }

        int balancedBase = scaleRgb(biomeColor, 0.78f, 1.0f);
        if (groundState.isOf(Blocks.MOSS_BLOCK)) {
            balancedBase = lerpColor(balancedBase, 0x4D7A32, 0.35f);
        }

        if (cfg.snowyFrostTips && world.getBiome(pos).value().isCold(pos)) {
            balancedBase = lerpColor(balancedBase, 0xE6F2FF, 0.25f);
        }

        return scaleRgb(balancedBase, lightMult, 1.0f);
    }

    private int computeTipColor(int baseColor, DenseGrassConfig cfg) {
        float gradFactor = Math.min(1.0f, cfg.tipGradientPct / 100.0f);
        int brightened = scaleRgb(baseColor, 1.0f + 0.28f * gradFactor, 1.0f);

        int accentColor = brightened;
        if (cfg.tipAccent == DenseGrassConfig.TipAccent.GOLDEN) {
            accentColor = 0xF5D05A;
        } else if (cfg.tipAccent == DenseGrassConfig.TipAccent.SILVER) {
            accentColor = 0xDCE6F2;
        } else if ((cfg.tipAccent == DenseGrassConfig.TipAccent.CUSTOM) || cfg.customTipColorEnabled) {
            accentColor = cfg.customTipColor & 0xFFFFFF;
        }

        float blend = Math.min(1.0f, cfg.tipColorBlendPct / 100.0f);
        int out = lerpColor(brightened, accentColor, blend);

        float sheen = Math.min(1.0f, cfg.sheenIntensityPct / 100.0f) * 0.25f;
        if (sheen > 0.01f) {
            out = lerpColor(out, 0xFFFFFF, sheen);
        }
        return out;
    }

    private int applyBrightnessAndJitter(int rgb, Random rnd, DenseGrassConfig cfg) {
        float bright = cfg.grassBrightnessPct / 100.0f;
        float jitter = ((rnd.nextFloat() * 2.0f) - 1.0f) * (cfg.hueJitterDeg / 45.0f) * 0.12f;
        return scaleRgb(rgb, bright + jitter, 1.0f);
    }

    private static int lerpColor(int c1, int c2, float t) {
        float clamped = Math.max(0.0f, Math.min(1.0f, t));
        int r1 = (c1 >> 16) & 0xFF;
        int g1 = (c1 >> 8) & 0xFF;
        int b1 = c1 & 0xFF;

        int r2 = (c2 >> 16) & 0xFF;
        int g2 = (c2 >> 8) & 0xFF;
        int b2 = c2 & 0xFF;

        int r = Math.round(r1 + (r2 - r1) * clamped);
        int g = Math.round(g1 + (g2 - g1) * clamped);
        int b = Math.round(b1 + (b2 - b1) * clamped);
        return (0xFF << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    private static int scaleRgb(int rgb, float scale, float alpha) {
        int r = Math.min(255, Math.max(0, Math.round(((rgb >> 16) & 0xFF) * scale)));
        int g = Math.min(255, Math.max(0, Math.round(((rgb >> 8) & 0xFF) * scale)));
        int b = Math.min(255, Math.max(0, Math.round((rgb & 0xFF) * scale)));
        int a = Math.min(255, Math.max(0, Math.round(alpha * 255.0f)));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
