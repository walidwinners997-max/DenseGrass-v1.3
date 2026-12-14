package com.lembanss.densegrass;

import com.lembanss.densegrass.config.DenseGrassConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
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
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import java.util.ArrayList;
import java.util.List;

public class DenseGrassClient implements ClientModInitializer {

    private static ShaderProgram RIBBON_SHADER = null;
    private static VertexBuffer GRASS_VBO = null;
    private static boolean vboHasData = false;
    private static Vec3d vboAnchor = Vec3d.ZERO;

    private static class LeafParticle {
        float x, y, z, vx, vy, vz, rot, rotSpeed, scale;
        float r, g, b;
        int age, maxAge;
    }

    private static Identifier LEAF_TEX_ID = null;
    private static final List<LeafParticle> LEAF_PARTICLES = new ArrayList<>();
    private static int rebuildTimer = 0;
    private static int lastBuildX = Integer.MAX_VALUE;
    private static int lastBuildZ = Integer.MAX_VALUE;
    private static int lastConfigHash = 0;
    private static double fluidTime = 14.2;
    private static long lastNanoTime = 0L;
    private static float snowFrost = 0.0f;
    @Override
    public void onInitializeClient() {
        CoreShaderRegistrationCallback.EVENT.register(context -> {
            context.register(
                Identifier.of("densegrass", "densegrass_ribbon"),
                VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL,
                program -> RIBBON_SHADER = program
            );
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.world == null || client.player == null) return;
            DenseGrassConfig cfg = DenseGrassConfig.get();
            if (!cfg.enabled) {
                vboHasData = false;
                LEAF_PARTICLES.clear();
                return;
            }

            int cfgHash = computeConfigHash(cfg);
            int px = client.player.getBlockX();
            int pz = client.player.getBlockZ();
            int moveDist = Math.abs(px - lastBuildX) + Math.abs(pz - lastBuildZ);

            rebuildTimer++;
            if (!vboHasData || cfgHash != lastConfigHash || moveDist >= 8 || rebuildTimer >= 40) {
                rebuildTimer = 0;
                lastBuildX = px;
                lastBuildZ = pz;
                lastConfigHash = cfgHash;
                rebuildGpuVbo(client, cfg);
            }
            updateParticles(client, cfg);
        });

