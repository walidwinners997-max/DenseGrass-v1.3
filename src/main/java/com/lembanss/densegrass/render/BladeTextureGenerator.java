package com.lembanss.densegrass.render;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

public class BladeTextureGenerator {
    public static final Identifier BLADE_TEX_ID = Identifier.of("densegrass", "textures/dynamic/soft_blade.png");
    private static boolean registered = false;

    public static Identifier getTexture() {
        if (!registered) {
            registered = true;
            NativeImage img = new NativeImage(64, 64, true);
            for (int y = 0; y < 64; y++) {
                float v = y / 63.0f; // 0 = tip, 1 = root
                float halfWidth = 0.46f * (float) Math.pow(v, 0.68f);
                float shade = MathHelper.lerp(v, 1.00f, 0.72f);
                int c = MathHelper.clamp((int) (shade * 255.0f), 0, 255);

                for (int x = 0; x < 64; x++) {
                    float u = (x / 63.0f) - 0.5f;
                    float distFromCenter = Math.abs(u);
                    float edgeDist = halfWidth - distFromCenter;
                    // تدرج شفافية ناعم جداً (Anti-Aliased) لإزالة أي حواف حادة أو إبر
                    float alphaF = MathHelper.clamp(edgeDist * 18.0f, 0.0f, 1.0f);
                    if (v > 0.88f) alphaF *= MathHelper.clamp((1.0f - v) / 0.12f + 0.35f, 0.0f, 1.0f);
                    int alpha = (int) (alphaF * 255.0f);
                    int abgr = (alpha << 24) | (c << 16) | (c << 8) | c;
                    img.setColor(x, y, abgr);
                }
            }
            MinecraftClient.getInstance().getTextureManager().registerTexture(BLADE_TEX_ID, new NativeImageBackedTexture(img));
        }
        return BLADE_TEX_ID;
    }
}
