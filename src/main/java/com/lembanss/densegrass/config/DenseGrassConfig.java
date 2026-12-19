package com.lembanss.densegrass.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class DenseGrassConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static DenseGrassConfig INSTANCE = load();

    public enum GrassStyle {
        BANDED_RIBBON,
        SILK_TAPERED,
        WILD_MEADOW
    }

    // 1. Style Grass
    public boolean enabled = true;
    public GrassStyle grassStyle = GrassStyle.BANDED_RIBBON;
    public boolean replaceVanillaGrass = true;

    // 2. Color Grass (Bottom 30% locked to biome ground, top reaches up to 70% max)
    public float tipColorReach = 0.65f;
    public float colorTint = 0.00f; // -1.0 (Black) -> 0.0 (Lush Green) -> +1.0 (White)
    public float fieldBrightness = 1.05f;
    public float tipBrightness = 1.25f;
    public int hueShiftDeg = 10;
    public float gradientCurve = 1.20f;
    public boolean biomeColorSync = true;
    public boolean shaderShadowSync = true;
    public boolean enableNightLighting = true;

    // 3. Physical Grass
    public boolean carvedFootpath = true;
    public float trampleForce = 1.15f;
    public float pathWidth = 0.52f;
    public float pathRecoverySec = 5.0f;
    public boolean antiClipping = true;

    // 4. Grass Movements & Immersion
    public float rippleSpeed = 1.05f;
    public float rippleStrength = 0.65f;
    public float tipFlutter = 0.30f;
    public float windSheen = 0.35f;
    public float grassRustleVolume = 0.18f;
    public boolean enableDirtDust = true;

    // 5. Grass Customization
    public int strandsPerBlock = 72;
    public float strandHeight = 0.90f;
    public float heightVariance = 4.00f;
    public float strandWidth = 1.05f;
    public float meadowSparsity = 0.00f;
    public int viewRadiusBlocks = 40;

    public static DenseGrassConfig get() {
        if (INSTANCE == null) INSTANCE = load();
        return INSTANCE;
    }

    public DenseGrassConfig copy() {
        return GSON.fromJson(GSON.toJson(this), DenseGrassConfig.class);
    }

    public void copyFrom(DenseGrassConfig o) {
        this.enabled = o.enabled;
        this.grassStyle = o.grassStyle;
        this.replaceVanillaGrass = o.replaceVanillaGrass;
        this.tipColorReach = o.tipColorReach;
        this.colorTint = o.colorTint;
        this.fieldBrightness = o.fieldBrightness;
        this.tipBrightness = o.tipBrightness;
        this.hueShiftDeg = o.hueShiftDeg;
        this.gradientCurve = o.gradientCurve;
        this.biomeColorSync = o.biomeColorSync;
        this.shaderShadowSync = o.shaderShadowSync;
        this.enableNightLighting = o.enableNightLighting;
        this.carvedFootpath = o.carvedFootpath;
        this.trampleForce = o.trampleForce;
        this.pathWidth = o.pathWidth;
        this.pathRecoverySec = o.pathRecoverySec;
        this.antiClipping = o.antiClipping;
        this.rippleSpeed = o.rippleSpeed;
        this.rippleStrength = o.rippleStrength;
        this.tipFlutter = o.tipFlutter;
        this.windSheen = o.windSheen;
        this.grassRustleVolume = o.grassRustleVolume;
        this.enableDirtDust = o.enableDirtDust;
        this.strandsPerBlock = o.strandsPerBlock;
        this.strandHeight = o.strandHeight;
        this.heightVariance = o.heightVariance;
        this.strandWidth = o.strandWidth;
        this.meadowSparsity = o.meadowSparsity;
        this.viewRadiusBlocks = o.viewRadiusBlocks;
    }

    public static DenseGrassConfig load() {
        try {
            File file = FabricLoader.getInstance().getConfigDir().resolve("densegrass.json").toFile();
            if (file.exists() && file.length() > 5) {
                String json = Files.readString(file.toPath(), StandardCharsets.UTF_8);
                DenseGrassConfig cfg = GSON.fromJson(json, DenseGrassConfig.class);
                if (cfg != null) {
                    if (cfg.grassStyle == null) cfg.grassStyle = GrassStyle.BANDED_RIBBON;
                    if (cfg.tipColorReach > 0.70f) cfg.tipColorReach = 0.70f;
                    return cfg;
                }
            }
        } catch (Throwable ignored) {}
        return new DenseGrassConfig();
    }

    public void save() {
        try {
            if (this.tipColorReach > 0.70f) this.tipColorReach = 0.70f;
            File file = FabricLoader.getInstance().getConfigDir().resolve("densegrass.json").toFile();
            if (file.getParentFile() != null) file.getParentFile().mkdirs();
            Files.writeString(file.toPath(), GSON.toJson(this), StandardCharsets.UTF_8);
        } catch (Throwable ignored) {}
    }
}
