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

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class DenseGrassClient implements ClientModInitializer {

    private static final Identifier TEX_SILK = Identifier.of("densegrass", "dynamic/silk_blade");
    private static final Identifier TEX_RIBBON = Identifier.of("densegrass", "dynamic/ribbon_blade");
    private static boolean texturesBuilt = false;

    private static final int MAX_BLADES = 400000;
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
    private static final byte[] B_SKY_L = new byte[MAX_BLADES];
    private static final byte[] B_BLK_L = new byte[MAX_BLADES];
    private static final long[] B_BLOCK_KEY = new long[MAX_BLADES];
    private static int bladeCount = 0;

    private static final Set<Long> DIRTY_BLOCKS = ConcurrentHashMap.newKeySet();
    private static final Set<Long> GRASS_BLOCKS_SET = ConcurrentHashMap.newKeySet();

    private static int lastCenterX = Integer.MIN_VALUE;
    private static int lastCenterY = Integer.MIN_VALUE;
    private static int lastCenterZ = Integer.MIN_VALUE;
    private static int rebuildTimer = 0;
    private static long lastConfigHash = 0L;
    private static boolean lastReplaceVanilla = true;
    private static volatile boolean dirtyFlag = true;

    private static final int MAX_ENT = 64;
    private static final float[] ENT_X = new float[MAX_ENT];
    private static final float[] ENT_Y = new float[MAX_ENT];
    private static final float[] ENT_Z = new float[MAX_ENT];
    private static final float[] ENT_R = new float[MAX_ENT];
    private static int entCount = 0;

    private static final int MAX_TRAIL = 150;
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
    private static final BlockStateParticleEffect DIRT_DUST = new BlockStateParticleEffect(ParticleTypes.FALLING_DUST, Blocks.DIRT.getDefaultState());
    private static double currentGustStrength = 0.0;
    public static void markDirty() {
        dirtyFlag = true;
    }

    public static void onBlockChanged(BlockPos pos) {
        if (pos == null) return;
        DIRTY_BLOCKS.add(pos.asLong());
        DIRTY_BLOCKS.add(pos.down().asLong());
        DIRTY_BLOCKS.add(pos.up().asLong());
    }

    public static void reloadAroundPlayer(MinecraftClient client) {
        if (client == null || client.player == null || client.world == null) return;
        bladeCount = 0;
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
        rebuildTimer = 14;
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

        int w = 128, h = 512;
        NativeImage silkImg = new NativeImage(w, h, false);
        NativeImage ribImg = new NativeImage(w, h, false);
        float cx = (w - 1) * 0.5f;
        float maxHalf = w * 0.5f - 8.0f;

        for (int y = 0; y != h; y++) {
            float t = 1.0f - (y / (float) (h - 1));
            float silkHalfW = maxHalf * (float) Math.pow(Math.max(0.0f, 1.0f - t), 0.72);
            float ribHalfW = maxHalf * (0.94f - 0.50f * (float) Math.pow(t, 1.15));
            int ribLum = (int) (226 + 29 * t);

            for (int x = 0; x != w; x++) {
                float dist = Math.abs(x - cx);
                if (x >= 6 && w - 6 > x && y >= 6 && silkHalfW >= dist) {
                    int glow = (int) (240 + 15 * Math.max(0.0f, 1.0f - dist / Math.max(1.0f, silkHalfW)));
                    silkImg.setColor(x, y, (0xFF << 24) | (glow << 16) | (glow << 8) | glow);
                } else {
                    silkImg.setColor(x, y, 0x00000000);
                }

                if (x >= 6 && w - 6 > x && y >= 6 && ribHalfW >= dist) {
                    int ribCenter = Math.min(255, ribLum + (int) (8 * Math.max(0.0f, 1.0f - dist / Math.max(1.0f, ribHalfW))));
                    ribImg.setColor(x, y, (0xFF << 24) | (ribCenter << 16) | (ribCenter << 8) | ribCenter);
                } else {
                    ribImg.setColor(x, y, 0x00000000);
                }
            }
        }
        client.getTextureManager().registerTexture(TEX_SILK, new NativeImageBackedTexture(silkImg));
        client.getTextureManager().registerTexture(TEX_RIBBON, new NativeImageBackedTexture(ribImg));
    }
    private void onClientTick(MinecraftClient client) {
        if (client.world == null || client.player == null) return;
        ensureBladeTextures(client);
        DenseGrassConfig cfg = DenseGrassConfig.get();

        if (cfg.replaceVanillaGrass != lastReplaceVanilla) {
            lastReplaceVanilla = cfg.replaceVanillaGrass;
            if (client.worldRenderer != null) client.worldRenderer.reload();
        }

        if (!cfg.enabled) {
            bladeCount = 0;
            GRASS_BLOCKS_SET.clear();
            DIRTY_BLOCKS.clear();
            hasPlayerBox = false;
            return;
        }

        if (!DIRTY_BLOCKS.isEmpty()) {
            processDirtyBlocks(client.world, cfg);
        }

        Box pBox = client.player.getBoundingBox().expand(0.04, 0.0, 0.04);
        playerMinX = (float) pBox.minX;
        playerMaxX = (float) pBox.maxX;
        playerMinY = (float) pBox.minY;
        playerMaxY = (float) pBox.maxY;
        playerMinZ = (float) pBox.minZ;
        playerMaxZ = (float) pBox.maxZ;
        hasPlayerBox = true;

        entCount = 0;
        if (cfg.carvedFootpath) {
            if (!client.isPaused()) recordFootstep(client.world, client.player);
            Box scan = client.player.getBoundingBox().expand(20.0, 5.0, 20.0);
            for (Entity e : client.world.getOtherEntities(client.player, scan)) {
                if (entCount == MAX_ENT) break;
                if (e instanceof LivingEntity le && le.isAlive()) {
                    addCollider(le, MathHelper.clamp(le.getWidth() * 0.65f + 0.15f, 0.35f, 1.15f));
                } else if (e instanceof ItemEntity) {
                    addCollider(e, 0.34f);
                }
            }
        }

        if (!client.isPaused()) {
            updateAudioAndParticles(client, cfg);
        }

        int px = MathHelper.floor(client.player.getX());
        int py = MathHelper.floor(client.player.getY());
        int pz = MathHelper.floor(client.player.getZ());
        long cfgHash = hashConfig(cfg);

        if (rebuildTimer > 0) rebuildTimer--;
        boolean moved = Math.abs(px - lastCenterX) >= 5 || Math.abs(py - lastCenterY) >= 4 || Math.abs(pz - lastCenterZ) >= 5;

        if (dirtyFlag || cfgHash != lastConfigHash || (rebuildTimer == 0 && moved)) {
            buildGrassField(client.world, px, py, pz, cfg);
            lastCenterX = px;
            lastCenterY = py;
            lastCenterZ = pz;
            lastConfigHash = cfgHash;
            dirtyFlag = false;
            rebuildTimer = 14;
        }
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

            if (cfg.enableWindGusts && currentGustStrength > 0.65 && client.world.random.nextInt(15) == 0) {
                client.world.playSound(client.player, client.player.getBlockPos(),
                    SoundEvents.ITEM_ELYTRA_FLYING, SoundCategory.AMBIENT,
                    cfg.grassRustleVolume * 0.45f, 0.6f);
            }
        }

        if (cfg.enableDirtDust) {
            if (cfg.enableWindGusts && currentGustStrength > 0.6 && client.world.random.nextInt(3) == 0) {
                double rx = client.player.getX() + (client.world.random.nextDouble() - 0.5) * 10.0;
                double ry = client.player.getY() + 0.3 + client.world.random.nextDouble() * 0.8;
                double rz = client.player.getZ() + (client.world.random.nextDouble() - 0.5) * 10.0;
                BlockPos checkPos = BlockPos.ofFloored(rx, ry, rz);
                if (hasDenseGrassAt(checkPos.down())) {
                    client.world.addParticle(DIRT_DUST, rx, ry, rz, 0.84 * 0.15, 0.02, 0.54 * 0.15);
                }
            }

            if (client.player.isSprinting() && client.player.isOnGround() && hasDenseGrassAt(client.player.getBlockPos())) {
                client.world.addParticle(DIRT_DUST,
                    client.player.getX() + (client.world.random.nextDouble() - 0.5) * 0.4,
                    client.player.getY() + 0.15,
                    client.player.getZ() + (client.world.random.nextDouble() - 0.5) * 0.4,
                    0.0, 0.04, 0.0);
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
        boolean isWild = cfg.grassStyle == GrassStyle.WILD_MEADOW;
        boolean isBand = cfg.grassStyle == GrassStyle.BANDED_RIBBON;
        float varNorm = MathHelper.clamp((cfg.heightVariance - 1.0f) / 99.0f, 0.0f, 1.0f);

        for (long ck : changedKeys) {
            GRASS_BLOCKS_SET.remove(ck);
            int bx = BlockPos.unpackLongX(ck);
            int by = BlockPos.unpackLongY(ck);
            int bz = BlockPos.unpackLongZ(ck);
            if (!world.isChunkLoaded(bx >> 4, bz >> 4)) continue;
            if (!isValidGrassSurface(world, bx, by, bz)) continue;
            populateSingleBlock(world, bx, by, bz, targetPerBlock, isWild, isBand, varNorm, cfg);
        }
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
        B_MIN_X[dst] = B_MIN_X[src];
        B_MAX_X[dst] = B_MAX_X[src];
        B_MIN_Z[dst] = B_MIN_Z[src];
        B_MAX_Z[dst] = B_MAX_Z[src];
        B_SKY_L[dst] = B_SKY_L[src];
        B_BLK_L[dst] = B_BLK_L[src];
        B_BLOCK_KEY[dst] = B_BLOCK_KEY[src];
    }

    private void addCollider(Entity e, float radius) {
        ENT_X[entCount] = (float) e.getX();
        ENT_Y[entCount] = (float) e.getY();
        ENT_Z[entCount] = (float) e.getZ();
        ENT_R[entCount] = radius;
        entCount++;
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
    private static void buildGrassField(World world, int cx, int cy, int cz, DenseGrassConfig cfg) {
        bladeCount = 0;
        GRASS_BLOCKS_SET.clear();
        int radius = MathHelper.clamp(cfg.viewRadiusBlocks, 16, 96);
        int radSq = radius * radius;
        int targetPerBlock = MathHelper.clamp(cfg.strandsPerBlock, 8, 220);
        boolean isWild = cfg.grassStyle == GrassStyle.WILD_MEADOW;
        boolean isBand = cfg.grassStyle == GrassStyle.BANDED_RIBBON;
        float varNorm = MathHelper.clamp((cfg.heightVariance - 1.0f) / 99.0f, 0.0f, 1.0f);

        for (int ox = -radius; ox <= radius; ox++) {
            for (int oz = -radius; oz <= radius; oz++) {
                int distSq = ox * ox + oz * oz;
                if (distSq > radSq) continue;

                int bx = cx + ox;
                int bz = cz + oz;
                if (!world.isChunkLoaded(bx >> 4, bz >> 4)) continue;

                if (cfg.meadowSparsity > 0.005f) {
                    float patch = hashFloat(bx >> 2, 17, bz >> 2);
                    if (cfg.meadowSparsity > patch) continue;
                }

                int foundLayers = 0;
                for (int dy = 20; dy >= -20; dy--) {
                    int by = cy + dy;
                    if (!isValidGrassSurface(world, bx, by, bz)) continue;
                    foundLayers++;
                    if (foundLayers > 2) break;

                    int count = distSq > 900 ? Math.max(4, targetPerBlock / 6) : (distSq > 256 ? Math.max(8, targetPerBlock / 3) : targetPerBlock);
                    populateSingleBlock(world, bx, by, bz, count, isWild, isBand, varNorm, cfg);
                    if (bladeCount == MAX_BLADES) return;
                }
            }
        }
    }

    private static void populateSingleBlock(World world, int bx, int by, int bz, int baseCount,
                                            boolean isWild, boolean isBand, float varNorm, DenseGrassConfig cfg) {
        long groundKey = BlockPos.asLong(bx, by, bz);
        GRASS_BLOCKS_SET.add(groundKey);

        MUT_POS.set(bx, by + 1, bz);
        boolean hasPetals = world.getBlockState(MUT_POS).isOf(Blocks.PINK_PETALS);
        int count = hasPetals ? Math.max(6, baseCount / 3) : baseCount;
        long blockHash = hashBlock(bx, by, bz);

        int clumpCount = Math.max(6, Math.min(10, count / 4));
        for (int c = 0; c != clumpCount; c++) {
            long cSeed = mix(blockHash, (c + 1L) * 918273645L);
            float clumpX = bx - 0.12f + nextFloat(cSeed, 1) * 1.24f;
            float clumpZ = bz - 0.12f + nextFloat(cSeed, 2) * 1.24f;
            float clumpRadius = 0.25f + nextFloat(cSeed, 3) * 0.25f;

            int inClump = (count / clumpCount) + (c == 0 ? (count % clumpCount) : 0);
            for (int b = 0; b != inClump; b++) {
                if (bladeCount == MAX_BLADES) return;
                long s = mix(cSeed, (b + 1L) * 2654435761L);

                float rNorm = (nextFloat(s, 1) + nextFloat(s, 2)) * 0.5f;
                float theta = nextFloat(s, 3) * 6.283185f;
                float wx = clumpX + MathHelper.cos(theta) * (rNorm * clumpRadius);
                float wz = clumpZ + MathHelper.sin(theta) * (rNorm * clumpRadius);

                float heightWave = 0.5f + 0.5f * (MathHelper.sin(wx * 0.28f + wz * 0.22f) * MathHelper.cos(wx * 0.19f - wz * 0.31f));

                int realBx = MathHelper.floor(wx);
                int realBz = MathHelper.floor(wz);
                int realBy = (realBx == bx && realBz == bz) ? by : findNearbyGrass(world, realBx, by, realBz);
                if (realBy == Integer.MIN_VALUE) continue;

                float localX = wx - realBx;
                float localZ = wz - realBz;
                if (0.05f > localX && !isValidGrassSurface(world, realBx - 1, realBy, realBz)) wx = realBx + 0.05f;
                if (localX > 0.95f && !isValidGrassSurface(world, realBx + 1, realBy, realBz)) wx = realBx + 0.95f;
                if (0.05f > localZ && !isValidGrassSurface(world, realBx, realBy, realBz - 1)) wz = realBz + 0.05f;
                if (localZ > 0.95f && !isValidGrassSurface(world, realBx, realBy, realBz + 1)) wz = realBz + 0.95f;

                float ang = nextFloat(s, 4) * 6.283185f;
                float waveScale = 1.0f + (heightWave - 0.5f) * (varNorm * 2.2f);
                float baseH = (0.44f + nextFloat(s, 5) * 0.20f) * Math.max(0.18f, waveScale);
                float wMult = 1.0f;
                float extraLean = 0.0f;

                if (varNorm > 0.05f && 0.14f > nextFloat(s, 6)) {
                    baseH *= (1.25f + nextFloat(s, 7) * (varNorm * 1.6f));
                    wMult = 1.12f;
                    extraLean = 0.10f + nextFloat(s, 8) * 0.12f;
                }
                if (isWild) baseH *= (1.15f + nextFloat(s, 13) * 0.25f);

                float baseW = isBand ? 0.048f : (isWild ? 0.056f : 0.064f);
                float lean = (isWild ? 0.20f : (isBand ? 0.08f : 0.10f)) + nextFloat(s, 9) * 0.12f + extraLean;

                int idx = bladeCount++;
                B_X[idx] = wx;
                B_Y[idx] = realBy + 0.96f;
                B_Z[idx] = wz;
                B_H[idx] = baseH * cfg.strandHeight;
                B_W[idx] = baseW * cfg.strandWidth * wMult;
                B_SIN[idx] = MathHelper.sin(ang);
                B_COS[idx] = MathHelper.cos(ang);
                B_LEAN[idx] = lean;
                B_PHASE[idx] = nextFloat(s, 10) * 6.283185f;
                B_MIN_X[idx] = isBlockedSide(world, realBx - 1, realBy + 1, realBz) ? realBx + 0.04f : realBx - 2.0f;
                B_MAX_X[idx] = isBlockedSide(world, realBx + 1, realBy + 1, realBz) ? realBx + 0.96f : realBx + 3.0f;
                B_MIN_Z[idx] = isBlockedSide(world, realBx, realBy + 1, realBz - 1) ? realBz + 0.04f : realBz - 2.0f;
                B_MAX_Z[idx] = isBlockedSide(world, realBx, realBy + 1, realBz + 1) ? realBz + 0.96f : realBz + 3.0f;
                B_BLOCK_KEY[idx] = BlockPos.asLong(realBx, realBy, realBz);
                computeNaturalBiomeColors(world, realBx, realBy + 1, realBz, idx, nextFloat(s, 12), cfg);
            }
        }
    }
    private static boolean isBlockedSide(World world, int x, int y, int z) {
        MUT_POS.set(x, y, z);
        BlockState st = world.getBlockState(MUT_POS);
        return st.isOpaqueFullCube(world, MUT_POS) || !st.getFluidState().isEmpty();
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

    private static int findNearbyGrass(World world, int bx, int baseY, int bz) {
        for (int dy = 1; dy >= -1; dy--) {
            if (isValidGrassSurface(world, bx, baseY + dy, bz)) return baseY + dy;
        }
        return Integer.MIN_VALUE;
    }

    private static void computeNaturalBiomeColors(World world, int bx, int by, int bz, int idx, float shadeVar, DenseGrassConfig cfg) {
        MUT_POS.set(bx, by, bz);
        int grassCol = cfg.biomeColorSync ? BiomeColors.getGrassColor(world, MUT_POS) : 0x7CBD6B;

        float r = ((grassCol >> 16) & 0xFF) / 255.0f;
        float g = ((grassCol >> 8) & 0xFF) / 255.0f;
        float b = (grassCol & 0xFF) / 255.0f;

        int skyLight = world.getLightLevel(LightType.SKY, MUT_POS);
        int blockLight = world.getLightLevel(LightType.BLOCK, MUT_POS);
        B_SKY_L[idx] = (byte) skyLight;
        B_BLK_L[idx] = (byte) blockLight;

        float shade = 1.0f;
        if (cfg.shaderShadowSync) {
            shade = 0.62f + (skyLight / 15.0f) * 0.38f;
        }

        float bladeShade = 0.88f + shadeVar * 0.18f;

        B_R0[idx] = r * 0.66f * shade * bladeShade;
        B_G0[idx] = g * 0.70f * shade * bladeShade;
        B_B0[idx] = b * 0.62f * shade * bladeShade;

        float warmShift = (shadeVar - 0.5f) * Math.min(0.10f, cfg.hueShiftDeg / 350.0f);
        float bright = Math.min(1.10f, cfg.fieldBrightness * (0.95f + (cfg.tipBrightness - 1.0f) * 0.35f)) * shade * bladeShade;
        B_R1[idx] = MathHelper.clamp((r * (1.0f + warmShift)) * bright, 0.0f, 1.0f);
        B_G1[idx] = MathHelper.clamp((g * (1.0f + Math.abs(warmShift) * 0.45f)) * bright, 0.0f, 1.0f);
        B_B1[idx] = MathHelper.clamp((b * (1.0f - warmShift * 0.5f)) * bright, 0.0f, 1.0f);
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
        float fadeSq = (maxR * 0.80f) * (maxR * 0.80f);

        long nowTick = context.world().getTime();
        float tSec = (nowTick + context.tickCounter().getTickDelta(false)) * 0.05f;

        double rawWave = Math.sin(tSec * 0.25) * Math.cos(tSec * 0.11);
        double gustFactor = cfg.enableWindGusts ? Math.pow(Math.max(0.0, rawWave), 6.0) : 0.0;
        currentGustStrength = gustFactor;

        float skyDarkness = context.world().getSkyBrightness(1.0f);

        float speed = cfg.rippleSpeed * 3.8f * (1.0f + (float) (gustFactor * 2.2f));
        float strength = cfg.rippleStrength * (1.0f + (float) (gustFactor * 1.6f));
        float flutter = cfg.tipFlutter * 0.14f;
        float sheenStr = cfg.windSheen;
        float recTicks = Math.max(10.0f, cfg.pathRecoverySec * 20.0f);
        float pathRad = MathHelper.clamp(cfg.pathWidth, 0.25f, 1.10f);
        float pathRadSq = pathRad * pathRad;
        float stepPush = cfg.trampleForce;
        float reach = MathHelper.clamp(cfg.tipColorReach, 0.0f, 0.70f);
        float curvePow = MathHelper.clamp(cfg.gradientCurve, 0.30f, 3.00f);
        boolean isBand = cfg.grassStyle == GrassStyle.BANDED_RIBBON;

        MatrixStack matrices = context.matrixStack();
        matrices.push();
        matrices.translate(-camX, -camY, -camZ);
        Matrix4f mat = matrices.peek().getPositionMatrix();

        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.disableBlend();
        RenderSystem.setShaderTexture(0, isBand ? TEX_RIBBON : TEX_SILK);
        GlStateManager._texParameter(GlConst.GL_TEXTURE_2D, GlConst.GL_TEXTURE_WRAP_S, GlConst.GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GlConst.GL_TEXTURE_2D, GlConst.GL_TEXTURE_WRAP_T, GlConst.GL_CLAMP_TO_EDGE);
        RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);

        BufferBuilder buf = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
        int drawn = 0;

        for (int i = 0; i != bladeCount; i++) {
            float bx = B_X[i], bz = B_Z[i];
            float dx = bx - camX, dz = bz - camZ;
            float distSq = dx * dx + dz * dz;
            if (distSq > maxRSq) continue;
            if (distSq > 16.0f && -2.2f > (dx * lookX + dz * lookZ)) continue;

            float h = B_H[i];
            if (distSq > fadeSq) {
                h *= Math.max(0.05f, 1.0f - (distSq - fadeSq) / (maxRSq - fadeSq));
            }

            float by = B_Y[i], w = B_W[i], sinA = B_SIN[i], cosA = B_COS[i];

            float steadyLean = strength * 0.36f;
            float surge = 0.5f + 0.5f * MathHelper.sin((bx * 0.62f + bz * 0.44f) - tSec * speed * 1.35f);
            float micro1 = MathHelper.sin((bx * 1.15f - bz * 0.85f) - tSec * speed * 1.65f + B_PHASE[i] * 0.2f);
            float micro2 = MathHelper.sin((bx * -0.75f + bz * 1.25f) - tSec * speed * 1.40f);
            float microRipple = Math.max(0.0f, micro1 * 0.55f + micro2 * 0.45f) * (strength * 0.38f);
            float gustPush = (surge * surge) * (strength * 0.55f) + microRipple;

            float whipPhase = tSec * speed * 4.5f + B_PHASE[i] + (bx + bz) * 1.2f;
            float flutX = MathHelper.sin(whipPhase) * flutter * (0.45f + surge) * h;
            float flutZ = MathHelper.cos(whipPhase * 0.92f) * flutter * (0.45f + surge) * h;

            float totalWind = steadyLean + gustPush;
            float bendX = (cosA * B_LEAN[i] * 0.65f + totalWind * 0.84f) * h;
            float bendZ = (sinA * B_LEAN[i] * 0.65f + totalWind * 0.54f) * h;
            float squash = Math.min(0.40f, totalWind * 0.32f);

            float lightMulR = 1.0f, lightMulG = 1.0f, lightMulB = 1.0f;
            if (cfg.enableNightLighting) {
                float skyLvl = (B_SKY_L[i] / 15.0f) * skyDarkness;
                float blkLvl = B_BLK_L[i] / 15.0f;
                float combined = Math.max(0.14f, Math.max(skyLvl, blkLvl));
                float warmTorch = Math.max(0.0f, blkLvl - skyLvl);
                lightMulR = Math.min(1.0f, combined + warmTorch * 0.14f);
                lightMulG = Math.min(1.0f, combined + warmTorch * 0.05f);
                lightMulB = Math.min(1.0f, combined * (1.0f - warmTorch * 0.12f));
            }

            float sheen = 1.0f + gustPush * sheenStr * 0.25f;
            float r0 = B_R0[i] * lightMulR;
            float g0 = B_G0[i] * lightMulG;
            float b0 = B_B0[i] * lightMulB;
            float r1 = Math.min(1.0f, B_R1[i] * sheen) * lightMulR;
            float g1c = Math.min(1.0f, B_G1[i] * sheen) * lightMulG;
            float b1 = Math.min(1.0f, B_B1[i] * sheen) * lightMulB;

            if (cfg.carvedFootpath && 625.0f > distSq) {
                for (int e = 0; e != entCount; e++) {
                    float ex = bx - ENT_X[e], ez = bz - ENT_Z[e];
                    float eDistSq = ex * ex + ez * ez;
                    float er = ENT_R[e];
                    if (er * er > eDistSq && 1.3f > Math.abs(by - ENT_Y[e])) {
                        float dist = Math.max(0.04f, MathHelper.sqrt(eDistSq));
                        float push = (1.0f - dist / er) * stepPush;
                        bendX += (ex / dist) * push * h * 0.90f;
                        bendZ += (ez / dist) * push * h * 0.90f;
                        squash = Math.max(squash, Math.min(0.84f, push * 0.72f));
                    }
                }
                for (int t = 0; t != MAX_TRAIL; t++) {
                    long age = nowTick - TR_TICK[t];
                    if (0 > age || age > recTicks) continue;
                    float tx = bx - TR_X[t], tz = bz - TR_Z[t];
                    float tDistSq = tx * tx + tz * tz;
                    if (pathRadSq > tDistSq && 1.2f > Math.abs(by - TR_Y[t])) {
                        float f = (1.0f - MathHelper.sqrt(tDistSq) / pathRad) * (1.0f - age / recTicks) * stepPush;
                        float side = (tx * TR_DZ[t] - tz * TR_DX[t]) >= 0.0f ? 1.0f : -1.0f;
                        bendX += (-TR_DZ[t] * side + tx * 0.3f) * f * h * 0.95f;
                        bendZ += (TR_DX[t] * side + tz * 0.3f) * f * h * 0.95f;
                        squash = Math.max(squash, Math.min(0.88f, f * 0.78f));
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

            int lod = distSq > 484.0f ? 2 : (distSq > 64.0f ? 1 : 0);
            drawTexturedArcBlade(buf, mat, bx, by, bz, h * (1.0f - squash), w, sinA, cosA, bendX, bendZ,
                    flutX, flutZ, r0, g0, b0, r1, g1c, b1, reach, curvePow, lod);
            drawn++;
        }

        if (drawn > 0) BufferRenderer.drawWithGlobalProgram(buf.end());
        RenderSystem.enableCull();
        matrices.pop();
    }
    private static void drawTexturedArcBlade(BufferBuilder buf, Matrix4f mat, float bx, float by, float bz,
                                             float h, float w, float sinA, float cosA, float bendX, float bendZ,
                                             float flutX, float flutZ, float r0, float g0, float b0,
                                             float r1, float g1, float b1, float reach, float curvePow, int lod) {
        float px = -sinA * w, pz = cosA * w;
        if (lod == 2) {
            buf.vertex(mat, bx - px, by, bz - pz).texture(0.05f, 0.98f).color(r0, g0, b0, 1.0f);
            buf.vertex(mat, bx + px, by, bz + pz).texture(0.95f, 0.98f).color(r0, g0, b0, 1.0f);
            buf.vertex(mat, bx + bendX + flutX + px, by + h, bz + bendZ + flutZ + pz).texture(0.95f, 0.02f).color(r1, g1, b1, 1.0f);
            buf.vertex(mat, bx + bendX + flutX - px, by + h, bz + bendZ + flutZ - pz).texture(0.05f, 0.02f).color(r1, g1, b1, 1.0f);
            return;
        }

        float lockEnd = 1.0f - reach;
        float f2 = 0.72f;
        float m2 = lockEnd >= f2 ? 0.0f : (float) Math.pow((f2 - lockEnd) / Math.max(0.01f, reach), curvePow);
        float rB = r0 + (r1 - r0) * m2, gB = g0 + (g1 - g0) * m2, bB = b0 + (b1 - b0) * m2;

        if (lod == 1) {
            float xm = bx + bendX * 0.42f, ym = by + h * 0.55f, zm = bz + bendZ * 0.42f;
            float xt = bx + bendX + flutX, yt = by + h,         zt = bz + bendZ + flutZ;

            buf.vertex(mat, bx - px, by, bz - pz).texture(0.05f, 0.98f).color(r0, g0, b0, 1.0f);
            buf.vertex(mat, bx + px, by, bz + pz).texture(0.95f, 0.98f).color(r0, g0, b0, 1.0f);
            buf.vertex(mat, xm + px, ym, zm + pz).texture(0.95f, 0.45f).color(rB, gB, bB, 1.0f);
            buf.vertex(mat, xm - px, ym, zm - pz).texture(0.05f, 0.45f).color(rB, gB, bB, 1.0f);

            buf.vertex(mat, xm - px, ym, zm - pz).texture(0.05f, 0.45f).color(rB, gB, bB, 1.0f);
            buf.vertex(mat, xm + px, ym, zm + pz).texture(0.95f, 0.45f).color(rB, gB, bB, 1.0f);
            buf.vertex(mat, xt + px, yt, zt + pz).texture(0.95f, 0.02f).color(r1, g1, b1, 1.0f);
            buf.vertex(mat, xt - px, yt, zt - pz).texture(0.05f, 0.02f).color(r1, g1, b1, 1.0f);
            return;
        }

        float f1 = 0.36f;
        float m1 = lockEnd >= f1 ? 0.0f : (float) Math.pow((f1 - lockEnd) / Math.max(0.01f, reach), curvePow);
        float rA = r0 + (r1 - r0) * m1, gA = g0 + (g1 - g0) * m1, bA = b0 + (b1 - b0) * m1;

        float x1 = bx + bendX * 0.14f, y1 = by + h * f1, z1 = bz + bendZ * 0.14f;
        float x2 = bx + bendX * 0.50f, y2 = by + h * f2, z2 = bz + bendZ * 0.50f;
        float x3 = bx + bendX + flutX, y3 = by + h,      z3 = bz + bendZ + flutZ;

        buf.vertex(mat, bx - px, by, bz - pz).texture(0.05f, 0.98f).color(r0, g0, b0, 1.0f);
        buf.vertex(mat, bx + px, by, bz + pz).texture(0.95f, 0.98f).color(r0, g0, b0, 1.0f);
        buf.vertex(mat, x1 + px, y1, z1 + pz).texture(0.95f, 0.64f).color(rA, gA, bA, 1.0f);
        buf.vertex(mat, x1 - px, y1, z1 - pz).texture(0.05f, 0.64f).color(rA, gA, bA, 1.0f);

        buf.vertex(mat, x1 - px, y1, z1 - pz).texture(0.05f, 0.64f).color(rA, gA, bA, 1.0f);
        buf.vertex(mat, x1 + px, y1, z1 + pz).texture(0.95f, 0.64f).color(rA, gA, bA, 1.0f);
        buf.vertex(mat, x2 + px, y2, z2 + pz).texture(0.95f, 0.28f).color(rB, gB, bB, 1.0f);
        buf.vertex(mat, x2 - px, y2, z2 - pz).texture(0.05f, 0.28f).color(rB, gB, bB, 1.0f);

        buf.vertex(mat, x2 - px, y2, z2 - pz).texture(0.05f, 0.28f).color(rB, gB, bB, 1.0f);
        buf.vertex(mat, x2 + px, y2, z2 + pz).texture(0.95f, 0.28f).color(rB, gB, bB, 1.0f);
        buf.vertex(mat, x3 + px, y3, z3 + pz).texture(0.95f, 0.02f).color(r1, g1, b1, 1.0f);
        buf.vertex(mat, x3 - px, y3, z3 - pz).texture(0.05f, 0.02f).color(r1, g1, b1, 1.0f);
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
        h = (h ^ Float.floatToIntBits(cfg.tipColorReach)) * 1099511628211L;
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
