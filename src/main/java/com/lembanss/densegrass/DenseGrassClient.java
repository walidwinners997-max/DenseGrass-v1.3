package com.lembanss.densegrass;

import com.lembanss.densegrass.config.DenseGrassConfig;
import com.lembanss.densegrass.config.DenseGrassConfig.GrassStyle;
import com.lembanss.densegrass.config.DenseGrassConfig.GrassVibe;
import com.lembanss.densegrass.config.DenseGrassConfig.WindMode;
import com.mojang.blaze3d.platform.GlConst;
import com.mojang.blaze3d.platform.GlStateManager;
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
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.resource.Resource;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.InputStream;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class DenseGrassClient implements ClientModInitializer {

    private static final Identifier TEX_SILK = Identifier.of("densegrass", "dynamic/silk_blade");
    private static final Identifier TEX_RIBBON = Identifier.of("densegrass", "dynamic/ribbon_blade");
    private static final Identifier TEX_MEADOW = Identifier.of("densegrass", "dynamic/meadow_blade");
    private static final Identifier TEX_CLASSIC = Identifier.of("densegrass", "dynamic/classic_grass");
    private static boolean texturesBuilt = false;

    private static float packGrassMulR = 1.0f;
    private static float packGrassMulG = 1.0f;
    private static float packGrassMulB = 1.0f;
    private static boolean packSampled = false;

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
    private static final float[] B_M1 = new float[MAX_BLADES];
    private static final float[] B_M2 = new float[MAX_BLADES];
    private static final float[] B_MIN_X = new float[MAX_BLADES];
    private static final float[] B_MAX_X = new float[MAX_BLADES];
    private static final float[] B_MIN_Z = new float[MAX_BLADES];
    private static final float[] B_MAX_Z = new float[MAX_BLADES];
    private static final byte[] B_SKY_L = new byte[MAX_BLADES];
    private static final byte[] B_BLK_L = new byte[MAX_BLADES];
    private static final long[] B_BLOCK_KEY = new long[MAX_BLADES];
    private static int bladeCount = 0;

    private static final int MAX_BATCHES = 16000;
    private static final float[] BAT_X = new float[MAX_BATCHES];
    private static final float[] BAT_Z = new float[MAX_BATCHES];
    private static final int[] BAT_START = new int[MAX_BATCHES];
    private static final int[] BAT_END = new int[MAX_BATCHES];
    private static int batchCount = 0;

    private static final Set<Long> DIRTY_BLOCKS = ConcurrentHashMap.newKeySet();
    private static final Set<Long> GRASS_BLOCKS_SET = ConcurrentHashMap.newKeySet();

    private static int lastCenterX = Integer.MIN_VALUE;
    private static int lastCenterY = Integer.MIN_VALUE;
    private static int lastCenterZ = Integer.MIN_VALUE;
    private static int rebuildTimer = 0;
    private static long lastConfigHash = 0L;
    private static boolean lastReplaceVanilla = true;
    private static volatile boolean dirtyFlag = true;

    private static final int MAX_ACTIVE_PUSH = 36;
    private static final float[] AP_X = new float[MAX_ACTIVE_PUSH];
    private static final float[] AP_Y = new float[MAX_ACTIVE_PUSH];
    private static final float[] AP_Z = new float[MAX_ACTIVE_PUSH];
    private static final float[] AP_DX = new float[MAX_ACTIVE_PUSH];
    private static final float[] AP_DZ = new float[MAX_ACTIVE_PUSH];
    private static final float[] AP_RAD = new float[MAX_ACTIVE_PUSH];
    private static final float[] AP_RAD_SQ = new float[MAX_ACTIVE_PUSH];
    private static final float[] AP_STR = new float[MAX_ACTIVE_PUSH];
    private static final byte[] AP_TYPE = new byte[MAX_ACTIVE_PUSH];
    private static int activePushCount = 0;
    private static float pushMinX, pushMaxX, pushMinZ, pushMaxZ;

    private static final int MAX_TRAIL = 80;
    private static final float[] TR_X = new float[MAX_TRAIL];
    private static final float[] TR_Y = new float[MAX_TRAIL];
    private static final float[] TR_Z = new float[MAX_TRAIL];
    private static final float[] TR_DX = new float[MAX_TRAIL];
    private static final float[] TR_DZ = new float[MAX_TRAIL];
    private static final long[] TR_TICK = new long[MAX_TRAIL];
    private static int trailIdx = 0;
    private static double prevStepX = 0.0, prevStepZ = 0.0;

    private static final int MAX_ENT_TRAIL = 48;
    private static final float[] ETR_X = new float[MAX_ENT_TRAIL];
    private static final float[] ETR_Y = new float[MAX_ENT_TRAIL];
    private static final float[] ETR_Z = new float[MAX_ENT_TRAIL];
    private static final float[] ETR_R = new float[MAX_ENT_TRAIL];
    private static final long[] ETR_TICK = new long[MAX_ENT_TRAIL];
    private static int entTrailIdx = 0;

    private static final int MAX_IMPULSE = 4;
    private static final float[] IMP_X = new float[MAX_IMPULSE];
    private static final float[] IMP_Y = new float[MAX_IMPULSE];
    private static final float[] IMP_Z = new float[MAX_IMPULSE];
    private static final float[] IMP_RAD = new float[MAX_IMPULSE];
    private static final float[] IMP_POW = new float[MAX_IMPULSE];
    private static final long[] IMP_TICK = new long[MAX_IMPULSE];
    private static final float[] IMP_DUR = new float[MAX_IMPULSE];
    private static int impIdx = 0;

    private static boolean wasOnGround = true;
    private static float peakFallDist = 0.0f;
    private static boolean playerSneaking = false;
    private static float livePlayerX, livePlayerY, livePlayerZ;
    private static boolean hasLivePlayer = false;

    private static final BlockPos.Mutable MUT_POS = new BlockPos.Mutable();
    private static final BlockStateParticleEffect DIRT_DUST = new BlockStateParticleEffect(ParticleTypes.FALLING_DUST, Blocks.DIRT.getDefaultState());
    public static void markDirty() {
        dirtyFlag = true;
    }

    public static void onBlockChanged(BlockPos pos) {
        if (pos == null) return;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    DIRTY_BLOCKS.add(pos.add(dx, dy, dz).asLong());
                }
            }
        }
    }

    public static void reloadAroundPlayer(MinecraftClient client) {
        if (client == null || client.player == null || client.world == null) return;
        packSampled = false;
        sampleActiveResourcePackGrass(client);
        bladeCount = 0;
        batchCount = 0;
        GRASS_BLOCKS_SET.clear();
        DIRTY_BLOCKS.clear();
        lastCenterX = Integer.MIN_VALUE;
        lastCenterY = Integer.MIN_VALUE;
        lastCenterZ = Integer.MIN_VALUE;
        dirtyFlag = true;
        rebuildTimer = 0;
        int px = MathHelper.floor(client.player.getX());
        int py = MathHelper.floor(client.player.getY());
        int pz = MathHelper.floor(client.player.getZ());
        DenseGrassConfig cfg = DenseGrassConfig.get();
        buildGrassField(client.world, px, py, pz, cfg);
        lastCenterX = px;
        lastCenterY = py;
        lastCenterZ = pz;
        lastConfigHash = hashConfig(cfg);
        dirtyFlag = false;
        rebuildTimer = 24;
    }

    private static boolean hasDenseGrassAt(BlockPos pos) {
        return GRASS_BLOCKS_SET.contains(pos.asLong()) || GRASS_BLOCKS_SET.contains(pos.down().asLong());
    }

    @Override
    public void onInitializeClient() {
        DenseGrassConfig.load();
        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
        WorldRenderEvents.AFTER_ENTITIES.register(this::onRenderWorld);
    }

    private static void sampleActiveResourcePackGrass(MinecraftClient client) {
        if (packSampled || client == null || client.getResourceManager() == null) return;
        packSampled = true;
        try {
            Identifier grassTopId = Identifier.of("minecraft", "textures/block/grass_block_top.png");
            Optional<Resource> res = client.getResourceManager().getResource(grassTopId);
            if (res.isPresent()) {
                try (InputStream is = res.get().getInputStream();
                     NativeImage img = NativeImage.read(is)) {
                    long sumR = 0, sumG = 0, sumB = 0, count = 0;
                    int w = img.getWidth();
                    int h = img.getHeight();
                    for (int y = 0; y < h; y++) {
                        for (int x = 0; x < w; x++) {
                            int abgr = img.getColor(x, y);
                            int a = (abgr >>> 24) & 0xFF;
                            if (a > 128) {
                                sumR += (abgr & 0xFF);
                                sumG += ((abgr >>> 8) & 0xFF);
                                sumB += ((abgr >>> 16) & 0xFF);
                                count++;
                            }
                        }
                    }
                    if (count > 0) {
                        packGrassMulR = MathHelper.clamp((sumR / (float) count) / 255.0f, 0.35f, 1.25f);
                        packGrassMulG = MathHelper.clamp((sumG / (float) count) / 255.0f, 0.35f, 1.25f);
                        packGrassMulB = MathHelper.clamp((sumB / (float) count) / 255.0f, 0.35f, 1.25f);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void ensureBladeTextures(MinecraftClient client) {
        if (texturesBuilt || client.getTextureManager() == null) return;
        texturesBuilt = true;

        int w = 128, h = 256;
        NativeImage silkImg = new NativeImage(w, h, false);
        NativeImage ribImg = new NativeImage(w, h, false);
        NativeImage meadowImg = new NativeImage(w, h, false);
        float cx = (w - 1) * 0.5f;
        float maxHalf = w * 0.5f - 6.0f;
        float feather = 2.8f;

        for (int y = 0; y != h; y++) {
            float t = 1.0f - (y / (float) (h - 1));
            float silkHalfW = maxHalf * (float) Math.pow(Math.max(0.0f, 1.0f - t), 1.35);
            float ribHalfW = maxHalf * (0.96f - 0.14f * t);
            int ribLum = (int) (232 + 23 * t);
            float meadowHalfW = maxHalf * (float) Math.pow(Math.max(0.0f, 1.0f - t), 0.72);
            float topAlpha = y < 6 ? (y / 6.0f) : 1.0f;

            for (int x = 0; x != w; x++) {
                float dist = Math.abs(x - cx);

                float sCov = MathHelper.clamp((silkHalfW + feather * 0.5f - dist) / feather, 0.0f, 1.0f) * topAlpha;
                if (sCov > 0.01f && x >= 3 && w - 3 > x) {
                    int a = (int) (sCov * 255.0f);
                    int glow = (int) (242 + 13 * Math.max(0.0f, 1.0f - dist / Math.max(1.0f, silkHalfW)));
                    silkImg.setColor(x, y, (a << 24) | (glow << 16) | (glow << 8) | glow);
                } else {
                    silkImg.setColor(x, y, 0x00000000);
                }

                float rCov = MathHelper.clamp((ribHalfW + feather * 0.5f - dist) / feather, 0.0f, 1.0f) * topAlpha;
                if (rCov > 0.01f && x >= 3 && w - 3 > x) {
                    int a = (int) (rCov * 255.0f);
                    int ribCenter = Math.min(255, ribLum + (int) (10 * Math.max(0.0f, 1.0f - dist / Math.max(1.0f, ribHalfW))));
                    ribImg.setColor(x, y, (a << 24) | (ribCenter << 16) | (ribCenter << 8) | ribCenter);
                } else {
                    ribImg.setColor(x, y, 0x00000000);
                }

                float mCov = MathHelper.clamp((meadowHalfW + feather * 0.5f - dist) / feather, 0.0f, 1.0f) * topAlpha;
                if (mCov > 0.01f && x >= 3 && w - 3 > x) {
                    int a = (int) (mCov * 255.0f);
                    int glow = (int) (240 + 15 * Math.max(0.0f, 1.0f - dist / Math.max(1.0f, meadowHalfW)));
                    meadowImg.setColor(x, y, (a << 24) | (glow << 16) | (glow << 8) | glow);
                } else {
                    meadowImg.setColor(x, y, 0x00000000);
                }
            }
        }
        client.getTextureManager().registerTexture(TEX_SILK, new NativeImageBackedTexture(silkImg));
        client.getTextureManager().registerTexture(TEX_RIBBON, new NativeImageBackedTexture(ribImg));
        client.getTextureManager().registerTexture(TEX_MEADOW, new NativeImageBackedTexture(meadowImg));

        // Load vanilla/pack short_grass.png smoothly upscaled for Classic Grass style!
        NativeImage classicImg = new NativeImage(128, 128, false);
        boolean loadedVanilla = false;
        if (client.getResourceManager() != null) {
            try {
                Optional<Resource> res = client.getResourceManager().getResource(Identifier.of("minecraft", "textures/block/short_grass.png"));
                if (res.isPresent()) {
                    try (InputStream is = res.get().getInputStream();
                         NativeImage src = NativeImage.read(is)) {
                        int sw = src.getWidth();
                        int sh = src.getHeight();
                        for (int y = 0; y < 128; y++) {
                            int sy = Math.min(sh - 1, (y * sh) / 128);
                            for (int x = 0; x < 128; x++) {
                                int sx = Math.min(sw - 1, (x * sw) / 128);
                                classicImg.setColor(x, y, src.getColor(sx, sy));
                            }
                        }
                        loadedVanilla = true;
                    }
                }
            } catch (Throwable ignored) {}
        }
        if (!loadedVanilla) {
            for (int y = 0; y < 128; y++) {
                for (int x = 0; x < 128; x++) {
                    classicImg.setColor(x, y, 0xFFFFFFFF);
                }
            }
        }
        client.getTextureManager().registerTexture(TEX_CLASSIC, new NativeImageBackedTexture(classicImg));
    }
    private void onClientTick(MinecraftClient client) {
        if (client.world == null || client.player == null) return;
        ensureBladeTextures(client);
        sampleActiveResourcePackGrass(client);
        DenseGrassConfig cfg = DenseGrassConfig.get();

        if (cfg.replaceVanillaGrass != lastReplaceVanilla) {
            lastReplaceVanilla = cfg.replaceVanillaGrass;
            if (client.worldRenderer != null) client.worldRenderer.reload();
        }

        if (!cfg.enabled) {
            bladeCount = 0;
            batchCount = 0;
            GRASS_BLOCKS_SET.clear();
            DIRTY_BLOCKS.clear();
            hasLivePlayer = false;
            return;
        }

        if (!DIRTY_BLOCKS.isEmpty()) {
            processDirtyBlocks(client.world, cfg);
        }

        playerSneaking = client.player.isSneaking();
        livePlayerX = (float) client.player.getX();
        livePlayerY = (float) client.player.getY();
        livePlayerZ = (float) client.player.getZ();
        hasLivePlayer = true;

        long now = client.world.getTime();
        if (!client.isPaused()) {
            updateLandingShockwave(client, now);
            if (cfg.footprints) {
                recordFootstep(client.world, client.player);
            }
            updateAudioAndParticles(client, cfg);
        }

        rebuildActivePushPool(client, now, cfg);

        int px = MathHelper.floor(client.player.getX());
        int py = MathHelper.floor(client.player.getY());
        int pz = MathHelper.floor(client.player.getZ());
        long cfgHash = hashConfig(cfg);

        if (rebuildTimer > 0) rebuildTimer--;
        boolean moved = Math.abs(px - lastCenterX) >= 8 || Math.abs(py - lastCenterY) >= 5 || Math.abs(pz - lastCenterZ) >= 8;

        if (dirtyFlag || cfgHash != lastConfigHash || (rebuildTimer == 0 && moved)) {
            buildGrassField(client.world, px, py, pz, cfg);
            lastCenterX = px;
            lastCenterY = py;
            lastCenterZ = pz;
            lastConfigHash = cfgHash;
            dirtyFlag = false;
            rebuildTimer = 24;
        }
    }

    private void rebuildActivePushPool(MinecraftClient client, long now, DenseGrassConfig cfg) {
        activePushCount = 0;
        pushMinX = livePlayerX - 1.5f;
        pushMaxX = livePlayerX + 1.5f;
        pushMinZ = livePlayerZ - 1.5f;
        pushMaxZ = livePlayerZ + 1.5f;
        if (!cfg.footprints) return;

        float recTicks = Math.max(10.0f, cfg.footprintsDuration * 20.0f);
        float pathRad = 0.88f;
        for (int step = 1; step <= MAX_TRAIL && activePushCount < MAX_ACTIVE_PUSH; step++) {
            int t = (trailIdx - step + MAX_TRAIL) % MAX_TRAIL;
            long age = now - TR_TICK[t];
            if (TR_TICK[t] == 0 || 0 > age || age > recTicks) continue;
            float ratio = age / recTicks;
            float life = ratio < 0.72f ? 1.0f : (1.0f - (ratio - 0.72f) / 0.28f);
            pushActive(TR_X[t], TR_Y[t], TR_Z[t], TR_DX[t], TR_DZ[t], pathRad, life, (byte) 1);
        }

        Box scan = client.player.getBoundingBox().expand(10.0, 3.0, 10.0);
        for (Entity e : client.world.getOtherEntities(client.player, scan)) {
            if (e instanceof LivingEntity le && le.isAlive()) {
                float rad = MathHelper.clamp(le.getWidth() * 0.78f + 0.25f, 0.50f, 1.30f);
                pushActive(le.getX(), le.getY(), le.getZ(), 0f, 0f, rad, 1.0f, (byte) 0);
                if (!client.isPaused() && (now % 3 == 0) && le.getVelocity().horizontalLengthSquared() > 0.0004) {
                    recordEntityTrail(le.getX(), le.getY(), le.getZ(), rad, now);
                }
            } else if (e instanceof ItemEntity ie) {
                float rad = 0.52f;
                pushActive(ie.getX(), ie.getY(), ie.getZ(), 0f, 0f, rad, 1.0f, (byte) 0);
                if (!client.isPaused() && (now % 2 == 0) && (ie.age <= 25 || ie.getVelocity().lengthSquared() > 0.0005)) {
                    recordEntityTrail(ie.getX(), ie.getY(), ie.getZ(), rad, now);
                }
            }
        }

        for (int m = 0; m != MAX_IMPULSE && activePushCount < MAX_ACTIVE_PUSH; m++) {
            long age = now - IMP_TICK[m];
            float dur = IMP_DUR[m];
            if (IMP_TICK[m] == 0 || 0 > age || age > dur) continue;
            float life = 1.0f - (age / dur);
            float curve = life * life * (3.0f - 2.0f * life);
            pushActive(IMP_X[m], IMP_Y[m], IMP_Z[m], 0f, 0f, IMP_RAD[m], curve * IMP_POW[m], (byte) 0);
        }

        float entRecTicks = 80.0f;
        for (int step = 1; step <= MAX_ENT_TRAIL && activePushCount < MAX_ACTIVE_PUSH; step++) {
            int et = (entTrailIdx - step + MAX_ENT_TRAIL) % MAX_ENT_TRAIL;
            long age = now - ETR_TICK[et];
            if (ETR_TICK[et] == 0 || 0 > age || age > entRecTicks) continue;
            float life = 1.0f - (age / entRecTicks);
            float smoothLife = life * life * (3.0f - 2.0f * life);
            pushActive(ETR_X[et], ETR_Y[et], ETR_Z[et], 0f, 0f, ETR_R[et], smoothLife, (byte) 0);
        }
    }

    private void pushActive(double x, double y, double z, float dx, float dz, float rad, float str, byte type) {
        if (activePushCount >= MAX_ACTIVE_PUSH) return;
        int i = activePushCount++;
        float fx = (float) x, fz = (float) z;
        AP_X[i] = fx;
        AP_Y[i] = (float) y;
        AP_Z[i] = fz;
        AP_DX[i] = dx;
        AP_DZ[i] = dz;
        AP_RAD[i] = rad;
        AP_RAD_SQ[i] = rad * rad;
        AP_STR[i] = str;
        AP_TYPE[i] = type;
        if (fx - rad < pushMinX) pushMinX = fx - rad;
        if (fx + rad > pushMaxX) pushMaxX = fx + rad;
        if (fz - rad < pushMinZ) pushMinZ = fz - rad;
        if (fz + rad > pushMaxZ) pushMaxZ = fz + rad;
    }

    private void updateLandingShockwave(MinecraftClient client, long now) {
        if (!client.player.isOnGround()) {
            if (client.player.fallDistance > peakFallDist) {
                peakFallDist = client.player.fallDistance;
            }
        } else if (!wasOnGround && peakFallDist > 0.6f) {
            float shockRad = MathHelper.clamp(1.6f + peakFallDist * 0.35f, 1.6f, 4.0f);
            float shockPow = MathHelper.clamp(1.0f + peakFallDist * 0.22f, 1.0f, 2.0f);
            IMP_X[impIdx] = (float) client.player.getX();
            IMP_Y[impIdx] = (float) client.player.getY();
            IMP_Z[impIdx] = (float) client.player.getZ();
            IMP_RAD[impIdx] = shockRad;
            IMP_POW[impIdx] = shockPow;
            IMP_TICK[impIdx] = now;
            IMP_DUR[impIdx] = 28.0f;
            impIdx = (impIdx + 1) % MAX_IMPULSE;
            peakFallDist = 0.0f;
        } else {
            peakFallDist = 0.0f;
        }
        wasOnGround = client.player.isOnGround();
    }

    private void recordEntityTrail(double x, double y, double z, float radius, long tick) {
        ETR_X[entTrailIdx] = (float) x;
        ETR_Y[entTrailIdx] = (float) y;
        ETR_Z[entTrailIdx] = (float) z;
        ETR_R[entTrailIdx] = radius;
        ETR_TICK[entTrailIdx] = tick;
        entTrailIdx = (entTrailIdx + 1) % MAX_ENT_TRAIL;
    }

    private void updateAudioAndParticles(MinecraftClient client, DenseGrassConfig cfg) {
        BlockPos pos = client.player.getBlockPos();

        // Walking Sound
        if (cfg.grassWalkingSound > 0.005f) {
            if (client.player.isOnGround() && client.player.getVelocity().horizontalLengthSquared() > 0.002) {
                if (hasDenseGrassAt(pos) && client.world.random.nextInt(6) == 0) {
                    float pitch = 0.85f + client.world.random.nextFloat() * 0.3f;
                    client.world.playSound(client.player, pos,
                        SoundEvents.BLOCK_AZALEA_LEAVES_STEP, SoundCategory.AMBIENT,
                        cfg.grassWalkingSound, pitch);
                }
            }
        }

        // Moving Wind Rustle Sound
        if (cfg.grassMovingSound > 0.005f && cfg.moveStrength > 0.25f) {
            if (hasDenseGrassAt(pos) && client.world.random.nextInt(28) == 0) {
                float pitch = 0.75f + client.world.random.nextFloat() * 0.25f;
                client.world.playSound(client.player, pos,
                    SoundEvents.BLOCK_GRASS_STEP, SoundCategory.AMBIENT,
                    cfg.grassMovingSound * 0.65f, pitch);
            }
        }

        // Vibe-aware Grass Particles
        if (cfg.grassParticles) {
            if (cfg.moveStrength > 0.35f && client.world.random.nextInt(14) == 0) {
                double rx = client.player.getX() + (client.world.random.nextDouble() - 0.5) * 10.0;
                double ry = client.player.getY() + 0.3 + client.world.random.nextDouble() * 0.9;
                double rz = client.player.getZ() + (client.world.random.nextDouble() - 0.5) * 10.0;
                BlockPos checkPos = BlockPos.ofFloored(rx, ry, rz);
                if (hasDenseGrassAt(checkPos.down())) {
                    if (cfg.grassVibe == GrassVibe.AUTUMN) {
                        client.world.addParticle(ParticleTypes.CHERRY_LEAVES, rx, ry, rz, 0.06, -0.02, 0.04);
                    } else if (cfg.grassVibe == GrassVibe.WINTERED) {
                        client.world.addParticle(ParticleTypes.SNOWFLAKE, rx, ry, rz, 0.04, -0.015, 0.03);
                    } else if (cfg.grassVibe == GrassVibe.SPRING) {
                        client.world.addParticle(ParticleTypes.SPORE_BLOSSOM_AIR, rx, ry, rz, 0.03, 0.01, 0.03);
                    } else {
                        client.world.addParticle(DIRT_DUST, rx, ry, rz, 0.08 * cfg.moveStrength, 0.015, 0.05 * cfg.moveStrength);
                    }
                }
            }

            if (client.player.isSprinting() && client.player.isOnGround() && hasDenseGrassAt(pos)) {
                client.world.addParticle(DIRT_DUST,
                    client.player.getX() + (client.world.random.nextDouble() - 0.5) * 0.4,
                    client.player.getY() + 0.15,
                    client.player.getZ() + (client.world.random.nextDouble() - 0.5) * 0.4,
                    0.0, 0.04, 0.0);
                if (client.world.isRaining()) {
                    client.world.addParticle(ParticleTypes.SPLASH,
                        client.player.getX() + (client.world.random.nextDouble() - 0.5) * 0.5,
                        client.player.getY() + 0.35,
                        client.player.getZ() + (client.world.random.nextDouble() - 0.5) * 0.5,
                        0.0, 0.08, 0.0);
                }
            }
        }
    }
    private void processDirtyBlocks(World world, DenseGrassConfig cfg) {
        Long[] changedKeys = DIRTY_BLOCKS.toArray(new Long[0]);
        DIRTY_BLOCKS.clear();
        if (changedKeys.length == 0) return;

        int writeIdx = 0;
        for (int i = 0; i < bladeCount; i++) {
            long key = B_BLOCK_KEY[i];
            boolean hit = false;
            for (long ck : changedKeys) {
                if (key == ck) {
                    hit = true;
                    break;
                }
            }
            if (!hit) {
                if (writeIdx != i) {
                    copyBlade(i, writeIdx);
                }
                writeIdx++;
            }
        }
        bladeCount = writeIdx;

        int targetPerBlock = MathHelper.clamp(cfg.strandsPerBlock, 8, 220);
        boolean isWild = cfg.grassStyle == GrassStyle.MEADOW;
        boolean isBand = cfg.grassStyle == GrassStyle.RIBBON;
        boolean isClassic = cfg.grassStyle == GrassStyle.CLASSIC;
        float varNorm = MathHelper.clamp((cfg.heightVariance - 1.0f) / 99.0f, 0.0f, 1.0f);

        float reach = MathHelper.clamp(cfg.tipColor, 0.0f, 0.80f);
        float lockEnd = 1.0f - reach;
        float preM1 = lockEnd >= 0.36f ? 0.0f : (float) Math.pow((0.36f - lockEnd) / Math.max(0.01f, reach), 1.15);
        float preM2 = lockEnd >= 0.72f ? 0.0f : (float) Math.pow((0.72f - lockEnd) / Math.max(0.01f, reach), 1.15);
        float tint = MathHelper.clamp(cfg.grassColor, -1.0f, 1.0f);

        for (long ck : changedKeys) {
            GRASS_BLOCKS_SET.remove(ck);
            int bx = BlockPos.unpackLongX(ck);
            int by = BlockPos.unpackLongY(ck);
            int bz = BlockPos.unpackLongZ(ck);
            if (!world.isChunkLoaded(bx >> 4, bz >> 4)) continue;
            if (!isValidGrassSurface(world, bx, by, bz)) continue;
            populateContinuousSurface(world, bx, by, bz, bx + 0.5f, bz + 0.5f, targetPerBlock, isWild, isBand, isClassic, varNorm, preM1, preM2, tint, cfg);
        }
        rebuildBatches();
    }

    private static void rebuildBatches() {
        batchCount = 0;
        if (bladeCount == 0) return;
        int start = 0;
        long curKey = B_BLOCK_KEY[0];
        for (int i = 1; i < bladeCount; i++) {
            if (B_BLOCK_KEY[i] != curKey || (i - start) >= 120) {
                addBatch(start, i);
                start = i;
                curKey = B_BLOCK_KEY[i];
            }
        }
        addBatch(start, bladeCount);
    }

    private static void addBatch(int start, int end) {
        if (batchCount >= MAX_BATCHES) return;
        int mid = (start + end) >>> 1;
        BAT_X[batchCount] = B_X[mid];
        BAT_Z[batchCount] = B_Z[mid];
        BAT_START[batchCount] = start;
        BAT_END[batchCount] = end;
        batchCount++;
    }

    private void copyBlade(int src, int dst) {
        B_X[dst] = B_X[src];
        B_Y[dst] = B_Y[src];
        B_Z[dst] = B_Z[src];
        B_H[dst] = B_H[src];
        B_W[dst] = B_W[src];
        B_SIN[dst] = B_SIN[src];
        B_COS[dst] = B_COS[src];
        B_LEAN[dst] = B_LEAN[src];
        B_PHASE[dst] = B_PHASE[src];
        B_R0[dst] = B_R0[src];
        B_G0[dst] = B_G0[src];
        B_B0[dst] = B_B0[src];
        B_R1[dst] = B_R1[src];
        B_G1[dst] = B_G1[src];
        B_B1[dst] = B_B1[src];
        B_M1[dst] = B_M1[src];
        B_M2[dst] = B_M2[src];
        B_MIN_X[dst] = B_MIN_X[src];
        B_MAX_X[dst] = B_MAX_X[src];
        B_MIN_Z[dst] = B_MIN_Z[src];
        B_MAX_Z[dst] = B_MAX_Z[src];
        B_SKY_L[dst] = B_SKY_L[src];
        B_BLK_L[dst] = B_BLK_L[src];
        B_BLOCK_KEY[dst] = B_BLOCK_KEY[src];
    }

    private void recordFootstep(World world, LivingEntity player) {
        double x = player.getX();
        double z = player.getZ();
        double dSq = (x - prevStepX) * (x - prevStepX) + (z - prevStepZ) * (z - prevStepZ);
        if (0.0225 > dSq) return;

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
    private static void buildGrassField(World world, int cx, int cy, int cz, DenseGrassConfig cfg) {
        bladeCount = 0;
        batchCount = 0;
        GRASS_BLOCKS_SET.clear();
        int radius = MathHelper.clamp(cfg.viewRadiusBlocks, 16, 80);
        int radSq = radius * radius;
        int targetPerBlock = MathHelper.clamp(cfg.strandsPerBlock, 8, 220);
        boolean isWild = cfg.grassStyle == GrassStyle.MEADOW;
        boolean isBand = cfg.grassStyle == GrassStyle.RIBBON;
        boolean isClassic = cfg.grassStyle == GrassStyle.CLASSIC;
        float varNorm = MathHelper.clamp((cfg.heightVariance - 1.0f) / 99.0f, 0.0f, 1.0f);

        float reach = MathHelper.clamp(cfg.tipColor, 0.0f, 0.80f);
        float lockEnd = 1.0f - reach;
        float preM1 = lockEnd >= 0.36f ? 0.0f : (float) Math.pow((0.36f - lockEnd) / Math.max(0.01f, reach), 1.15);
        float preM2 = lockEnd >= 0.72f ? 0.0f : (float) Math.pow((0.72f - lockEnd) / Math.max(0.01f, reach), 1.15);
        float tint = MathHelper.clamp(cfg.grassColor, -1.0f, 1.0f);

        for (int r = 0; r <= radius; r++) {
            for (int ox = -r; ox <= r; ox++) {
                for (int oz = -r; oz <= r; oz++) {
                    if (Math.max(Math.abs(ox), Math.abs(oz)) != r) continue;
                    int distSq = ox * ox + oz * oz;
                    if (distSq > radSq) continue;

                    int bx = cx + ox;
                    int bz = cz + oz;
                    if (!world.isChunkLoaded(bx >> 4, bz >> 4)) continue;

                    int foundLayers = 0;
                    for (int dy = 20; dy >= -20; dy--) {
                        int by = cy + dy;
                        if (!isValidGrassSurface(world, bx, by, bz)) continue;
                        foundLayers++;
                        if (foundLayers > 2) break;

                        populateContinuousSurface(world, bx, by, bz, cx + 0.5f, cz + 0.5f, targetPerBlock, isWild, isBand, isClassic, varNorm, preM1, preM2, tint, cfg);
                        if (bladeCount >= MAX_BLADES) {
                            rebuildBatches();
                            return;
                        }
                    }
                }
            }
        }
        rebuildBatches();
    }

    private static void populateContinuousSurface(World world, int bx, int by, int bz, float centerX, float centerZ,
                                                  int targetPerBlock, boolean isWild, boolean isBand, boolean isClassic, float varNorm,
                                                  float preM1, float preM2, float tint, DenseGrassConfig cfg) {
        long groundKey = BlockPos.asLong(bx, by, bz);
        GRASS_BLOCKS_SET.add(groundKey);

        MUT_POS.set(bx, by + 1, bz);
        boolean hasPetals = world.getBlockState(MUT_POS).isOf(Blocks.PINK_PETALS);
        int rawCount = isClassic ? Math.max(4, targetPerBlock / 7) : targetPerBlock;
        int count = hasPetals ? Math.max(4, rawCount / 3) : rawCount;
        long blockHash = hashBlock(bx, by, bz);

        MUT_POS.set(bx, by, bz);
        int grassCol = BiomeColors.getGrassColor(world, MUT_POS);
        float groundR = MathHelper.clamp((((grassCol >> 16) & 0xFF) / 255.0f) * packGrassMulR, 0.0f, 1.0f);
        float groundG = MathHelper.clamp((((grassCol >> 8) & 0xFF) / 255.0f) * packGrassMulG, 0.0f, 1.0f);
        float groundB = MathHelper.clamp(((grassCol & 0xFF) / 255.0f) * packGrassMulB, 0.0f, 1.0f);

        // Full spectrum of grass_block_top shades
        float paletteR = groundR;
        float paletteG = groundG;
        float paletteB = groundB;
        if (tint < 0.0f) {
            float u = -tint;
            if (u <= 0.5f) {
                float f = u * 2.0f;
                paletteR = MathHelper.lerp(f, groundR, 0.16f);
                paletteG = MathHelper.lerp(f, groundG, 0.44f);
                paletteB = MathHelper.lerp(f, groundB, 0.12f);
            } else {
                float f = (u - 0.5f) * 2.0f;
                paletteR = MathHelper.lerp(f, 0.16f, 0.06f);
                paletteG = MathHelper.lerp(f, 0.44f, 0.24f);
                paletteB = MathHelper.lerp(f, 0.12f, 0.05f);
            }
        } else if (tint > 0.0f) {
            if (tint <= 0.5f) {
                float f = tint * 2.0f;
                paletteR = MathHelper.lerp(f, groundR, 0.34f);
                paletteG = MathHelper.lerp(f, groundG, 0.80f);
                paletteB = MathHelper.lerp(f, groundB, 0.18f);
            } else {
                float f = (tint - 0.5f) * 2.0f;
                paletteR = MathHelper.lerp(f, 0.34f, 0.58f);
                paletteG = MathHelper.lerp(f, 0.80f, 0.94f);
                paletteB = MathHelper.lerp(f, 0.18f, 0.22f);
            }
        }

        // Apply Grass Vibe seasonal tint on upper tip
        float tipR = paletteR, tipG = paletteG, tipB = paletteB;
        if (cfg.grassVibe == GrassVibe.AUTUMN) {
            tipR = MathHelper.lerp(0.68f, paletteR, 0.86f);
            tipG = MathHelper.lerp(0.68f, paletteG, 0.52f);
            tipB = MathHelper.lerp(0.68f, paletteB, 0.14f);
        } else if (cfg.grassVibe == GrassVibe.WINTERED) {
            tipR = MathHelper.lerp(0.55f, paletteR, 0.78f);
            tipG = MathHelper.lerp(0.55f, paletteG, 0.86f);
            tipB = MathHelper.lerp(0.55f, paletteB, 0.90f);
        } else if (cfg.grassVibe == GrassVibe.SPRING) {
            tipR = MathHelper.lerp(0.45f, paletteR, 0.42f);
            tipG = MathHelper.lerp(0.45f, paletteG, 0.92f);
            tipB = MathHelper.lerp(0.45f, paletteB, 0.24f);
        }

        // Grass Uniformity blends upper color with ground surface color
        float unif = MathHelper.clamp(cfg.grassUniformity, 0.0f, 1.0f);
        tipR = MathHelper.lerp(unif * 0.45f, tipR, groundR);
        tipG = MathHelper.lerp(unif * 0.45f, tipG, groundG);
        tipB = MathHelper.lerp(unif * 0.45f, tipB, groundB);

        MUT_POS.set(bx, by + 1, bz);
        byte skyL = (byte) world.getLightLevel(LightType.SKY, MUT_POS);
        byte blkL = (byte) world.getLightLevel(LightType.BLOCK, MUT_POS);
        float shade = 0.84f + (skyL / 15.0f) * 0.16f;
        float rootMul = 1.0f - MathHelper.clamp(cfg.grassRoot, 0.0f, 1.00f);

        boolean blkW = isBlockedSide(world, bx - 1, by + 1, bz);
        boolean blkE = isBlockedSide(world, bx + 1, by + 1, bz);
        boolean blkN = isBlockedSide(world, bx, by + 1, bz - 1);
        boolean blkS = isBlockedSide(world, bx, by + 1, bz + 1);

        for (int b = 0; b != count; b++) {
            if (bladeCount >= MAX_BLADES) return;
            long s = mix(blockHash, (b + 1L) * 2654435761L);

            float localX = nextFloat(s, 1);
            float localZ = nextFloat(s, 2);
            float wx = bx + localX;
            float wz = bz + localZ;

            if ((blkW && localX < 0.05f) || (blkE && localX > 0.95f) || (blkN && localZ < 0.05f) || (blkS && localZ > 0.95f)) {
                continue;
            }

            float dx = wx - centerX;
            float dz = wz - centerZ;
            float exactDist = MathHelper.sqrt(dx * dx + dz * dz);
            float keepProb = exactDist <= 14.0f ? 1.0f : Math.max(0.14f, 1.0f - (exactDist - 14.0f) / 26.0f);
            if (keepProb < 0.999f && nextFloat(s, 14) > keepProb) continue;

            float ang = nextFloat(s, 4) * 6.283185f;
            float continuousNoise = organicNoise2D(wx * 0.21f, wz * 0.21f) + (nextFloat(s, 11) - 0.5f) * 0.24f;
            float waveScale = 1.0f + (continuousNoise - 0.5f) * (varNorm * 2.2f);
            float baseH = (isClassic ? (0.68f + nextFloat(s, 5) * 0.26f) : (0.46f + nextFloat(s, 5) * 0.20f)) * Math.max(0.18f, waveScale);
            float wMult = 1.0f;
            float extraLean = 0.0f;

            if (varNorm > 0.05f && 0.16f > nextFloat(s, 6)) {
                baseH *= (1.22f + nextFloat(s, 7) * (varNorm * 1.55f));
                wMult *= 1.12f;
                extraLean = 0.14f + nextFloat(s, 8) * 0.14f;
            }
            if (isWild) baseH *= (1.15f + nextFloat(s, 13) * 0.25f);

            float baseW = isClassic ? 0.34f : (isBand ? 0.072f : (isWild ? 0.060f : 0.066f));
            float lean = (isClassic ? 0.06f : (isWild ? 0.24f : (isBand ? 0.12f : 0.18f))) + nextFloat(s, 9) * 0.16f + extraLean;
            float pad = isClassic ? 0.22f : Math.max(0.035f, (baseW * cfg.strandWidth * wMult) * 0.75f);

            float shadeVar = nextFloat(s, 12);
            float bladeShade = MathHelper.lerp(unif * 0.65f, 0.90f + shadeVar * 0.18f, 1.0f);

            int idx = bladeCount++;
            B_X[idx] = wx;
            B_Y[idx] = by + 0.96f;
            B_Z[idx] = wz;
            B_H[idx] = baseH * cfg.strandHeight;
            B_W[idx] = baseW * cfg.strandWidth * wMult;
            B_SIN[idx] = MathHelper.sin(ang);
            B_COS[idx] = MathHelper.cos(ang);
            B_LEAN[idx] = lean;
            B_PHASE[idx] = nextFloat(s, 10) * 6.283185f;
            B_M1[idx] = preM1;
            B_M2[idx] = preM2;
            B_SKY_L[idx] = skyL;
            B_BLK_L[idx] = blkL;

            B_R0[idx] = MathHelper.clamp(groundR * rootMul * shade * bladeShade, 0.0f, 1.0f);
            B_G0[idx] = MathHelper.clamp(groundG * rootMul * shade * bladeShade, 0.0f, 1.0f);
            B_B0[idx] = MathHelper.clamp(groundB * rootMul * shade * bladeShade, 0.0f, 1.0f);

            B_R1[idx] = MathHelper.clamp(tipR * shade * bladeShade, 0.0f, 1.0f);
            B_G1[idx] = MathHelper.clamp(tipG * shade * bladeShade, 0.0f, 1.0f);
            B_B1[idx] = MathHelper.clamp(tipB * shade * bladeShade, 0.0f, 1.0f);
            B_MIN_X[idx] = blkW ? bx + pad : bx - 2.0f;
            B_MAX_X[idx] = blkE ? bx + 1.0f - pad : bx + 3.0f;
            B_MIN_Z[idx] = blkN ? bz + pad : bz - 2.0f;
            B_MAX_Z[idx] = blkS ? bz + 1.0f - pad : bz + 3.0f;
            B_BLOCK_KEY[idx] = groundKey;
        }
    }

    private static float organicNoise2D(float x, float z) {
        float wx = x + 0.65f * valueNoise(x * 0.73f + 11.3f, z * 0.73f - 5.7f);
        float wz = z + 0.65f * valueNoise(x * 0.73f - 8.1f, z * 0.73f + 14.9f);
        float n1 = valueNoise(wx, wz);
        float n2 = valueNoise(wx * 2.13f + 3.7f, wz * 2.13f - 9.2f);
        return n1 * 0.70f + n2 * 0.30f;
    }

    private static float valueNoise(float x, float z) {
        int ix = MathHelper.floor(x);
        int iz = MathHelper.floor(z);
        float fx = x - ix;
        float fz = z - iz;
        float ux = fx * fx * (3.0f - 2.0f * fx);
        float uz = fz * fz * (3.0f - 2.0f * fz);
        float a = hashFloat(ix, 31, iz);
        float b = hashFloat(ix + 1, 31, iz);
        float c = hashFloat(ix, 31, iz + 1);
        float d = hashFloat(ix + 1, 31, iz + 1);
        return MathHelper.lerp(uz, MathHelper.lerp(ux, a, b), MathHelper.lerp(ux, c, d));
    }

    private static boolean isBlockedSide(World world, int x, int y, int z) {
        MUT_POS.set(x, y, z);
        BlockState st = world.getBlockState(MUT_POS);
        if (st.isAir()) return false;
        if (!st.getFluidState().isEmpty()) return true;
        return !st.getCollisionShape(world, MUT_POS).isEmpty();
    }

    private static boolean isValidGrassSurface(World world, int bx, int y, int bz) {
        MUT_POS.set(bx, y, bz);
        BlockState ground = world.getBlockState(MUT_POS);
        if (!ground.isOf(Blocks.GRASS_BLOCK) && !ground.isOf(Blocks.MOSS_BLOCK)) return false;

        MUT_POS.set(bx, y + 1, bz);
        if (world.getLightLevel(LightType.SKY, MUT_POS) == 0 && !world.isSkyVisible(MUT_POS)) return false;
        BlockState above = world.getBlockState(MUT_POS);
        if (!above.getFluidState().isEmpty()) return false;
        return above.isAir() || above.isOf(Blocks.SHORT_GRASS) || above.isOf(Blocks.TALL_GRASS)
                || above.isOf(Blocks.FERN) || above.isOf(Blocks.LARGE_FERN) || above.isOf(Blocks.PINK_PETALS);
    }
    private void onRenderWorld(WorldRenderContext context) {
        DenseGrassConfig cfg = DenseGrassConfig.get();
        if (!cfg.enabled || batchCount == 0 || context.world() == null || context.camera() == null) return;

        Vec3d cam = context.camera().getPos();
        float camX = (float) cam.x, camY = (float) cam.y, camZ = (float) cam.z;
        Vector3f look = context.camera().getHorizontalPlane();
        float lookX = look.x, lookZ = look.z;

        float maxR = MathHelper.clamp(cfg.viewRadiusBlocks, 16, 80);
        float maxRSq = maxR * maxR;
        float fadeSq = (maxR * 0.80f) * (maxR * 0.80f);

        float tickDelta = context.tickCounter().getTickDelta(false);
        long nowTick = context.world().getTime();
        float tSec = (nowTick + tickDelta) * 0.05f;
        float skyDarkness = context.world().getSkyBrightness(tickDelta);
        boolean isRaining = context.world().isRaining();

        float speed = cfg.moveSpeed * 2.8f;
        float strength = cfg.moveStrength + (isRaining ? 0.14f : 0.0f);
        boolean doPush = cfg.footprints && (activePushCount > 0 || hasLivePlayer);
        float pClearRad = playerSneaking ? 1.05f : 0.85f;
        float pClearRadSq = pClearRad * pClearRad;
        int styleId = cfg.grassStyle == GrassStyle.RIBBON ? 0 : (cfg.grassStyle == GrassStyle.TAPERED ? 1 : (cfg.grassStyle == GrassStyle.MEADOW ? 2 : 3));

        // 4 Wind Modes with continuous non-stopping whole-blade arc sway (zero dead-calm, zero spiky jitter!)
        float baseWindAngle = 0.55f + MathHelper.sin(tSec * 0.11f) * 0.30f;
        float baseWindDirX = MathHelper.cos(baseWindAngle);
        float baseWindDirZ = MathHelper.sin(baseWindAngle);

        float waveFreq = cfg.grassWind == WindMode.CARPET_SWEEP ? 0.16f : (cfg.grassWind == WindMode.HARSH_WIND ? 0.42f : 0.28f);
        float wavePower = cfg.grassWind == WindMode.SMOOTH_WIND ? 0.38f : (cfg.grassWind == WindMode.HARSH_WIND ? 0.88f : (cfg.grassWind == WindMode.CARPET_SWEEP ? 0.72f : 0.62f));
        float breezePower = cfg.grassWind == WindMode.SMOOTH_WIND ? 0.14f : (cfg.grassWind == WindMode.HARSH_WIND ? 0.24f : (cfg.grassWind == WindMode.CARPET_SWEEP ? 0.12f : 0.18f));
        float tWave = tSec * speed * 1.15f;
        float tBreeze = tSec * (1.25f + cfg.moveSpeed * 1.45f);

        Identifier activeTex = styleId == 0 ? TEX_RIBBON : (styleId == 1 ? TEX_SILK : (styleId == 2 ? TEX_MEADOW : TEX_CLASSIC));

        MatrixStack matrices = context.matrixStack();
        matrices.push();
        matrices.translate(-camX, -camY, -camZ);
        Matrix4f mat = matrices.peek().getPositionMatrix();

        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderTexture(0, activeTex);
        GlStateManager._texParameter(GlConst.GL_TEXTURE_2D, GlConst.GL_TEXTURE_WRAP_S, GlConst.GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GlConst.GL_TEXTURE_2D, GlConst.GL_TEXTURE_WRAP_T, GlConst.GL_CLAMP_TO_EDGE);
        int texFilter = styleId == 3 ? GlConst.GL_NEAREST : GlConst.GL_LINEAR;
        GlStateManager._texParameter(GlConst.GL_TEXTURE_2D, GlConst.GL_TEXTURE_MIN_FILTER, texFilter);
        GlStateManager._texParameter(GlConst.GL_TEXTURE_2D, GlConst.GL_TEXTURE_MAG_FILTER, texFilter);
        RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);

        BufferBuilder buf = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
        int drawn = 0;

        for (int bIdx = 0; bIdx != batchCount; bIdx++) {
            float bdx = BAT_X[bIdx] - camX;
            float bdz = BAT_Z[bIdx] - camZ;
            float bDistSq = bdx * bdx + bdz * bdz;
            if (bDistSq > maxRSq + 4.0f) continue;

            float bDot = bdx * lookX + bdz * lookZ;
            if (bDistSq > 9.0f && bDot < -1.8f) continue;
            if (bDistSq > 64.0f && (bDot * bDot) < bDistSq * 0.25f && bDot < 0.0f) continue;

            int start = BAT_START[bIdx];
            int end = BAT_END[bIdx];
            int batchLod = bDistSq > 49.0f ? 2 : (bDistSq > 14.0f ? 1 : 0);

            for (int i = start; i != end; i++) {
                float bx = B_X[i], bz = B_Z[i];
                float dx = bx - camX, dz = bz - camZ;
                float distSq = dx * dx + dz * dz;
                if (distSq > maxRSq) continue;

                float h = B_H[i];
                if (distSq > fadeSq) {
                    h *= Math.max(0.05f, 1.0f - (distSq - fadeSq) / (maxRSq - fadeSq));
                }

                float by = B_Y[i], w = B_W[i], sinA = B_SIN[i], cosA = B_COS[i];

                // 1. Traveling Wind Wave
                float flowCurve = MathHelper.sin(bx * 0.07f + bz * 0.05f) * 1.1f;
                float axis = (bx * baseWindDirX + bz * baseWindDirZ) * waveFreq + flowCurve;
                float swell = 0.5f + 0.5f * MathHelper.sin(axis - tWave);
                float gustPush = (swell * swell) * (strength * wavePower);

                // 2. Continuous Living Whole-Blade Sway (never stops between waves, smooth arc without spiky tip jitter!)
                float swayPhase = tBreeze + B_PHASE[i] + (bx * 0.35f - bz * 0.35f);
                float swayAmp = strength * breezePower * h;
                float swayX = MathHelper.sin(swayPhase) * swayAmp;
                float swayZ = MathHelper.cos(swayPhase * 0.83f + 0.7f) * swayAmp;

                float steadyLean = strength * 0.24f;
                float totalWind = steadyLean + gustPush;
                float bendX = (cosA * B_LEAN[i] * 0.55f + totalWind * baseWindDirX) * h + swayX;
                float bendZ = (sinA * B_LEAN[i] * 0.55f + totalWind * baseWindDirZ) * h + swayZ;
                float squash = Math.min(0.42f, totalWind * 0.30f + (isRaining ? 0.08f : 0.0f));

                float skyLvl = (B_SKY_L[i] / 15.0f) * skyDarkness;
                float blkLvl = B_BLK_L[i] / 15.0f;
                float rawL = skyLvl > blkLvl ? skyLvl : blkLvl;
                float lightMul = 0.18f + 0.82f * rawL;

                float r0 = B_R0[i] * lightMul;
                float g0 = B_G0[i] * lightMul;
                float b0 = B_B0[i] * lightMul;
                float r1 = B_R1[i] * lightMul;
                float g1c = B_G1[i] * lightMul;
                float b1 = B_B1[i] * lightMul;

                if (doPush && bx >= pushMinX && bx <= pushMaxX && bz >= pushMinZ && bz <= pushMaxZ) {
                    if (hasLivePlayer && 9.0f > distSq && 1.4f > Math.abs(by - livePlayerY)) {
                        float px = bx - livePlayerX, pz = bz - livePlayerZ;
                        float pDistSq = px * px + pz * pz;
                        if (pClearRadSq > pDistSq) {
                            float dist = Math.max(0.03f, MathHelper.sqrt(pDistSq));
                            float pRatio = 1.0f - (dist / pClearRad);
                            float smoothP = pRatio * pRatio * (3.0f - 2.0f * pRatio);
                            float clearOffset = (pClearRad - dist) + h * 0.58f * smoothP;
                            bendX = (px / dist) * clearOffset;
                            bendZ = (pz / dist) * clearOffset;
                            squash = Math.max(squash, 0.35f + smoothP * 0.37f);
                        }
                    }

                    for (int p = 0; p != activePushCount; p++) {
                        float px = bx - AP_X[p], pz = bz - AP_Z[p];
                        float pDistSq = px * px + pz * pz;
                        if (AP_RAD_SQ[p] > pDistSq && 1.3f > Math.abs(by - AP_Y[p])) {
                            float dist = Math.max(0.04f, MathHelper.sqrt(pDistSq));
                            float rad = AP_RAD[p];
                            float ratio = 1.0f - (dist / rad);
                            float life = AP_STR[p];
                            float smooth = ratio * ratio * (3.0f - 2.0f * ratio) * life;

                            if (AP_TYPE[p] == 1) {
                                float side = (px * AP_DZ[p] - pz * AP_DX[p]) >= 0.0f ? 1.0f : -1.0f;
                                float outX = -AP_DZ[p] * side * 0.85f + (px / dist) * 0.52f;
                                float outZ = AP_DX[p] * side * 0.85f + (pz / dist) * 0.52f;
                                float outLen = Math.max(0.01f, MathHelper.sqrt(outX * outX + outZ * outZ));
                                float clearDist = ((rad - dist) + h * 0.55f) * life;

                                bendX = MathHelper.lerp(life, bendX, (outX / outLen) * clearDist);
                                bendZ = MathHelper.lerp(life, bendZ, (outZ / outLen) * clearDist);
                                squash = Math.max(squash, Math.min(0.72f, 0.32f + smooth * 0.40f));
                            } else {
                                float clearDist = ((rad - dist) * 0.85f + h * 0.55f) * smooth;
                                bendX += (px / dist) * clearDist;
                                bendZ += (pz / dist) * clearDist;
                                squash = Math.max(squash, Math.min(0.72f, 0.30f + smooth * 0.42f));
                            }
                        }
                    }
                }

                float tipX = MathHelper.clamp(bx + bendX, B_MIN_X[i], B_MAX_X[i]);
                float tipZ = MathHelper.clamp(bz + bendZ, B_MIN_Z[i], B_MAX_Z[i]);
                bendX = tipX - bx;
                bendZ = tipZ - bz;

                drawTexturedArcBlade(buf, mat, bx, by, bz, h * (1.0f - squash), w, sinA, cosA, bendX, bendZ,
                        r0, g0, b0, r1, g1c, b1, B_M1[i], B_M2[i], batchLod, styleId);
                drawn++;
            }
        }

        if (drawn > 0) BufferRenderer.drawWithGlobalProgram(buf.end());
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        matrices.pop();
    }

    private static void drawTexturedArcBlade(BufferBuilder buf, Matrix4f mat, float bx, float by, float bz,
                                             float h, float w, float sinA, float cosA, float bendX, float bendZ,
                                             float r0, float g0, float b0,
                                             float r1, float g1, float b1, float m1, float m2, int lod, int styleId) {
        float px = -sinA * w, pz = cosA * w;
        boolean fullRect = (styleId == 0 || styleId == 3);
        float w1 = fullRect ? 0.98f : (styleId == 1 ? 0.72f : 0.84f);
        float w2 = fullRect ? 0.96f : (styleId == 1 ? 0.38f : 0.62f);
        float w3 = fullRect ? 0.94f : (styleId == 1 ? 0.08f : 0.32f);

        float rA = r0 + (r1 - r0) * m1, gA = g0 + (g1 - g0) * m1, bA = b0 + (b1 - b0) * m1;
        float rB = r0 + (r1 - r0) * m2, gB = g0 + (g1 - g0) * m2, bB = b0 + (b1 - b0) * m2;

        if (lod == 2) {
            float mTip = 0.28f + 0.72f * m2;
            float rTip = r0 + (r1 - r0) * mTip, gTip = g0 + (g1 - g0) * mTip, bTip = b0 + (b1 - b0) * mTip;
            float rBase = (r0 + rA) * 0.5f, gBase = (g0 + gA) * 0.5f, bBase = (b0 + bA) * 0.5f;
            buf.vertex(mat, bx - px, by, bz - pz).texture(0.02f, 0.99f).color(rBase, gBase, bBase, 1.0f);
            buf.vertex(mat, bx + px, by, bz + pz).texture(0.98f, 0.99f).color(rBase, gBase, bBase, 1.0f);
            buf.vertex(mat, bx + bendX + px * w3, by + h, bz + bendZ + pz * w3).texture(0.98f, 0.01f).color(rTip, gTip, bTip, 1.0f);
            buf.vertex(mat, bx + bendX - px * w3, by + h, bz + bendZ - pz * w3).texture(0.02f, 0.01f).color(rTip, gTip, bTip, 1.0f);
            return;
        }

        if (lod == 1) {
            float xm = bx + bendX * 0.42f, ym = by + h * 0.55f, zm = bz + bendZ * 0.42f;
            float xt = bx + bendX,         yt = by + h,         zt = bz + bendZ;
            float rBase = (r0 + rA) * 0.5f, gBase = (g0 + gA) * 0.5f, bBase = (b0 + bA) * 0.5f;
            float mTip1 = 0.56f + 0.44f * m2;
            float rTip1 = r0 + (r1 - r0) * mTip1, gTip1 = g0 + (g1 - g0) * mTip1, bTip1 = b0 + (b1 - b0) * mTip1;

            buf.vertex(mat, bx - px, by, bz - pz).texture(0.02f, 0.99f).color(rBase, gBase, bBase, 1.0f);
            buf.vertex(mat, bx + px, by, bz + pz).texture(0.98f, 0.99f).color(rBase, gBase, bBase, 1.0f);
            buf.vertex(mat, xm + px * w2, ym, zm + pz * w2).texture(0.98f, 0.45f).color(rB, gB, bB, 1.0f);
            buf.vertex(mat, xm - px * w2, ym, zm - pz * w2).texture(0.02f, 0.45f).color(rB, gB, bB, 1.0f);

            buf.vertex(mat, xm - px * w2, ym, zm - pz * w2).texture(0.02f, 0.45f).color(rB, gB, bB, 1.0f);
            buf.vertex(mat, xm + px * w2, ym, zm + pz * w2).texture(0.98f, 0.45f).color(rB, gB, bB, 1.0f);
            buf.vertex(mat, xt + px * w3, yt, zt + pz * w3).texture(0.98f, 0.01f).color(rTip1, gTip1, bTip1, 1.0f);
            buf.vertex(mat, xt - px * w3, yt, zt - pz * w3).texture(0.02f, 0.01f).color(rTip1, gTip1, bTip1, 1.0f);
            return;
        }

        float x1 = bx + bendX * 0.16f, y1 = by + h * 0.36f, z1 = bz + bendZ * 0.16f;
        float x2 = bx + bendX * 0.52f, y2 = by + h * 0.72f, z2 = bz + bendZ * 0.52f;
        float x3 = bx + bendX,         y3 = by + h,         z3 = bz + bendZ;

        buf.vertex(mat, bx - px, by, bz - pz).texture(0.02f, 0.99f).color(r0, g0, b0, 1.0f);
        buf.vertex(mat, bx + px, by, bz + pz).texture(0.98f, 0.99f).color(r0, g0, b0, 1.0f);
        buf.vertex(mat, x1 + px * w1, y1, z1 + pz * w1).texture(0.98f, 0.64f).color(rA, gA, bA, 1.0f);
        buf.vertex(mat, x1 - px * w1, y1, z1 - pz * w1).texture(0.02f, 0.64f).color(rA, gA, bA, 1.0f);

        buf.vertex(mat, x1 - px * w1, y1, z1 - pz * w1).texture(0.02f, 0.64f).color(rA, gA, bA, 1.0f);
        buf.vertex(mat, x1 + px * w1, y1, z1 + pz * w1).texture(0.98f, 0.64f).color(rA, gA, bA, 1.0f);
        buf.vertex(mat, x2 + px * w2, y2, z2 + pz * w2).texture(0.98f, 0.28f).color(rB, gB, bB, 1.0f);
        buf.vertex(mat, x2 - px * w2, y2, z2 - pz * w2).texture(0.02f, 0.28f).color(rB, gB, bB, 1.0f);

        buf.vertex(mat, x2 - px * w2, y2, z2 - pz * w2).texture(0.02f, 0.28f).color(rB, gB, bB, 1.0f);
        buf.vertex(mat, x2 + px * w2, y2, z2 + pz * w2).texture(0.98f, 0.28f).color(rB, gB, bB, 1.0f);
        buf.vertex(mat, x3 + px * w3, y3, z3 + pz * w3).texture(0.98f, 0.01f).color(r1, g1, b1, 1.0f);
        buf.vertex(mat, x3 - px * w3, y3, z3 - pz * w3).texture(0.02f, 0.01f).color(r1, g1, b1, 1.0f);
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
        h = (h ^ Float.floatToIntBits(cfg.grassUniformity)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.grassColor)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.grassRoot)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.tipColor)) * 1099511628211L;
        h = (h ^ cfg.grassVibe.ordinal()) * 1099511628211L;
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
