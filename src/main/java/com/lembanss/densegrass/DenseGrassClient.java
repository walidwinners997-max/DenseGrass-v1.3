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
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.gl.VertexBuffer;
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

    private static VertexBuffer STATIC_VBO = null;
    private static boolean vboReady = false;
    private static Vec3d vboAnchor = Vec3d.ZERO;

    private static class NearBlade {
        final float x, y, z, h, sinA, cosA, hash;
        final float r0, g0, b0, rTop, gTop, bTop;
        final int pattern;
        NearBlade(float x, float y, float z, float h, float sinA, float cosA, float hash,
                  float r0, float g0, float b0, float rTop, float gTop, float bTop, int pattern) {
            this.x = x; this.y = y; this.z = z; this.h = h;
            this.sinA = sinA; this.cosA = cosA; this.hash = hash;
            this.r0 = r0; this.g0 = g0; this.b0 = b0;
            this.rTop = rTop; this.gTop = gTop; this.bTop = bTop;
            this.pattern = pattern;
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
    private static final List<NearBlade> NEAR_BLADES = new ArrayList<>();
    private static final List<TrailNode> TRAIL_NODES = new ArrayList<>();
    private static final List<LeafParticle> LEAF_PARTICLES = new ArrayList<>();

    private static int lastBuildX = Integer.MAX_VALUE;
    private static int lastBuildZ = Integer.MAX_VALUE;
    private static int lastConfigHash = 0;
    private static double fluidTime = 14.2;
    private static long lastNanoTime = 0L;
    private static double lastPlayerX = 0.0, lastPlayerZ = 0.0;
    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.world == null || client.player == null) return;
            DenseGrassConfig cfg = DenseGrassConfig.get();
            if (!cfg.enabled) {
                vboReady = false;
                NEAR_BLADES.clear();
                TRAIL_NODES.clear();
                LEAF_PARTICLES.clear();
                return;
            }

            int cfgHash = computeConfigHash(cfg);
            int px = client.player.getBlockX();
            int pz = client.player.getBlockZ();
            int moveDist = Math.abs(px - lastBuildX) + Math.abs(pz - lastBuildZ);

            if (!vboReady || cfgHash != lastConfigHash || moveDist >= 12) {
                lastBuildX = px;
                lastBuildZ = pz;
                lastConfigHash = cfgHash;
                rebuildGrassFields(client, cfg);
            }
            updateTrails(client, cfg);
            updateParticles(client, cfg);
        });

        WorldRenderEvents.AFTER_ENTITIES.register(this::renderDenseGrass);
    }

    private static int computeConfigHash(DenseGrassConfig cfg) {
        int h = cfg.strandsPerBlock * 31 + Float.floatToIntBits(cfg.meadowSparsity);
        h = h * 31 + Float.floatToIntBits(cfg.strandHeight);
        h = h * 31 + Float.floatToIntBits(cfg.heightVariance);
        h = h * 31 + Float.floatToIntBits(cfg.strandWidth);
        h = h * 31 + cfg.viewRadiusBlocks;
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

    private static float hash2D(int x, int z) {
        int n = x * 374761393 + z * 668265263;
        n = (n ^ (n >> 13)) * 1274126177;
        return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0f;
    }
    private void rebuildGrassFields(MinecraftClient client, DenseGrassConfig cfg) {
        BlockPos pPos = client.player.getBlockPos();
        Vec3d anchor = new Vec3d(pPos.getX(), pPos.getY(), pPos.getZ());

        int radius = Math.max(16, Math.min(128, cfg.viewRadiusBlocks));
        float maxDist = radius;
        float maxDistSq = maxDist * maxDist;
        float meltStart = maxDist * 0.68f;
        float meltRange = maxDist - meltStart;

        int minX = pPos.getX() - radius;
        int maxX = pPos.getX() + radius;
        int minZ = pPos.getZ() - radius;
        int maxZ = pPos.getZ() + radius;
        int minY = Math.max(client.world.getBottomY(), pPos.getY() - 12);
        int maxY = Math.min(client.world.getTopY() - 1, pPos.getY() + 12);

        boolean isRibbon = (cfg.grassType == DenseGrassConfig.GrassType.BANDED_RIBBON);
        boolean isWild = (cfg.grassType == DenseGrassConfig.GrassType.WILD_MEADOW);

        float baseH = cfg.strandHeight * (isWild ? 1.24f : 1.00f);
        float baseW = 0.115f * cfg.strandWidth * (isRibbon ? 1.18f : 1.00f);
        float sparsity = MathHelper.clamp(cfg.meadowSparsity, 0.0f, 0.98f);
        float bright = cfg.fieldBrightness * (cfg.shaderShadowSync ? 0.82f : 1.00f);
        float hueShiftRad = (cfg.leafHueShiftDeg / 180.0f) * 3.14159f;
        float rootMult = cfg.rootTintMult;
        float tipMult = cfg.tipGlowMult;
        float gradPow = Math.max(0.30f, cfg.gradientCurve);

        List<NearBlade> newNear = new ArrayList<>(12000);
        BufferBuilder buffer = Tessellator.getInstance().begin(
            VertexFormat.DrawMode.TRIANGLES,
            VertexFormats.POSITION_COLOR
        );
        int vertexCount = 0;
        BlockPos.Mutable mPos = new BlockPos.Mutable();

        for (int x = minX; x != maxX + 1; x++) {
            float dx = (x + 0.5f) - pPos.getX();
            for (int z = minZ; z != maxZ + 1; z++) {
                float dz = (z + 0.5f) - pPos.getZ();
                float distSq = dx * dx + dz * dz;
                if (distSq > maxDistSq) continue;

                if (sparsity > 0.01f) {
                    float sparseField = (MathHelper.sin(x * 0.17f + z * 0.13f) + MathHelper.cos(x * 0.11f - z * 0.19f)) * 0.25f + 0.5f;
                    if (sparsity > sparseField) continue;
                }

                for (int y = maxY; y != minY - 1; y--) {
                    mPos.set(x, y, z);
                    BlockState state = client.world.getBlockState(mPos);
                    if (state.isOf(Blocks.GRASS_BLOCK)) {
                        mPos.set(x, y + 1, z);
                        BlockState above = client.world.getBlockState(mPos);
                        boolean validTop = (above.isAir() && above.getFluidState().isEmpty())
                            || (cfg.replaceVanillaGrass && (above.isOf(Blocks.SHORT_GRASS) || above.isOf(Blocks.TALL_GRASS)));
                        if (validTop) {
                            mPos.set(x, y, z);
                            int color = BiomeColors.getGrassColor(client.world, mPos);
                            float rBlock = ((color >> 16) & 255) / 255.0f;
                            float gBlock = ((color >> 8) & 255) / 255.0f;
                            float bBlock = (color & 255) / 255.0f;

                            float dist = MathHelper.sqrt(distSq);
                            boolean isNearZone = 18.0f > dist;
                            float horizon = 1.0f;
                            if (dist > meltStart && meltRange > 0.001f) {
                                float ht = (dist - meltStart) / meltRange;
                                horizon = MathHelper.clamp(1.0f - (ht * ht * (3.0f - 2.0f * ht)), 0.0f, 1.0f);
                            }

                            float rawDens = cfg.strandsPerBlock * horizon;
                            if (dist > 28.0f) {
                                rawDens = Math.min(rawDens, Math.max(4.0f, cfg.strandsPerBlock * 0.20f) * horizon);
                            } else if (dist > 18.0f) {
                                rawDens = Math.min(rawDens, Math.max(8.0f, cfg.strandsPerBlock * 0.45f));
                            }
                            int count = Math.max(1, Math.min(160, (int) rawDens));
                            for (int k = 0; k != count; k++) {
                                float u = hash2D(x * 197 + k * 53, z * 233 - k * 29);
                                float v = hash2D(x * 251 - k * 37, z * 179 + k * 61);

                                float wx = (x + 0.5f) + ((u - 0.5f) * 3.0f);
                                float wz = (z + 0.5f) + ((v - 0.5f) * 3.0f);
                                float wy = y + 1.0f;

                                float bHash = hash2D((int) (wx * 53.0f + k * 11), (int) (wz * 53.0f - k * 13));

                                float varRatio = cfg.heightVariance / 1.50f;
                                float minMult = MathHelper.lerp(varRatio, 1.0f, 0.25f);
                                float maxMult = MathHelper.lerp(varRatio, 1.0f, 2.25f);
                                float shapedHash = bHash * bHash;
                                float h = baseH * MathHelper.lerp(shapedHash, minMult, maxMult) * horizon;
                                if (0.04f > h) continue;

                                float ang = bHash * 6.283185f;
                                float sinA = MathHelper.sin(ang);
                                float cosA = MathHelper.cos(ang);

                                float hShift = (bHash - 0.5f) * hueShiftRad;
                                float rBase = MathHelper.clamp(rBlock * rootMult * bright, 0.0f, 1.0f);
                                float gBase = MathHelper.clamp(gBlock * rootMult * bright, 0.0f, 1.0f);
                                float bBase = MathHelper.clamp(bBlock * rootMult * bright, 0.0f, 1.0f);

                                float curveFactor = (float) Math.pow(0.75f, 1.0f / gradPow);
                                float rTop = MathHelper.clamp((rBlock * tipMult * curveFactor + hShift * 0.28f) * bright, 0.0f, 1.0f);
                                float gTop = MathHelper.clamp((gBlock * tipMult * curveFactor - Math.abs(hShift) * 0.08f) * bright, 0.0f, 1.0f);
                                float bTop = MathHelper.clamp((bBlock * tipMult * 0.85f * curveFactor) * bright, 0.0f, 1.0f);

                                int pattern = ((int) (bHash * 30.0f)) % 3;

                                if (isNearZone) {
                                    newNear.add(new NearBlade(wx, wy, wz, h, sinA, cosA, bHash, rBase, gBase, bBase, rTop, gTop, bTop, pattern));
                                    continue;
                                }

                                float halfW = baseW * 0.52f * 1.32f;
                                float sX = -sinA * halfW;
                                float sZ = cosA * halfW;
                                float lean = (isWild ? 0.20f : 0.11f) * h;
                                float windBias = (cfg.breezeForce / 1000.0f) * 0.22f * h;
                                float lX = cosA * lean + 0.85f * windBias;
                                float lZ = sinA * lean + 0.52f * windBias;

                                float rx = (float) (wx - anchor.x);
                                float ry = (float) (wy - anchor.y);
                                float rz = (float) (wz - anchor.z);

                                if (isRibbon) {
                                    float[] bandMult = (pattern == 0)
                                        ? new float[]{1.0f, 0.93f, 0.98f, 1.04f}
                                        : ((pattern == 1)
                                            ? new float[]{1.0f, 1.02f, 0.95f, 0.99f}
                                            : new float[]{1.0f, 0.96f, 1.03f, 0.91f});

                                    float prevX = rx, prevY = ry, prevZ = rz;
                                    float prevSX = sX, prevSZ = sZ;

                                    for (int s = 1; s != 5; s++) {
                                        float frac = s * 0.25f;
                                        float curX = rx + lX * (frac * frac);
                                        float curY = ry + h * frac;
                                        float curZ = rz + lZ * (frac * frac);
                                        float wProf = 1.0f - frac * 0.28f;
                                        float curSX = sX * wProf;
                                        float curSZ = sZ * wProf;

                                        float cR, cG, cB;
                                        if (s == 1) {
                                            cR = rBase; cG = gBase; cB = bBase;
                                        } else {
                                            float m = bandMult[s - 1];
                                            float mix = (float) Math.pow((s - 1) / 3.0f, gradPow);
                                            cR = MathHelper.clamp(MathHelper.lerp(mix, rBase, rTop) * m, 0.0f, 1.0f);
                                            cG = MathHelper.clamp(MathHelper.lerp(mix, gBase, gTop) * m, 0.0f, 1.0f);
                                            cB = MathHelper.clamp(MathHelper.lerp(mix, bBase, bTop) * m, 0.0f, 1.0f);
                                        }

                                        buffer.vertex(prevX - prevSX, prevY, prevZ - prevSZ).color(cR, cG, cB, 1.0f);
                                        buffer.vertex(prevX + prevSX, prevY, prevZ + prevSZ).color(cR, cG, cB, 1.0f);
                                        buffer.vertex(curX + curSX, curY, curZ + curSZ).color(cR, cG, cB, 1.0f);

                                        buffer.vertex(prevX - prevSX, prevY, prevZ - prevSZ).color(cR, cG, cB, 1.0f);
                                        buffer.vertex(curX + curSX, curY, curZ + curSZ).color(cR, cG, cB, 1.0f);
                                        buffer.vertex(curX - curSX, curY, curZ - curSZ).color(cR, cG, cB, 1.0f);
                                        vertexCount += 6;

                                        prevX = curX; prevY = curY; prevZ = curZ;
                                        prevSX = curSX; prevSZ = curSZ;
                                    }
                                } else {
                                    float midX = rx + lX * 0.25f;
                                    float midY = ry + h * 0.30f;
                                    float midZ = rz + lZ * 0.25f;
                                    float mSX = sX * 0.72f;
                                    float mSZ = sZ * 0.72f;

                                    float topX = rx + lX;
                                    float topY = ry + h;
                                    float topZ = rz + lZ;

                                    buffer.vertex(rx - sX, ry, rz - sZ).color(rBase, gBase, bBase, 1.0f);
                                    buffer.vertex(rx + sX, ry, rz + sZ).color(rBase, gBase, bBase, 1.0f);
                                    buffer.vertex(midX + mSX, midY, midZ + mSZ).color(rBase, gBase, bBase, 1.0f);

                                    buffer.vertex(rx - sX, ry, rz - sZ).color(rBase, gBase, bBase, 1.0f);
                                    buffer.vertex(midX + mSX, midY, midZ + mSZ).color(rBase, gBase, bBase, 1.0f);
                                    buffer.vertex(midX - mSX, midY, midZ - mSZ).color(rBase, gBase, bBase, 1.0f);

                                    buffer.vertex(midX - mSX, midY, midZ - mSZ).color(rBase, gBase, bBase, 1.0f);
                                    buffer.vertex(midX + mSX, midY, midZ + mSZ).color(rBase, gBase, bBase, 1.0f);
                                    buffer.vertex(topX, topY, topZ).color(rTop, gTop, bTop, 1.0f);
                                    vertexCount += 9;
                                }
                            }
                        }
                        break;
                    }
                }
            }
        }

        NEAR_BLADES.clear();
        NEAR_BLADES.addAll(newNear);

        BuiltBuffer built = buffer.endNullable();
        if (built != null && vertexCount > 0) {
            if (STATIC_VBO == null) {
                STATIC_VBO = new VertexBuffer(VertexBuffer.Usage.STATIC);
            }
            STATIC_VBO.bind();
            STATIC_VBO.upload(built);
            VertexBuffer.unbind();
            vboAnchor = anchor;
            vboReady = true;
        } else {
            vboReady = !NEAR_BLADES.isEmpty();
        }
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

        if (moveSq > 0.025) {
            float dist = MathHelper.sqrt((float) moveSq);
            TRAIL_NODES.add(new TrailNode((float) px, (float) py, (float) pz, (float) (dx / dist), (float) (dz / dist), now));
            lastPlayerX = px;
            lastPlayerZ = pz;
            if (TRAIL_NODES.size() > 90) {
                TRAIL_NODES.remove(0);
            }
        }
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

    private void updateParticles(MinecraftClient client, DenseGrassConfig cfg) {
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

        if (!cfg.windParticles || cfg.particleRate == 0 || NEAR_BLADES.isEmpty() || LEAF_PARTICLES.size() >= 25) return;

        float spawnChance = (cfg.particleRate / 1000.0f) * (client.world.isRaining() ? 1.5f : 0.65f);
        if (client.world.random.nextFloat() > spawnChance) return;

        NearBlade nb = NEAR_BLADES.get(client.world.random.nextInt(NEAR_BLADES.size()));
        float t = (float) fluidTime;
        float wAngle = 0.55f + MathHelper.sin(t * 0.11f) * 0.32f + MathHelper.cos(t * 0.043f) * 0.24f;
        LeafParticle lp = new LeafParticle();
        lp.x = nb.x;
        lp.y = nb.y + 0.35f;
        lp.z = nb.z;
        float spd = 0.045f + (cfg.breezeForce / 1000.0f) * 0.075f;
        lp.vx = MathHelper.cos(wAngle) * spd;
        lp.vz = MathHelper.sin(wAngle) * spd;
        lp.vy = 0.012f + client.world.random.nextFloat() * 0.015f;
        lp.rot = client.world.random.nextFloat() * 6.28f;
        lp.rotSpeed = (client.world.random.nextFloat() - 0.5f) * 0.18f;
        lp.scale = 0.08f + client.world.random.nextFloat() * 0.04f;
        lp.r = nb.rTop;
        lp.g = nb.gTop;
        lp.b = nb.bTop;
        lp.age = 0;
        lp.maxAge = 50 + client.world.random.nextInt(30);
        LEAF_PARTICLES.add(lp);
    }
    private void renderDenseGrass(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        DenseGrassConfig cfg = DenseGrassConfig.get();
        if (!cfg.enabled || !vboReady || client.world == null || client.player == null) return;

        float rainMult = client.world.isRaining() ? 1.35f : 1.0f;

        long nowNano = System.nanoTime();
        if (lastNanoTime != 0L && cfg.breezeSpeedCap > 0.001f) {
            double dt = Math.min(0.05, (nowNano - lastNanoTime) / 1_000_000_000.0);
            fluidTime += dt * cfg.breezeSpeedCap * 1.15 * rainMult;
        }
        lastNanoTime = nowNano;

        float t = (float) fluidTime;
        Vec3d cam = context.camera().getPos();
        float camX = (float) cam.x;
        float camY = (float) cam.y;
        float camZ = (float) cam.z;
        Matrix4f baseMatrix = context.matrixStack().peek().getPositionMatrix();

        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.disableBlend();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);

        ShaderProgram prog = GameRenderer.getPositionColorProgram();
        if (STATIC_VBO != null && prog != null) {
            Matrix4f vboMat = new Matrix4f(baseMatrix);
            vboMat.translate((float) (vboAnchor.x - cam.x), (float) (vboAnchor.y - cam.y), (float) (vboAnchor.z - cam.z));
            STATIC_VBO.bind();
            STATIC_VBO.draw(vboMat, RenderSystem.getProjectionMatrix(), prog);
            VertexBuffer.unbind();
        }

        if (!NEAR_BLADES.isEmpty()) {
            RenderSystem.setShader(GameRenderer::getPositionColorProgram);
            BufferBuilder buf = Tessellator.getInstance().begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_COLOR);
            int drawn = 0;

            boolean isRibbon = (cfg.grassType == DenseGrassConfig.GrassType.BANDED_RIBBON);
            boolean isWild = (cfg.grassType == DenseGrassConfig.GrassType.WILD_MEADOW);
            float baseW = 0.115f * cfg.strandWidth * (isRibbon ? 1.18f : 1.00f);
            float leanFactor = isWild ? 0.20f : 0.11f;
            float windStr = (cfg.breezeForce / 580.0f) * rainMult;
            float cellScale = 0.26f - (cfg.waveLength / 1000.0f) * 0.14f;
            float tipReach = 1.05f + (cfg.tipFlutter / 1000.0f) * 0.35f;
            float staticBiasMult = (cfg.breezeForce / 1000.0f) * 0.22f;

            List<Entity> nearbyEntities = cfg.physicsEnabled ? client.world.getOtherEntities(null,
                new Box(cam.x - 16, cam.y - 6, cam.z - 16, cam.x + 16, cam.y + 6, cam.z + 16)) : List.of();
            long nowMs = System.currentTimeMillis();
            long durMs = Math.max(100L, (long) (cfg.recoveryTimeSec * 1000.0f));
            float pushMult = (cfg.trampleForce / 1000.0f) * 1.40f;

            for (int i = 0; i != NEAR_BLADES.size(); i++) {
                NearBlade nb = NEAR_BLADES.get(i);
                float dx = nb.x - camX;
                float dz = nb.z - camZ;
                float dist = MathHelper.sqrt(dx * dx + dz * dz);
                float edgeFade = MathHelper.clamp((18.0f - dist) / 9.0f, 0.0f, 1.0f);
                edgeFade = edgeFade * edgeFade * (3.0f - 2.0f * edgeFade);

                float h = nb.h;
                float leanMag = leanFactor * h;
                float staticLeanX = nb.cosA * leanMag + (0.85f * staticBiasMult * h * (1.0f - edgeFade));
                float staticLeanZ = nb.sinA * leanMag + (0.52f * staticBiasMult * h * (1.0f - edgeFade));

                float sx = nb.x * cellScale;
                float sz = nb.z * cellScale;
                float warpX = sx + MathHelper.sin(sz * 1.35f + t * 0.85f) * 0.75f + MathHelper.cos(sx * 0.90f - t * 0.65f) * 0.55f;
                float warpZ = sz + MathHelper.cos(sx * 1.35f - t * 0.80f) * 0.75f + MathHelper.sin(sz * 0.90f + t * 0.70f) * 0.55f;

                float eddyX = MathHelper.sin(warpX * 1.85f - t * 1.35f) * MathHelper.cos(warpZ * 1.65f + t * 0.95f);
                float eddyZ = MathHelper.cos(warpX * 1.65f + t * 1.05f) * MathHelper.sin(warpZ * 1.85f - t * 1.25f);

                float dirX = (0.38f + eddyX * 0.85f) * edgeFade;
                float dirZ = (0.24f + eddyZ * 0.85f) * edgeFade;

                float pushMag = windStr * h;
                float bendX = staticLeanX + dirX * pushMag;
                float bendZ = staticLeanZ + dirZ * pushMag;
                float tipX = staticLeanX + dirX * (pushMag * tipReach);
                float tipZ = staticLeanZ + dirZ * (pushMag * tipReach);

                if (cfg.physicsEnabled && edgeFade > 0.01f) {
                    for (int e = 0; e != nearbyEntities.size(); e++) {
                        Entity ent = nearbyEntities.get(e);
                        float ex = nb.x - (float) ent.getX();
                        float ez = nb.z - (float) ent.getZ();
                        float ey = Math.abs(nb.y - (float) ent.getY());
                        float eDistSq = ex * ex + ez * ez;
                        if (1.2f > ey && 0.90f > eDistSq && eDistSq > 0.0001f) {
                            float eDist = MathHelper.sqrt(eDistSq);
                            float push = (1.0f - (eDist / 0.95f)) * h * pushMult * edgeFade;
                            float px = (ex / eDist) * push;
                            float pz = (ez / eDist) * push;
                            bendX += px * 0.65f; bendZ += pz * 0.65f;
                            tipX += px; tipZ += pz;
                            h *= Math.max(0.22f, 1.0f - push * 0.48f);
                        }
                    }

                    for (int tr = 0; tr != TRAIL_NODES.size(); tr++) {
                        TrailNode node = TRAIL_NODES.get(tr);
                        float tx = nb.x - node.x;
                        float tz = nb.z - node.z;
                        float ty = Math.abs(nb.y - node.y);
                        float tDistSq = tx * tx + tz * tz;
                        if (1.2f > ty && 0.65f > tDistSq) {
                            float ageRatio = 1.0f - MathHelper.clamp((float) (nowMs - node.timeMs) / (float) durMs, 0.0f, 1.0f);
                            float remain = ageRatio * ageRatio;
                            float radial = 1.0f - (MathHelper.sqrt(tDistSq) / 0.81f);
                            float trPush = remain * radial * h * pushMult * 0.95f * edgeFade;
                            bendX += node.dirX * trPush * 0.65f; bendZ += node.dirZ * trPush * 0.65f;
                            tipX += node.dirX * trPush; tipZ += node.dirZ * trPush;
                            h *= Math.max(0.20f, 1.0f - trPush * 0.52f);
                        }
                    }
                }

                float rx = nb.x - camX;
                float ry = nb.y - camY;
                float rz = nb.z - camZ;
                float halfW = baseW * 0.52f;
                float sX = -nb.sinA * halfW;
                float sZ = nb.cosA * halfW;
                float droop = Math.min(h * 0.36f, (tipX * tipX + tipZ * tipZ) * 0.32f);

                float cellLight = (eddyX + eddyZ) * 0.5f;
                float rTop = MathHelper.clamp(nb.rTop + cellLight * 0.11f * edgeFade, 0.0f, 1.0f);
                float gTop = MathHelper.clamp(nb.gTop + cellLight * 0.13f * edgeFade, 0.0f, 1.0f);
                float bTop = MathHelper.clamp(nb.bTop + cellLight * 0.04f * edgeFade, 0.0f, 1.0f);

                if (isRibbon) {
                    float[] bandMult = (nb.pattern == 0)
                        ? new float[]{1.0f, 0.93f, 0.98f, 1.04f}
                        : ((nb.pattern == 1)
                            ? new float[]{1.0f, 1.02f, 0.95f, 0.99f}
                            : new float[]{1.0f, 0.96f, 1.03f, 0.91f});

                    float prevX = rx, prevY = ry, prevZ = rz;
                    float prevSX = sX, prevSZ = sZ;

                    for (int s = 1; s != 5; s++) {
                        float frac = s * 0.25f;
                        float curve = frac * frac;
                        float curX = rx + MathHelper.lerp(frac, bendX, tipX) * curve;
                        float curY = ry + h * frac - droop * curve;
                        float curZ = rz + MathHelper.lerp(frac, bendZ, tipZ) * curve;
                        float wProf = 1.0f - frac * 0.28f;
                        float curSX = sX * wProf;
                        float curSZ = sZ * wProf;

                        float cR, cG, cB;
                        if (s == 1) {
                            cR = nb.r0; cG = nb.g0; cB = nb.b0;
                        } else {
                            float m = bandMult[s - 1];
                            float mix = (s - 1) / 3.0f;
                            cR = MathHelper.clamp(MathHelper.lerp(mix, nb.r0, rTop) * m, 0.0f, 1.0f);
                            cG = MathHelper.clamp(MathHelper.lerp(mix, nb.g0, gTop) * m, 0.0f, 1.0f);
                            cB = MathHelper.clamp(MathHelper.lerp(mix, nb.b0, bTop) * m, 0.0f, 1.0f);
                        }

                        buf.vertex(baseMatrix, prevX - prevSX, prevY, prevZ - prevSZ).color(cR, cG, cB, 1.0f);
                        buf.vertex(baseMatrix, prevX + prevSX, prevY, prevZ + prevSZ).color(cR, cG, cB, 1.0f);
                        buf.vertex(baseMatrix, curX + curSX, curY, curZ + curSZ).color(cR, cG, cB, 1.0f);

                        buf.vertex(baseMatrix, prevX - prevSX, prevY, prevZ - prevSZ).color(cR, cG, cB, 1.0f);
                        buf.vertex(baseMatrix, curX + curSX, curY, curZ + curSZ).color(cR, cG, cB, 1.0f);
                        buf.vertex(baseMatrix, curX - curSX, curY, curZ - curSZ).color(cR, cG, cB, 1.0f);
                        drawn += 6;

                        prevX = curX; prevY = curY; prevZ = curZ;
                        prevSX = curSX; prevSZ = curSZ;
                    }
                } else {
float midX = rx + bendX * 0.25f;
float midY = ry + h * 0.30f - droop * 0.10f;
float midZ = rz + bendZ * 0.25f;
float mSX = sX * 0.72f;
float mSZ = sZ * 0.72f;
float topX = rx + tipX;
float topY = ry + h - droop;
float topZ = rz + tipZ;
buf.vertex(baseMatrix, rx - sX, ry, rz - sZ).color(nb.r0, nb.g0, nb.b0, 1.0f);
buf.vertex(baseMatrix, rx + sX, ry, rz + sZ).color(nb.r0, nb.g0, nb.b0, 1.0f);
buf.vertex(baseMatrix, midX + mSX, midY, midZ + mSZ).color(nb.r0, nb.g0, nb.b0, 1.0f);
buf.vertex(baseMatrix, rx - sX, ry, rz - sZ).color(nb.r0, nb.g0, nb.b0, 1.0f);
buf.vertex(baseMatrix, midX + mSX, midY, midZ + mSZ).color(nb.r0, nb.g0, nb.b0, 1.0f);
buf.vertex(baseMatrix, midX - mSX, midY, midZ - mSZ).color(nb.r0, nb.g0, nb.b0, 1.0f);
buf.vertex(baseMatrix, midX - mSX, midY, midZ - mSZ).color(nb.r0, nb.g0, nb.b0, 1.0f);
buf.vertex(baseMatrix, midX + mSX, midY, midZ + mSZ).color(nb.r0, nb.g0, nb.b0, 1.0f);
buf.vertex(baseMatrix, topX, topY, topZ).color(rTop, gTop, bTop, 1.0f);
drawn += 9;
}
}
if (drawn > 0) {
BufferRenderer.drawWithGlobalProgram(buf.end());
}
}
RenderSystem.enableCull();
if (!LEAF_PARTICLES.isEmpty()) {
ensureLeafTexture(client);
renderLeafParticles(baseMatrix, cam, context);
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