        WorldRenderEvents.AFTER_ENTITIES.register(this::renderDenseGrass);
    }

    private static int computeConfigHash(DenseGrassConfig cfg) {
        int h = cfg.renderChunks * 31 + cfg.density;
        h = h * 31 + cfg.bladeHeight;
        h = h * 31 + cfg.bladeWidth;
        h = h * 31 + cfg.heightVariation;
        h = h * 31 + cfg.patchContrast;
        h = h * 31 + cfg.tipColorTone;
        h = h * 31 + cfg.greenVibrance;
        h = h * 31 + cfg.bladeShadowContrast;
        h = h * 31 + cfg.warmTipTint;
        h = h * 31 + (cfg.grassType != null ? cfg.grassType.ordinal() : 0);
        return h;
    }

    private static float hash2D(int x, int z) {
        int n = x * 374761393 + z * 668265263;
        n = (n ^ (n >> 13)) * 1274126177;
        return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0f;
    }
    private void rebuildGpuVbo(MinecraftClient client, DenseGrassConfig cfg) {
        BlockPos pPos = client.player.getBlockPos();
        Vec3d anchor = new Vec3d(pPos.getX(), pPos.getY(), pPos.getZ());

        int radius = cfg.renderChunks * 16;
        float maxDist = radius;
        float maxDistSq = maxDist * maxDist;
        float meltStart = maxDist * 0.65f;
        float meltRange = maxDist - meltStart;

        int minX = pPos.getX() - radius;
        int maxX = pPos.getX() + radius;
        int minZ = pPos.getZ() - radius;
        int maxZ = pPos.getZ() + radius;
        int minY = Math.max(client.world.getBottomY(), pPos.getY() - 12);
        int maxY = Math.min(client.world.getTopY() - 1, pPos.getY() + 12);

        boolean isRibbon = (cfg.grassType == DenseGrassConfig.GrassType.BANDED_RIBBON);
        boolean isWild = (cfg.grassType == DenseGrassConfig.GrassType.WILD_MEADOW);

        float baseH = (cfg.bladeHeight / 85.0f) * (isWild ? 1.25f : 1.05f);
        float baseW = (cfg.bladeWidth / 1050.0f) * (isRibbon ? 1.28f : 1.05f);
        float hVar = (cfg.heightVariation / 1000.0f) * 0.95f;
        float patchStr = (cfg.patchContrast / 1000.0f) * 0.75f;
        float vibrance = (cfg.greenVibrance / 1000.0f) * 0.65f;
        float contrastStr = 0.14f + (cfg.bladeShadowContrast / 1000.0f) * 0.35f;
        float warmStr = (cfg.warmTipTint / 1000.0f) * 0.22f;
        float tone = cfg.tipColorTone / 1000.0f;

        BufferBuilder buffer = Tessellator.getInstance().begin(
            VertexFormat.DrawMode.TRIANGLES,
            VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL
        );
        int vertexCount = 0;
        BlockPos.Mutable mPos = new BlockPos.Mutable();

        for (int x = minX; x != maxX + 1; x++) {
            float dx = (x + 0.5f) - pPos.getX();
            for (int z = minZ; z != maxZ + 1; z++) {
                float dz = (z + 0.5f) - pPos.getZ();
                float distSq = dx * dx + dz * dz;
                if (distSq > maxDistSq) continue;

                for (int y = maxY; y != minY - 1; y--) {
                    mPos.set(x, y, z);
                    BlockState state = client.world.getBlockState(mPos);
                    if (state.isOf(Blocks.GRASS_BLOCK)) {
                        mPos.set(x, y + 1, z);
                        BlockState above = client.world.getBlockState(mPos);
                        if (above.isAir() && above.getFluidState().isEmpty()) {
                            mPos.set(x, y, z);
                            int color = BiomeColors.getGrassColor(client.world, mPos);
                            float r0 = ((color >> 16) & 255) / 255.0f;
                            float g0 = ((color >> 8) & 255) / 255.0f;
                            float b0 = (color & 255) / 255.0f;

                            float dist = MathHelper.sqrt(distSq);
                            float horizon = 1.0f;
                            if (dist > meltStart && meltRange > 0.001f) {
                                float ht = (dist - meltStart) / meltRange;
                                horizon = MathHelper.clamp(1.0f - (ht * ht * (3.0f - 2.0f * ht)), 0.0f, 1.0f);
                            }

                            float rawDens = cfg.density * horizon;
                            if (dist > 26.0f) {
                                rawDens = Math.min(rawDens, 10.0f * horizon);
                            } else if (dist > 14.0f) {
                                rawDens = Math.min(rawDens, Math.max(14.0f, cfg.density * 0.40f));
                            }
                            int count = Math.max(1, Math.min(140, (int) rawDens));

                            float baseR = MathHelper.clamp(r0 * (1.0f - vibrance * 0.42f), 0.0f, 1.0f);
                            float baseG = MathHelper.clamp(g0 * (1.0f + vibrance * 0.35f) + vibrance * 0.05f, 0.0f, 1.0f);
                            float baseB = MathHelper.clamp(b0 * (1.0f - vibrance * 0.45f), 0.0f, 1.0f);
                            for (int k = 0; k != count; k++) {
                                float u = hash2D(x * 197 + k * 53, z * 233 - k * 29);
                                float v = hash2D(x * 251 - k * 37, z * 179 + k * 61);

                                float wx = (x + 0.5f) + ((u - 0.5f) * 3.0f);
                                float wz = (z + 0.5f) + ((v - 0.5f) * 3.0f);
                                float wy = y + 1.0f;

                                float bHash = hash2D((int) (wx * 53.0f + k * 11), (int) (wz * 53.0f - k * 13));
                                float patch = (MathHelper.sin(wx * 0.14f + wz * 0.11f) + MathHelper.cos(wx * 0.09f - wz * 0.16f)) * 0.25f + 0.5f;
                                float h = baseH * Math.max(0.25f, (1.0f + (patch - 0.5f) * patchStr) * (1.0f + (bHash - 0.5f) * hVar)) * horizon;
                                if (0.04f > h) continue;

                                float ang = bHash * 6.283185f;
                                float sinA = MathHelper.sin(ang);
                                float cosA = MathHelper.cos(ang);
                                float halfW = baseW * 0.55f * (dist > 15.0f ? 1.35f : 1.0f);
                                float sX = -sinA * halfW;
                                float sZ = cosA * halfW;

                                float lean = (isWild ? 0.20f : 0.09f) * h;
                                float lX = cosA * lean;
                                float lZ = sinA * lean;

                                float rx = (float) (wx - anchor.x);
                                float ry = (float) (wy - anchor.y);
                                float rz = (float) (wz - anchor.z);

                                float shade = MathHelper.clamp(1.0f + ((patch - 0.5f) * contrastStr * 1.4f), 0.72f, 1.32f);
                                float rPure = MathHelper.clamp((baseR * 0.92f + warmStr * 0.30f) * shade, 0.0f, 1.0f);
                                float gPure = MathHelper.clamp((baseG * 1.05f + warmStr * 0.18f) * shade, 0.0f, 1.0f);
                                float bPure = MathHelper.clamp((baseB * 0.88f) * shade, 0.0f, 1.0f);

                                float rTop, gTop, bTop;
                                float rDarkG = rPure * 0.24f;
                                float gDarkG = Math.max(0.14f, gPure * 0.44f);
                                float bDarkG = bPure * 0.20f;

                                if (0.25f > tone) {
                                    float tk = tone / 0.25f;
                                    rTop = MathHelper.lerp(tk, 0.02f, rDarkG);
                                    gTop = MathHelper.lerp(tk, 0.03f, gDarkG);
                                    bTop = MathHelper.lerp(tk, 0.02f, bDarkG);
                                } else if (0.50f > tone) {
                                    float tk = (tone - 0.25f) / 0.25f;
                                    rTop = MathHelper.lerp(tk, rDarkG, rPure);
                                    gTop = MathHelper.lerp(tk, gDarkG, gPure);
                                    bTop = MathHelper.lerp(tk, bDarkG, bPure);
                                } else if (0.75f > tone) {
                                    float tk = (tone - 0.50f) / 0.25f;
                                    rTop = MathHelper.lerp(tk, rPure, Math.min(1.0f, rPure * 1.15f + 0.06f));
                                    gTop = MathHelper.lerp(tk, gPure, Math.min(1.0f, gPure * 1.24f + 0.12f));
                                    bTop = MathHelper.lerp(tk, bPure, Math.min(1.0f, bPure * 1.08f + 0.04f));
                                } else {
                                    float tk = (tone - 0.75f) / 0.25f;
                                    rTop = MathHelper.lerp(tk, Math.min(1.0f, rPure * 1.15f + 0.06f), 0.97f);
                                    gTop = MathHelper.lerp(tk, Math.min(1.0f, gPure * 1.24f + 0.12f), 0.99f);
                                    bTop = MathHelper.lerp(tk, Math.min(1.0f, bPure * 1.08f + 0.04f), 0.97f);
                                }

                                int pattern = ((int) (bHash * 30.0f)) % 3;
                                float[] bandMult = (pattern == 0)
                                    ? new float[]{1.0f, 0.78f, 0.90f, 1.08f}
                                    : ((pattern == 1)
                                        ? new float[]{1.0f, 1.06f, 0.84f, 0.96f}
                                        : new float[]{1.0f, 0.88f, 1.08f, 0.72f});

                                float prevX = rx, prevY = ry, prevZ = rz;
                                float prevSX = sX, prevSZ = sZ;
                                float prevFrac = 0.0f;

                                int segs = 4;
                                for (int s = 1; s != segs + 1; s++) {
                                    float frac = (float) s / (float) segs;
                                    float curX = rx + lX * (frac * frac);
                                    float curY = ry + h * frac;
                                    float curZ = rz + lZ * (frac * frac);

                                    float wProf = isRibbon ? (1.0f - frac * 0.38f) : Math.max(0.02f, 1.0f - frac);
                                    float curSX = sX * wProf;
                                    float curSZ = sZ * wProf;

                                    float cR, cG, cB;
                                    if (s == 1) {
                                        cR = r0; cG = g0; cB = b0;
                                    } else {
                                        float m = bandMult[s - 1];
                                        float mix = (float) (s - 1) / 3.0f;
                                        cR = MathHelper.clamp(MathHelper.lerp(mix, r0, rTop) * m, 0.0f, 1.0f);
                                        cG = MathHelper.clamp(MathHelper.lerp(mix, g0, gTop) * m, 0.0f, 1.0f);
                                        cB = MathHelper.clamp(MathHelper.lerp(mix, b0, bTop) * m, 0.0f, 1.0f);
                                    }

                                    addQuad(buffer, prevX, prevY, prevZ, prevSX, prevSZ, prevFrac,
                                            curX, curY, curZ, curSX, curSZ, frac, bHash, cR, cG, cB);
                                    vertexCount += 6;

                                    prevX = curX; prevY = curY; prevZ = curZ;
                                    prevSX = curSX; prevSZ = curSZ;
                                    prevFrac = frac;
                                }
                            }
                        }
                        break;
                    }
                }
            }
        }

        BuiltBuffer built = buffer.endNullable();
        if (built != null && vertexCount > 0) {
            if (GRASS_VBO == null) {
                GRASS_VBO = new VertexBuffer(VertexBuffer.Usage.STATIC);
            }
            GRASS_VBO.bind();
            GRASS_VBO.upload(built);
            VertexBuffer.unbind();
            vboAnchor = anchor;
            vboHasData = true;
        } else {
            vboHasData = false;
        }
    }
    private static void addQuad(BufferBuilder buf,
                                float x1, float y1, float z1, float sx1, float sz1, float f1,
                                float x2, float y2, float z2, float sx2, float sz2, float f2,
                                float seed, float r, float g, float b) {
        buf.vertex(x1 - sx1, y1, z1 - sz1).color(r, g, b, 1.0f).texture(seed, f1).light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(0.0f, 1.0f, 0.0f);
        buf.vertex(x1 + sx1, y1, z1 + sz1).color(r, g, b, 1.0f).texture(seed, f1).light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(0.0f, 1.0f, 0.0f);
        buf.vertex(x2 + sx2, y2, z2 + sz2).color(r, g, b, 1.0f).texture(seed, f2).light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(0.0f, 1.0f, 0.0f);

        buf.vertex(x1 - sx1, y1, z1 - sz1).color(r, g, b, 1.0f).texture(seed, f1).light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(0.0f, 1.0f, 0.0f);
        buf.vertex(x2 + sx2, y2, z2 + sz2).color(r, g, b, 1.0f).texture(seed, f2).light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(0.0f, 1.0f, 0.0f);
        buf.vertex(x2 - sx2, y2, z2 - sz2).color(r, g, b, 1.0f).texture(seed, f2).light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(0.0f, 1.0f, 0.0f);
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

        if (!cfg.windParticles || cfg.particleRate == 0 || LEAF_PARTICLES.size() >= 25) return;

        float spawnChance = (cfg.particleRate / 1000.0f) * (client.world.isRaining() ? 1.5f : 0.65f);
        if (client.world.random.nextFloat() > spawnChance) return;

        float rx = (float) client.player.getX() + (client.world.random.nextFloat() - 0.5f) * 18.0f;
        float rz = (float) client.player.getZ() + (client.world.random.nextFloat() - 0.5f) * 18.0f;
        BlockPos ground = new BlockPos(MathHelper.floor(rx), client.player.getBlockY(), MathHelper.floor(rz));
        if (!client.world.getBlockState(ground.down()).isOf(Blocks.GRASS_BLOCK)) return;

        int color = BiomeColors.getGrassColor(client.world, ground.down());
        float t = (float) fluidTime;
        float wAngle = 0.55f + MathHelper.sin(t * 0.11f) * 0.32f + MathHelper.cos(t * 0.043f) * 0.24f;
        LeafParticle lp = new LeafParticle();
        lp.x = rx;
        lp.y = ground.getY() + 0.35f;
        lp.z = rz;
        float spd = 0.045f + (cfg.windStrength / 1000.0f) * 0.075f;
        lp.vx = MathHelper.cos(wAngle) * spd;
        lp.vz = MathHelper.sin(wAngle) * spd;
        lp.vy = 0.012f + client.world.random.nextFloat() * 0.015f;
        lp.rot = client.world.random.nextFloat() * 6.28f;
        lp.rotSpeed = (client.world.random.nextFloat() - 0.5f) * 0.18f;
        lp.scale = 0.08f + client.world.random.nextFloat() * 0.04f;
        lp.r = MathHelper.lerp(snowFrost * 0.85f, ((color >> 16) & 255) / 255.0f, 0.96f);
        lp.g = MathHelper.lerp(snowFrost * 0.85f, ((color >> 8) & 255) / 255.0f, 0.98f);
        lp.b = MathHelper.lerp(snowFrost * 0.85f, (color & 255) / 255.0f, 1.00f);
        lp.age = 0;
        lp.maxAge = 50 + client.world.random.nextInt(30);
        LEAF_PARTICLES.add(lp);
    }
    private void renderDenseGrass(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        DenseGrassConfig cfg = DenseGrassConfig.get();
        if (!cfg.enabled || !vboHasData || GRASS_VBO == null || RIBBON_SHADER == null || client.world == null || client.player == null) return;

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
        Matrix4f modelView = new Matrix4f(context.matrixStack().peek().getPositionMatrix());
        modelView.translate(
            (float) (vboAnchor.x - cam.x),
            (float) (vboAnchor.y - cam.y),
            (float) (vboAnchor.z - cam.z)
        );

        float windAngle = 0.55f + MathHelper.sin(t * 0.11f) * 0.34f + MathHelper.cos(t * 0.043f) * 0.26f;
        float windStr = (cfg.windStrength / 600.0f) * rainMult;
        float tipSway = (cfg.tipSway / 1000.0f) * 0.26f;
        float pushForce = cfg.physicalEnabled ? (cfg.entityPush / 1000.0f) * 0.95f : 0.0f;

        if (RIBBON_SHADER.getUniform("uTime") != null) RIBBON_SHADER.getUniform("uTime").set(t);
        if (RIBBON_SHADER.getUniform("uWindStrength") != null) RIBBON_SHADER.getUniform("uWindStrength").set(windStr);
        if (RIBBON_SHADER.getUniform("uWindAngle") != null) RIBBON_SHADER.getUniform("uWindAngle").set(windAngle);
        if (RIBBON_SHADER.getUniform("uTipSway") != null) RIBBON_SHADER.getUniform("uTipSway").set(tipSway);
        if (RIBBON_SHADER.getUniform("uPlayerPos") != null) {
            RIBBON_SHADER.getUniform("uPlayerPos").set(
                (float) (client.player.getX() - vboAnchor.x),
                (float) (client.player.getY() - vboAnchor.y),
                (float) (client.player.getZ() - vboAnchor.z)
            );
        }
        if (RIBBON_SHADER.getUniform("uPushForce") != null) RIBBON_SHADER.getUniform("uPushForce").set(pushForce);

        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.disableBlend();

        GRASS_VBO.bind();
        GRASS_VBO.draw(modelView, RenderSystem.getProjectionMatrix(), RIBBON_SHADER);
        VertexBuffer.unbind();

        RenderSystem.enableCull();

        if (!LEAF_PARTICLES.isEmpty()) {
            ensureLeafTexture(client);
            renderLeafParticles(context.matrixStack().peek().getPositionMatrix(), cam, context);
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
