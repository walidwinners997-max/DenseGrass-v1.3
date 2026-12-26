package com.lembanss.densegrass;

import com.lembanss.densegrass.config.DenseGrassConfig;
import com.lembanss.densegrass.config.DenseGrassConfig.GrassStyle;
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
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class DenseGrassClient implements ClientModInitializer {

    private static final Identifier TEX_SILK = Identifier.of("densegrass", "dynamic/silk_blade");
    private static final Identifier TEX_RIBBON = Identifier.of("densegrass", "dynamic/ribbon_blade");
    private static final Identifier TEX_MEADOW = Identifier.of("densegrass", "dynamic/meadow_blade");
    private static final Identifier TEX_SHD_SILK = Identifier.of("densegrass", "dynamic/shd_silk_blade");
    private static final Identifier TEX_SHD_RIBBON = Identifier.of("densegrass", "dynamic/shd_ribbon_blade");
    private static final Identifier TEX_SHD_MEADOW = Identifier.of("densegrass", "dynamic/shd_meadow_blade");
    private static boolean texturesBuilt = false;

    // Auto-sampled luminance of active Resource Pack's grass_block_top.png (supports Bare Bones & all packs!)
    private static float packGrassMulR = 1.0f;
    private static float packGrassMulG = 1.0f;
    private static float packGrassMulB = 1.0f;
    private static boolean packSampled = false;

    private static Object irisApiInstance = null;
    private static Method irisIsShaderPackInUse = null;
    private static boolean irisChecked = false;

    private static boolean isShaderActive() {
        if (!irisChecked) {
            irisChecked = true;
            try {
                Class<?> apiCls = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                irisApiInstance = apiCls.getMethod("getInstance").invoke(null);
                irisIsShaderPackInUse = apiCls.getMethod("isShaderPackInUse");
            } catch (Throwable ignored) {}
        }
        if (irisApiInstance != null && irisIsShaderPackInUse != null) {
            try {
                return (boolean) irisIsShaderPackInUse.invoke(irisApiInstance);
            } catch (Throwable ignored) {}
        }
        return false;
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
                        // In Minecraft, grass_block_top.png is grayscale multiplied by BiomeColors.getGrassColor!
                        packGrassMulR = MathHelper.clamp((sumR / (float) count) / 255.0f, 0.35f, 1.25f);
                        packGrassMulG = MathHelper.clamp((sumG / (float) count) / 255.0f, 0.35f, 1.25f);
                        packGrassMulB = MathHelper.clamp((sumB / (float) count) / 255.0f, 0.35f, 1.25f);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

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
    // Pure Ground-Matched Root Color (0%..20% - NEVER altered by Color Tint!)
    private static final float[] B_R_GROUND = new float[MAX_BLADES];
    private static final float[] B_G_GROUND = new float[MAX_BLADES];
    private static final float[] B_B_GROUND = new float[MAX_BLADES];
    // Root Shadow Mul (0.0 = black shadow, 1.0 = full ground match)
    private static final float[] B_ROOT_SHAD = new float[MAX_BLADES];
    // Tip Color (affected by Color Tint & Brightness up to 80% of blade!)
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
    private static final int[] B_PACKED_LIGHT = new int[MAX_BLADES];
    private static final long[] B_BLOCK_KEY = new long[MAX_BLADES];
    private static int bladeCount = 0;

    private static final int MAX_BATCHES = 18000;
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
        rebuildTimer = 30;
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

    private static void ensureBladeTextures(MinecraftClient client) {
        if (texturesBuilt || client.getTextureManager() == null) return;
        texturesBuilt = true;

        int w = 128, h = 256;
        NativeImage silkImg = new NativeImage(w, h, false);
        NativeImage ribImg = new NativeImage(w, h, false);
        NativeImage meadowImg = new NativeImage(w, h, false);
        NativeImage shdSilkImg = new NativeImage(w, h, false);
        NativeImage shdRibImg = new NativeImage(w, h, false);
        NativeImage shdMeadowImg = new NativeImage(w, h, false);

        float cx = (w - 1) * 0.5f;
        float maxHalf = w * 0.5f - 6.0f;
        float feather = 2.8f;

        for (int y = 0; y != h; y++) {
            float t = 1.0f - (y / (float) (h - 1));
            float silkHalfW = maxHalf * (float) Math.pow(Math.max(0.0f, 1.0f - t), 1.35);
            float ribHalfW = maxHalf * (0.96f - 0.14f * t);
            float meadowHalfW = maxHalf * (float) Math.pow(Math.max(0.0f, 1.0f - t), 0.72);
            float topAlpha = y < 6 ? (y / 6.0f) : 1.0f;
            int lum = 255;

            for (int x = 0; x != w; x++) {
                float dist = Math.abs(x - cx);

                float sCov = MathHelper.clamp((silkHalfW + feather * 0.5f - dist) / feather, 0.0f, 1.0f) * topAlpha;
                if (sCov > 0.01f && x >= 3 && w - 3 > x) {
                    int a = (int) (sCov * 255.0f);
                    silkImg.setColor(x, y, (a << 24) | (lum << 16) | (lum << 8) | lum);
                } else {
                    silkImg.setColor(x, y, 0x00000000);
                }

                float rCov = MathHelper.clamp((ribHalfW + feather * 0.5f - dist) / feather, 0.0f, 1.0f) * topAlpha;
                if (rCov > 0.01f && x >= 3 && w - 3 > x) {
                    int a = (int) (rCov * 255.0f);
                    ribImg.setColor(x, y, (a << 24) | (lum << 16) | (lum << 8) | lum);
                } else {
                    ribImg.setColor(x, y, 0x00000000);
                }

                float mCov = MathHelper.clamp((meadowHalfW + feather * 0.5f - dist) / feather, 0.0f, 1.0f) * topAlpha;
                if (mCov > 0.01f && x >= 3 && w - 3 > x) {
                    int a = (int) (mCov * 255.0f);
                    meadowImg.setColor(x, y, (a << 24) | (lum << 16) | (lum << 8) | lum);
                } else {
                    meadowImg.setColor(x, y, 0x00000000);
                }

                if (dist <= silkHalfW && y >= 2 && x >= 3 && w - 3 > x) {
                    shdSilkImg.setColor(x, y, 0xFF000000 | (lum << 16) | (lum << 8) | lum);
                } else {
                    shdSilkImg.setColor(x, y, 0x00000000);
                }

                if (dist <= ribHalfW && y >= 2 && x >= 3 && w - 3 > x) {
                    shdRibImg.setColor(x, y, 0xFF000000 | (lum << 16) | (lum << 8) | lum);
                } else {
                    shdRibImg.setColor(x, y, 0x00000000);
                }

                if (dist <= meadowHalfW && y >= 2 && x >= 3 && w - 3 > x) {
                    shdMeadowImg.setColor(x, y, 0xFF000000 | (lum << 16) | (lum << 8) | lum);
                } else {
                    shdMeadowImg.setColor(x, y, 0x00000000);
                }
            }
        }
        client.getTextureManager().registerTexture(TEX_SILK, new NativeImageBackedTexture(silkImg));
        client.getTextureManager().registerTexture(TEX_RIBBON, new NativeImageBackedTexture(ribImg));
        client.getTextureManager().registerTexture(TEX_MEADOW, new NativeImageBackedTexture(meadowImg));
        client.getTextureManager().registerTexture(TEX_SHD_SILK, new NativeImageBackedTexture(shdSilkImg));
        client.getTextureManager().registerTexture(TEX_SHD_RIBBON, new NativeImageBackedTexture(shdRibImg));
        client.getTextureManager().registerTexture(TEX_SHD_MEADOW, new NativeImageBackedTexture(shdMeadowImg));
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

        if (DIRTY_BLOCKS.size() > 512) {
            DIRTY_BLOCKS.clear();
            dirtyFlag = true;
        } else if (!DIRTY_BLOCKS.isEmpty()) {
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
            if (cfg.carvedFootpath) {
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
        boolean moved = Math.abs(px - lastCenterX) >= 10 || Math.abs(py - lastCenterY) >= 6 || Math.abs(pz - lastCenterZ) >= 10;

        if (dirtyFlag || cfgHash != lastConfigHash || (rebuildTimer == 0 && moved)) {
            buildGrassField(client.world, px, py, pz, cfg);
            lastCenterX = px;
            lastCenterY = py;
            lastCenterZ = pz;
            lastConfigHash = cfgHash;
            dirtyFlag = false;
            rebuildTimer = 30;
        }
    }

    private void rebuildActivePushPool(MinecraftClient client, long now, DenseGrassConfig cfg) {
        activePushCount = 0;
        pushMinX = livePlayerX - 1.5f;
        pushMaxX = livePlayerX + 1.5f;
        pushMinZ = livePlayerZ - 1.5f;
        pushMaxZ = livePlayerZ + 1.5f;
        if (!cfg.carvedFootpath) return;

        float recTicks = Math.max(10.0f, cfg.pathRecoverySec * 20.0f);
        float pathRad = MathHelper.clamp(cfg.pathWidth * 1.35f, 0.52f, 1.40f);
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
        if (cfg.grassRustleVolume > 0.005f) {
            if (client.player.isOnGround() && client.player.getVelocity().horizontalLengthSquared() > 0.002) {
                BlockPos pos = client.player.getBlockPos();
                if (hasDenseGrassAt(pos) && client.world.random.nextInt(6) == 0) {
                    float pitch = 0.85f + client.world.random.nextFloat() * 0.3f;
                    client.world.playSound(client.player, pos,
                        SoundEvents.BLOCK_AZALEA_LEAVES_STEP, SoundCategory.AMBIENT,
                        cfg.grassRustleVolume, pitch);
                }
            }
        }

        if (cfg.enableDirtDust) {
            if (cfg.rippleStrength > 0.45f && client.world.random.nextInt(16) == 0) {
                double rx = client.player.getX() + (client.world.random.nextDouble() - 0.5) * 10.0;
                double ry = client.player.getY() + 0.3 + client.world.random.nextDouble() * 0.8;
                double rz = client.player.getZ() + (client.world.random.nextDouble() - 0.5) * 10.0;
                BlockPos checkPos = BlockPos.ofFloored(rx, ry, rz);
                if (hasDenseGrassAt(checkPos.down())) {
                    client.world.addParticle(DIRT_DUST, rx, ry, rz, 0.84 * 0.12 * cfg.rippleStrength, 0.015, 0.54 * 0.12 * cfg.rippleStrength);
                }
            }

            if (client.player.isSprinting() && client.player.isOnGround() && hasDenseGrassAt(client.player.getBlockPos())) {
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

        int radius = MathHelper.clamp(cfg.viewRadiusBlocks, 16, 80);
        int targetPerBlock = MathHelper.clamp(cfg.strandsPerBlock, 8, 220);
        boolean isWild = cfg.grassStyle == GrassStyle.WILD_MEADOW;
        boolean isBand = cfg.grassStyle == GrassStyle.BANDED_RIBBON;
        float varNorm = MathHelper.clamp((cfg.heightVariance - 1.0f) / 99.0f, 0.0f, 1.0f);

        // Tip Color Reach up to 80% of blade; bottom 20% stays 100% locked to ground block color!
        float reach = MathHelper.clamp(cfg.tipColorReach, 0.0f, 0.80f);
        float curvePow = MathHelper.clamp(cfg.gradientCurve, 0.30f, 3.00f);
        float lockEnd = 1.0f - reach;
        float preM1 = lockEnd >= 0.36f ? 0.0f : (float) Math.pow((0.36f - lockEnd) / Math.max(0.01f, reach), curvePow);
        float preM2 = lockEnd >= 0.72f ? 0.0f : (float) Math.pow((0.72f - lockEnd) / Math.max(0.01f, reach), curvePow);
        float tint = MathHelper.clamp(cfg.colorTint, -1.0f, 1.0f);

        for (long ck : changedKeys) {
            GRASS_BLOCKS_SET.remove(ck);
            int bx = BlockPos.unpackLongX(ck);
            int by = BlockPos.unpackLongY(ck);
            int bz = BlockPos.unpackLongZ(ck);
            if (!world.isChunkLoaded(bx >> 4, bz >> 4)) continue;
            if (!isValidGrassSurface(world, bx, by, bz)) continue;
            populateContinuousSurface(world, bx, by, bz, bx + 0.5f, bz + 0.5f, radius, targetPerBlock, isWild, isBand, varNorm, preM1, preM2, tint, cfg);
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
        B_R_GROUND[dst] = B_R_GROUND[src];
        B_G_GROUND[dst] = B_G_GROUND[src];
        B_B_GROUND[dst] = B_B_GROUND[src];
        B_ROOT_SHAD[dst] = B_ROOT_SHAD[src];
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
        B_PACKED_LIGHT[dst] = B_PACKED_LIGHT[src];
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
        boolean isWild = cfg.grassStyle == GrassStyle.WILD_MEADOW;
        boolean isBand = cfg.grassStyle == GrassStyle.BANDED_RIBBON;
        float varNorm = MathHelper.clamp((cfg.heightVariance - 1.0f) / 99.0f, 0.0f, 1.0f);

        float reach = MathHelper.clamp(cfg.tipColorReach, 0.0f, 0.80f);
        float curvePow = MathHelper.clamp(cfg.gradientCurve, 0.30f, 3.00f);
        float lockEnd = 1.0f - reach;
        float preM1 = lockEnd >= 0.36f ? 0.0f : (float) Math.pow((0.36f - lockEnd) / Math.max(0.01f, reach), curvePow);
        float preM2 = lockEnd >= 0.72f ? 0.0f : (float) Math.pow((0.72f - lockEnd) / Math.max(0.01f, reach), curvePow);
        float tint = MathHelper.clamp(cfg.colorTint, -1.0f, 1.0f);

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

                        populateContinuousSurface(world, bx, by, bz, cx + 0.5f, cz + 0.5f, radius, targetPerBlock, isWild, isBand, varNorm, preM1, preM2, tint, cfg);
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
                                                  int radius, int targetPerBlock, boolean isWild, boolean isBand, float varNorm,
                                                  float preM1, float preM2, float tint, DenseGrassConfig cfg) {
        long groundKey = BlockPos.asLong(bx, by, bz);
        GRASS_BLOCKS_SET.add(groundKey);

        MUT_POS.set(bx, by + 1, bz);
        boolean hasPetals = world.getBlockState(MUT_POS).isOf(Blocks.PINK_PETALS);
        int count = hasPetals ? Math.max(6, targetPerBlock / 3) : targetPerBlock;
        long blockHash = hashBlock(bx, by, bz);

        // 1. EXACT Ground Block Color (auto-calibrated to active Resource Pack like Bare Bones + Biome color)
        MUT_POS.set(bx, by, bz);
        int grassCol = cfg.biomeColorSync ? BiomeColors.getGrassColor(world, MUT_POS) : 0x79C05A;
        float groundR = MathHelper.clamp((((grassCol >> 16) & 0xFF) / 255.0f) * packGrassMulR, 0.0f, 1.0f);
        float groundG = MathHelper.clamp((((grassCol >> 8) & 0xFF) / 255.0f) * packGrassMulG, 0.0f, 1.0f);
        float groundB = MathHelper.clamp(((grassCol & 0xFF) / 255.0f) * packGrassMulB, 0.0f, 1.0f);

        // 2. Full Spectrum of Greens for Color Tint (-1.0 -> +1.0), applied ONLY to the upper blade (never root!)
        float tintedR = groundR;
        float tintedG = groundG;
        float tintedB = groundB;
        if (tint < 0.0f) {
            float u = -tint; // 0..1
            if (u <= 0.5f) {
                // Emerald / Lush Forest Green
                float f = u * 2.0f;
                tintedR = MathHelper.lerp(f, groundR, 0.14f);
                tintedG = MathHelper.lerp(f, groundG, 0.44f);
                tintedB = MathHelper.lerp(f, groundB, 0.11f);
            } else {
                // Deep Pine / Dark Moss Green
                float f = (u - 0.5f) * 2.0f;
                tintedR = MathHelper.lerp(f, 0.14f, 0.04f);
                tintedG = MathHelper.lerp(f, 0.44f, 0.22f);
                tintedB = MathHelper.lerp(f, 0.11f, 0.04f);
            }
        } else if (tint > 0.0f) {
            if (tint <= 0.5f) {
                // Vibrant Meadow / Spring Green
                float f = tint * 2.0f;
                tintedR = MathHelper.lerp(f, groundR, 0.36f);
                tintedG = MathHelper.lerp(f, groundG, 0.84f);
                tintedB = MathHelper.lerp(f, groundB, 0.16f);
            } else {
                // Bright Lime / Sunlit Chartreuse Green
                float f = (tint - 0.5f) * 2.0f;
                tintedR = MathHelper.lerp(f, 0.36f, 0.64f);
                tintedG = MathHelper.lerp(f, 0.84f, 0.96f);
                tintedB = MathHelper.lerp(f, 0.16f, 0.20f);
            }
        }

        MUT_POS.set(bx, by + 1, bz);
        byte skyL = (byte) world.getLightLevel(LightType.SKY, MUT_POS);
        byte blkL = (byte) world.getLightLevel(LightType.BLOCK, MUT_POS);
        int packedLight = cfg.enableNightLighting ? LightmapTextureManager.pack(blkL, skyL) : LightmapTextureManager.MAX_LIGHT_COORDINATE;
        float shade = cfg.shaderShadowSync ? (0.88f + (skyL / 15.0f) * 0.12f) : 1.0f;

        // Root Shadow only darkens the base (0% -> 100% black shadow at root without touching the upper blade!)
        float rootShadowMul = 1.0f - MathHelper.clamp(cfg.rootShadow, 0.0f, 1.0f);

        // Dynamic budget scaling so high Density (120-220) STILL reaches full Render Distance!
        float densityBudget = Math.min(1.0f, 110.0f / Math.max(40.0f, targetPerBlock));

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

            if (cfg.meadowSparsity > 0.005f) {
                float organicPatch = organicNoise2D(wx * 0.14f, wz * 0.14f);
                if (cfg.meadowSparsity > organicPatch) continue;
            }

            float dx = wx - centerX;
            float dz = wz - centerZ;
            float exactDist = MathHelper.sqrt(dx * dx + dz * dz);
            float distRatio = exactDist / Math.max(16.0f, (float) radius);

            // Smooth distance thinning that guarantees full Render Distance coverage even at 220x density!
            float keepProb;
            if (distRatio <= 0.28f) {
                keepProb = 1.0f;
            } else if (distRatio <= 0.65f) {
                float f = (distRatio - 0.28f) / 0.37f;
                keepProb = MathHelper.lerp(f, 1.0f, 0.32f * densityBudget);
            } else {
                keepProb = Math.max(0.06f, 0.14f * densityBudget);
            }
            if (keepProb < 0.999f && nextFloat(s, 14) > keepProb) continue;

            float ang = nextFloat(s, 4) * 6.283185f;
            float continuousNoise = organicNoise2D(wx * 0.21f, wz * 0.21f) + (nextFloat(s, 11) - 0.5f) * 0.24f;
            float waveScale = 1.0f + (continuousNoise - 0.5f) * (varNorm * 2.2f);
            float baseH = (0.46f + nextFloat(s, 5) * 0.20f) * Math.max(0.18f, waveScale);
            float wMult = 1.0f;
            float extraLean = 0.0f;

            if (varNorm > 0.05f && 0.16f > nextFloat(s, 6)) {
                baseH *= (1.22f + nextFloat(s, 7) * (varNorm * 1.55f));
                wMult = 1.10f;
                extraLean = 0.14f + nextFloat(s, 8) * 0.14f;
            }
            if (isWild) baseH *= (1.15f + nextFloat(s, 13) * 0.25f);

            float baseW = isBand ? 0.072f : (isWild ? 0.060f : 0.066f);
            float lean = (isWild ? 0.24f : (isBand ? 0.12f : 0.18f)) + nextFloat(s, 9) * 0.20f + extraLean;
            float pad = Math.max(0.035f, (baseW * cfg.strandWidth * wMult) * 0.75f);

            float shadeVar = nextFloat(s, 12);
            float bladeShade = 0.95f + shadeVar * 0.10f;
            float warmShift = (shadeVar - 0.5f) * Math.min(0.10f, cfg.hueShiftDeg / 350.0f);
            float bright = Math.min(1.22f, cfg.fieldBrightness * (0.95f + (cfg.tipBrightness - 1.0f) * 0.35f)) * shade * bladeShade;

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
            B_PACKED_LIGHT[idx] = packedLight;

            // Untouched Ground-Matched Color (100% identical to ground block underneath!)
            B_R_GROUND[idx] = MathHelper.clamp(groundR * shade, 0.0f, 1.0f);
            B_G_GROUND[idx] = MathHelper.clamp(groundG * shade, 0.0f, 1.0f);
            B_B_GROUND[idx] = MathHelper.clamp(groundB * shade, 0.0f, 1.0f);
            B_ROOT_SHAD[idx] = rootShadowMul;

            // Tinted Upper Blade Color (reaches up to 80% of blade without touching root!)
            B_R1[idx] = MathHelper.clamp((tintedR * (1.0f + warmShift)) * bright, 0.0f, 1.0f);
            B_G1[idx] = MathHelper.clamp((tintedG * (1.0f + Math.abs(warmShift) * 0.45f)) * bright, 0.0f, 1.0f);
            B_B1[idx] = MathHelper.clamp((tintedB * (1.0f - warmShift * 0.5f)) * bright, 0.0f, 1.0f);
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

        MinecraftClient client = MinecraftClient.getInstance();
        boolean shaderOn = isShaderActive();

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

        float speed = cfg.rippleSpeed * 3.8f;
        float strength = cfg.rippleStrength + (isRaining ? 0.14f : 0.0f);
        float flutter = cfg.tipFlutter * 0.14f;
        float sheenStr = cfg.windSheen + (isRaining ? 0.15f : 0.0f);
        float stepPush = cfg.trampleForce;
        boolean doNight = cfg.enableNightLighting && !shaderOn;
        boolean doPush = cfg.carvedFootpath && (activePushCount > 0 || hasLivePlayer);
        boolean doClip = cfg.antiClipping;
        float pClearRad = playerSneaking ? 1.05f : 0.85f;
        float pClearRadSq = pClearRad * pClearRad;
        int styleId = cfg.grassStyle == GrassStyle.BANDED_RIBBON ? 0 : (cfg.grassStyle == GrassStyle.SILK_TAPERED ? 1 : 2);

        float globalGust = 0.72f
                + 0.28f * MathHelper.sin(tSec * 0.37f)
                + 0.20f * MathHelper.cos(tSec * 0.83f + 1.4f)
                + 0.15f * MathHelper.sin(tSec * 0.19f + 2.7f);
        float baseWindAngle = 0.52f + MathHelper.sin(tSec * 0.13f) * 0.42f + MathHelper.cos(tSec * 0.29f) * 0.22f;
        float baseWindDirX = MathHelper.cos(baseWindAngle);
        float baseWindDirZ = MathHelper.sin(baseWindAngle);
        float tPhase1 = tSec * speed * 1.28f;
        float tPhase2 = tSec * speed * 1.73f;
        float tWhip = tSec * speed * 4.3f;
        float tSwirl1 = tSec * 0.41f;
        float tSwirl2 = tSec * 0.29f;

        Identifier activeTex;
        if (shaderOn) {
            activeTex = styleId == 0 ? TEX_SHD_RIBBON : (styleId == 1 ? TEX_SHD_SILK : TEX_SHD_MEADOW);
        } else {
            activeTex = styleId == 0 ? TEX_RIBBON : (styleId == 1 ? TEX_SILK : TEX_MEADOW);
        }

        MatrixStack matrices = context.matrixStack();
        matrices.push();
        matrices.translate(-camX, -camY, -camZ);
        Matrix4f mat = matrices.peek().getPositionMatrix();

        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShaderTexture(0, activeTex);
        GlStateManager._texParameter(GlConst.GL_TEXTURE_2D, GlConst.GL_TEXTURE_WRAP_S, GlConst.GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GlConst.GL_TEXTURE_2D, GlConst.GL_TEXTURE_WRAP_T, GlConst.GL_CLAMP_TO_EDGE);

        BufferBuilder buf;
        if (shaderOn) {
            if (client.gameRenderer != null) client.gameRenderer.getLightmapTextureManager().enable();
            RenderSystem.disableBlend();
            GlStateManager._texParameter(GlConst.GL_TEXTURE_2D, GlConst.GL_TEXTURE_MIN_FILTER, GlConst.GL_NEAREST);
            GlStateManager._texParameter(GlConst.GL_TEXTURE_2D, GlConst.GL_TEXTURE_MAG_FILTER, GlConst.GL_NEAREST);
            RenderSystem.setShader(GameRenderer::getRenderTypeCutoutProgram);
            buf = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL);
        } else {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            GlStateManager._texParameter(GlConst.GL_TEXTURE_2D, GlConst.GL_TEXTURE_MIN_FILTER, GlConst.GL_LINEAR);
            GlStateManager._texParameter(GlConst.GL_TEXTURE_2D, GlConst.GL_TEXTURE_MAG_FILTER, GlConst.GL_LINEAR);
            RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);
            buf = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
        }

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
            int batchLod = bDistSq > 64.0f ? 2 : (bDistSq > 16.0f ? 1 : 0);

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

                float swirl = MathHelper.sin(bx * 0.21f - bz * 0.27f + tSwirl1) * 2.4f
                            + MathHelper.cos(bx * 0.16f + bz * 0.33f - tSwirl2) * 1.9f;
                float steadyLean = strength * 0.34f * globalGust;
                float surge = 0.5f + 0.5f * MathHelper.sin((bx * 0.48f + bz * 0.37f + swirl) - tPhase1);
                float micro = Math.max(0.0f, MathHelper.sin((bx * 1.07f - bz * 0.81f - swirl * 0.6f) - tPhase2 + B_PHASE[i] * 0.35f)) * (strength * 0.36f);
                float gustPush = ((surge * surge) * (strength * 0.58f) + micro) * globalGust;

                float windDirX = baseWindDirX + swirl * 0.08f;
                float windDirZ = baseWindDirZ - swirl * 0.08f;

                float whipPhase = tWhip + B_PHASE[i] + (bx + bz) * 1.2f;
                float flutAmp = flutter * (0.40f + surge * globalGust) * h;
                float flutX = MathHelper.sin(whipPhase) * flutAmp;
                float flutZ = MathHelper.cos(whipPhase) * flutAmp;

                float totalWind = steadyLean + gustPush;
                float bendX = (cosA * B_LEAN[i] * 0.65f + totalWind * windDirX) * h;
                float bendZ = (sinA * B_LEAN[i] * 0.65f + totalWind * windDirZ) * h;
                float squash = Math.min(0.42f, totalWind * 0.32f + (isRaining ? 0.08f : 0.0f));

                float lightMul = 1.0f;
                if (doNight) {
                    float skyLvl = (B_SKY_L[i] / 15.0f) * skyDarkness;
                    float blkLvl = B_BLK_L[i] / 15.0f;
                    float rawL = skyLvl > blkLvl ? skyLvl : blkLvl;
                    lightMul = 0.18f + 0.82f * rawL;
                }

                float sheen = 1.0f + gustPush * sheenStr * 0.25f * skyDarkness;
                float rGround = B_R_GROUND[i] * lightMul;
                float gGround = B_G_GROUND[i] * lightMul;
                float bGround = B_B_GROUND[i] * lightMul;
                float rShad = B_ROOT_SHAD[i];

                float r1 = Math.min(1.0f, B_R1[i] * sheen) * lightMul;
                float g1c = Math.min(1.0f, B_G1[i] * sheen) * lightMul;
                float b1 = Math.min(1.0f, B_B1[i] * sheen) * lightMul;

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
                            flutX *= (1.0f - smoothP * 0.85f);
                            flutZ *= (1.0f - smoothP * 0.85f);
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
                                flutX *= (1.0f - smooth * 0.85f);
                                flutZ *= (1.0f - smooth * 0.85f);
                                squash = Math.max(squash, Math.min(0.72f, (0.32f + smooth * 0.40f) * Math.min(1.25f, stepPush)));
                            } else {
                                float clearDist = ((rad - dist) * 0.85f + h * 0.55f) * smooth * Math.min(1.3f, stepPush);
                                bendX += (px / dist) * clearDist;
                                bendZ += (pz / dist) * clearDist;
                                flutX *= (1.0f - smooth * 0.80f);
                                flutZ *= (1.0f - smooth * 0.80f);
                                squash = Math.max(squash, Math.min(0.72f, 0.30f + smooth * 0.42f));
                            }
                        }
                    }
                }

                if (doClip) {
                    float tipX = MathHelper.clamp(bx + bendX + flutX, B_MIN_X[i], B_MAX_X[i]);
                    float tipZ = MathHelper.clamp(bz + bendZ + flutZ, B_MIN_Z[i], B_MAX_Z[i]);
                    bendX = tipX - bx - flutX;
                    bendZ = tipZ - bz - flutZ;
                }

                if (shaderOn) {
                    drawShaderBlade(buf, mat, bx, by, bz, h * (1.0f - squash), w, sinA, cosA, bendX, bendZ,
                            flutX, flutZ, rGround, gGround, bGround, rShad, r1, g1c, b1, B_M1[i], B_M2[i], B_PACKED_LIGHT[i], batchLod, styleId);
                } else {
                    drawTexturedArcBlade(buf, mat, bx, by, bz, h * (1.0f - squash), w, sinA, cosA, bendX, bendZ,
                            flutX, flutZ, rGround, gGround, bGround, rShad, r1, g1c, b1, B_M1[i], B_M2[i], batchLod, styleId);
                }
                drawn++;
            }
        }

        if (drawn > 0) BufferRenderer.drawWithGlobalProgram(buf.end());
        if (shaderOn) {
            if (client.gameRenderer != null) client.gameRenderer.getLightmapTextureManager().disable();
        } else {
            RenderSystem.disableBlend();
        }
        RenderSystem.enableCull();
        matrices.pop();
    }
    private static void drawShaderBlade(BufferBuilder buf, Matrix4f mat, float bx, float by, float bz,
                                        float h, float w, float sinA, float cosA, float bendX, float bendZ,
                                        float flutX, float flutZ, float rGround, float gGround, float bGround, float rShad,
                                        float r1, float g1, float b1, float m1, float m2, int light, int lod, int styleId) {
        float px = -sinA * w, pz = cosA * w;
        float w1 = styleId == 0 ? 0.94f : (styleId == 1 ? 0.72f : 0.84f);
        float w2 = styleId == 0 ? 0.86f : (styleId == 1 ? 0.38f : 0.62f);
        float w3 = styleId == 0 ? 0.78f : (styleId == 1 ? 0.08f : 0.32f);

        float r0 = rGround * rShad, g0 = gGround * rShad, b0 = bGround * rShad;
        float rA = rGround + (r1 - rGround) * m1, gA = gGround + (g1 - gGround) * m1, bA = bGround + (b1 - bGround) * m1;
        float rB = rGround + (r1 - rGround) * m2, gB = gGround + (g1 - gGround) * m2, bB = bGround + (b1 - bGround) * m2;

        if (lod == 2) {
            buf.vertex(mat, bx - px, by, bz - pz).color(r0, g0, b0, 1.0f).texture(0.05f, 0.98f).light(light).normal(0.0f, 0.88f, 0.25f);
            buf.vertex(mat, bx + px, by, bz + pz).color(r0, g0, b0, 1.0f).texture(0.95f, 0.98f).light(light).normal(0.0f, 0.88f, 0.25f);
            buf.vertex(mat, bx + bendX + flutX + px * w3, by + h, bz + bendZ + flutZ + pz * w3).color(r1, g1, b1, 1.0f).texture(0.95f, 0.02f).light(light).normal(0.0f, 0.88f, 0.25f);
            buf.vertex(mat, bx + bendX + flutX - px * w3, by + h, bz + bendZ + flutZ - pz * w3).color(r1, g1, b1, 1.0f).texture(0.05f, 0.02f).light(light).normal(0.0f, 0.88f, 0.25f);
            return;
        }

        if (lod == 1) {
            float xm = bx + bendX * 0.42f, ym = by + h * 0.55f, zm = bz + bendZ * 0.42f;
            float xt = bx + bendX + flutX, yt = by + h,         zt = bz + bendZ + flutZ;

            buf.vertex(mat, bx - px, by, bz - pz).color(r0, g0, b0, 1.0f).texture(0.05f, 0.98f).light(light).normal(0.0f, 0.88f, 0.25f);
            buf.vertex(mat, bx + px, by, bz + pz).color(r0, g0, b0, 1.0f).texture(0.95f, 0.98f).light(light).normal(0.0f, 0.88f, 0.25f);
            buf.vertex(mat, xm + px * w2, ym, zm + pz * w2).color(rB, gB, bB, 1.0f).texture(0.95f, 0.45f).light(light).normal(0.0f, 0.88f, 0.25f);
            buf.vertex(mat, xm - px * w2, ym, zm - pz * w2).color(rB, gB, bB, 1.0f).texture(0.05f, 0.45f).light(light).normal(0.0f, 0.88f, 0.25f);

            buf.vertex(mat, xm - px * w2, ym, zm - pz * w2).color(rB, gB, bB, 1.0f).texture(0.05f, 0.45f).light(light).normal(0.0f, 0.88f, 0.25f);
            buf.vertex(mat, xm + px * w2, ym, zm + pz * w2).color(rB, gB, bB, 1.0f).texture(0.95f, 0.45f).light(light).normal(0.0f, 0.88f, 0.25f);
            buf.vertex(mat, xt + px * w3, yt, zt + pz * w3).color(r1, g1, b1, 1.0f).texture(0.95f, 0.02f).light(light).normal(0.0f, 0.88f, 0.25f);
            buf.vertex(mat, xt - px * w3, yt, zt - pz * w3).color(r1, g1, b1, 1.0f).texture(0.05f, 0.02f).light(light).normal(0.0f, 0.88f, 0.25f);
            return;
        }

        float x1 = bx + bendX * 0.14f, y1 = by + h * 0.36f, z1 = bz + bendZ * 0.14f;
        float x2 = bx + bendX * 0.50f, y2 = by + h * 0.72f, z2 = bz + bendZ * 0.50f;
        float x3 = bx + bendX + flutX, y3 = by + h,         z3 = bz + bendZ + flutZ;

        buf.vertex(mat, bx - px, by, bz - pz).color(r0, g0, b0, 1.0f).texture(0.05f, 0.98f).light(light).normal(0.0f, 0.88f, 0.25f);
        buf.vertex(mat, bx + px, by, bz + pz).color(r0, g0, b0, 1.0f).texture(0.95f, 0.98f).light(light).normal(0.0f, 0.88f, 0.25f);
        buf.vertex(mat, x1 + px * w1, y1, z1 + pz * w1).color(rA, gA, bA, 1.0f).texture(0.95f, 0.64f).light(light).normal(0.0f, 0.88f, 0.25f);
        buf.vertex(mat, x1 - px * w1, y1, z1 - pz * w1).color(rA, gA, bA, 1.0f).texture(0.05f, 0.64f).light(light).normal(0.0f, 0.88f, 0.25f);

        buf.vertex(mat, x1 - px * w1, y1, z1 - pz * w1).color(rA, gA, bA, 1.0f).texture(0.05f, 0.64f).light(light).normal(0.0f, 0.88f, 0.25f);
        buf.vertex(mat, x1 + px * w1, y1, z1 + pz * w1).color(rA, gA, bA, 1.0f).texture(0.95f, 0.64f).light(light).normal(0.0f, 0.88f, 0.25f);
        buf.vertex(mat, x2 + px * w2, y2, z2 + pz * w2).color(rB, gB, bB, 1.0f).texture(0.95f, 0.28f).light(light).normal(0.0f, 0.88f, 0.25f);
        buf.vertex(mat, x2 - px * w2, y2, z2 - pz * w2).color(rB, gB, bB, 1.0f).texture(0.05f, 0.28f).light(light).normal(0.0f, 0.88f, 0.25f);

        buf.vertex(mat, x2 - px * w2, y2, z2 - pz * w2).color(rB, gB, bB, 1.0f).texture(0.05f, 0.28f).light(light).normal(0.0f, 0.88f, 0.25f);
        buf.vertex(mat, x2 + px * w2, y2, z2 + pz * w2).color(rB, gB, bB, 1.0f).texture(0.95f, 0.28f).light(light).normal(0.0f, 0.88f, 0.25f);
        buf.vertex(mat, x3 + px * w3, y3, z3 + pz * w3).color(r1, g1, b1, 1.0f).texture(0.95f, 0.02f).light(light).normal(0.0f, 0.88f, 0.25f);
        buf.vertex(mat, x3 - px * w3, y3, z3 - pz * w3).color(r1, g1, b1, 1.0f).texture(0.05f, 0.02f).light(light).normal(0.0f, 0.88f, 0.25f);
    }

    private static void drawTexturedArcBlade(BufferBuilder buf, Matrix4f mat, float bx, float by, float bz,
                                             float h, float w, float sinA, float cosA, float bendX, float bendZ,
                                             float flutX, float flutZ, float rGround, float gGround, float bGround, float rShad,
                                             float r1, float g1, float b1, float m1, float m2, int lod, int styleId) {
        float px = -sinA * w, pz = cosA * w;
        float w1 = styleId == 0 ? 0.94f : (styleId == 1 ? 0.72f : 0.84f);
        float w2 = styleId == 0 ? 0.86f : (styleId == 1 ? 0.38f : 0.62f);
        float w3 = styleId == 0 ? 0.78f : (styleId == 1 ? 0.08f : 0.32f);

        float r0 = rGround * rShad, g0 = gGround * rShad, b0 = bGround * rShad;
        float rA = rGround + (r1 - rGround) * m1, gA = gGround + (g1 - gGround) * m1, bA = bGround + (b1 - bGround) * m1;
        float rB = rGround + (r1 - rGround) * m2, gB = gGround + (g1 - gGround) * m2, bB = bGround + (b1 - bGround) * m2;

        if (lod == 2) {
            buf.vertex(mat, bx - px, by, bz - pz).texture(0.05f, 0.98f).color(r0, g0, b0, 1.0f);
            buf.vertex(mat, bx + px, by, bz + pz).texture(0.95f, 0.98f).color(r0, g0, b0, 1.0f);
            buf.vertex(mat, bx + bendX + flutX + px * w3, by + h, bz + bendZ + flutZ + pz * w3).texture(0.95f, 0.02f).color(r1, g1, b1, 1.0f);
            buf.vertex(mat, bx + bendX + flutX - px * w3, by + h, bz + bendZ + flutZ - pz * w3).texture(0.05f, 0.02f).color(r1, g1, b1, 1.0f);
            return;
        }

        if (lod == 1) {
            float xm = bx + bendX * 0.42f, ym = by + h * 0.55f, zm = bz + bendZ * 0.42f;
            float xt = bx + bendX + flutX, yt = by + h,         zt = bz + bendZ + flutZ;

            buf.vertex(mat, bx - px, by, bz - pz).texture(0.05f, 0.98f).color(r0, g0, b0, 1.0f);
            buf.vertex(mat, bx + px, by, bz + pz).texture(0.95f, 0.98f).color(r0, g0, b0, 1.0f);
            buf.vertex(mat, xm + px * w2, ym, zm + pz * w2).texture(0.95f, 0.45f).color(rB, gB, bB, 1.0f);
            buf.vertex(mat, xm - px * w2, ym, zm - pz * w2).texture(0.05f, 0.45f).color(rB, gB, bB, 1.0f);

            buf.vertex(mat, xm - px * w2, ym, zm - pz * w2).texture(0.05f, 0.45f).color(rB, gB, bB, 1.0f);
            buf.vertex(mat, xm + px * w2, ym, zm + pz * w2).texture(0.95f, 0.45f).color(rB, gB, bB, 1.0f);
            buf.vertex(mat, xt + px * w3, yt, zt + pz * w3).texture(0.95f, 0.02f).color(r1, g1, b1, 1.0f);
            buf.vertex(mat, xt - px * w3, yt, zt - pz * w3).texture(0.05f, 0.02f).color(r1, g1, b1, 1.0f);
            return;
        }

        float x1 = bx + bendX * 0.14f, y1 = by + h * 0.36f, z1 = bz + bendZ * 0.14f;
        float x2 = bx + bendX * 0.50f, y2 = by + h * 0.72f, z2 = bz + bendZ * 0.50f;
        float x3 = bx + bendX + flutX, y3 = by + h,         z3 = bz + bendZ + flutZ;

        buf.vertex(mat, bx - px, by, bz - pz).texture(0.05f, 0.98f).color(r0, g0, b0, 1.0f);
        buf.vertex(mat, bx + px, by, bz + pz).texture(0.95f, 0.98f).color(r0, g0, b0, 1.0f);
        buf.vertex(mat, x1 + px * w1, y1, z1 + pz * w1).texture(0.95f, 0.64f).color(rA, gA, bA, 1.0f);
        buf.vertex(mat, x1 - px * w1, y1, z1 - pz * w1).texture(0.05f, 0.64f).color(rA, gA, bA, 1.0f);

        buf.vertex(mat, x1 - px * w1, y1, z1 - pz * w1).texture(0.05f, 0.64f).color(rA, gA, bA, 1.0f);
        buf.vertex(mat, x1 + px * w1, y1, z1 + pz * w1).texture(0.95f, 0.64f).color(rA, gA, bA, 1.0f);
        buf.vertex(mat, x2 + px * w2, y2, z2 + pz * w2).texture(0.95f, 0.28f).color(rB, gB, bB, 1.0f);
        buf.vertex(mat, x2 - px * w2, y2, z2 - pz * w2).texture(0.05f, 0.28f).color(rB, gB, bB, 1.0f);

        buf.vertex(mat, x2 - px * w2, y2, z2 - pz * w2).texture(0.05f, 0.28f).color(rB, gB, bB, 1.0f);
        buf.vertex(mat, x2 + px * w2, y2, z2 + pz * w2).texture(0.95f, 0.28f).color(rB, gB, bB, 1.0f);
        buf.vertex(mat, x3 + px * w3, y3, z3 + pz * w3).texture(0.95f, 0.02f).color(r1, g1, b1, 1.0f);
        buf.vertex(mat, x3 - px * w3, y3, z3 - pz * w3).texture(0.05f, 0.02f).color(r1, g1, b1, 1.0f);
    }

    private static long hashConfig(DenseGrassConfig cfg) {
        long h = 1469598103934665603L;
        h = (h ^ (cfg.enabled ? 1 : 0)) * 1099511628211L;
        h = (h ^ cfg.grassStyle.ordinal()) * 1099511628211L;
        h = (h ^ cfg.strandsPerBlock) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.strandHeight)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.strandWidth)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.heightVariance)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.meadowSparsity)) * 1099511628211L;
        h = (h ^ cfg.viewRadiusBlocks) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.rootShadow)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.tipColorReach)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.colorTint)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.fieldBrightness)) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.tipBrightness)) * 1099511628211L;
        h = (h ^ cfg.hueShiftDeg) * 1099511628211L;
        h = (h ^ Float.floatToIntBits(cfg.gradientCurve)) * 1099511628211L;
        h = (h ^ (cfg.biomeColorSync ? 1 : 0)) * 1099511628211L;
        h = (h ^ (cfg.shaderShadowSync ? 1 : 0)) * 1099511628211L;
        h = (h ^ (cfg.enableNightLighting ? 1 : 0)) * 1099511628211L;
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
