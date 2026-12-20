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

    // 1. Visual Shape
    public boolean enabled = true;
    public GrassStyle grassStyle = GrassStyle.SILK_TAPERED;
    public int strandsPerBlock = 100;
    public float strandHeight = 1.00f;
    public float strandWidth = 1.05f;
    public float heightVariance = 40.0f;
    public float meadowSparsity = 0.00f;
    public int viewRadiusBlocks = 36;
    public boolean replaceVanillaGrass = true;

    // 2. Color & Lighting
    public float rootShadow = 0.35f;
    public float tipColorReach = 0.25f;
    public float colorTint = 0.00f;
    public float fieldBrightness = 1.00f;
    public float tipBrightness = 1.12f;
    public int hueShiftDeg = 10;
    public float gradientCurve = 1.10f;
    public boolean biomeColorSync = true;
    public boolean shaderShadowSync = true;
    public boolean enableNightLighting = true;

    // 3. Wind Motion
    public float rippleStrength = 0.35f;
    public float rippleSpeed = 0.45f;
    public float tipFlutter = 0.30f;
    public float windSheen = 0.25f;

    // 4. Physics & Immersion
    public boolean carvedFootpath = true;
    public float trampleForce = 0.85f;
    public float pathRecoverySec = 6.0f;
    public float pathWidth = 0.45f;
    public boolean antiClipping = true;
    public boolean enableDirtDust = true;
    public float grassRustleVolume = 0.25f;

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
        this.strandsPerBlock = o.strandsPerBlock;
        this.strandHeight = o.strandHeight;
        this.strandWidth = o.strandWidth;
        this.heightVariance = o.heightVariance;
        this.meadowSparsity = o.meadowSparsity;
        this.viewRadiusBlocks = o.viewRadiusBlocks;
        this.replaceVanillaGrass = o.replaceVanillaGrass;
        this.rootShadow = o.rootShadow;
        this.tipColorReach = o.tipColorReach;
        this.colorTint = o.colorTint;
        this.fieldBrightness = o.fieldBrightness;
        this.tipBrightness = o.tipBrightness;
        this.hueShiftDeg = o.hueShiftDeg;
        this.gradientCurve = o.gradientCurve;
        this.biomeColorSync = o.biomeColorSync;
        this.shaderShadowSync = o.shaderShadowSync;
        this.enableNightLighting = o.enableNightLighting;
        this.rippleStrength = o.rippleStrength;
        this.rippleSpeed = o.rippleSpeed;
        this.tipFlutter = o.tipFlutter;
        this.windSheen = o.windSheen;
        this.carvedFootpath = o.carvedFootpath;
        this.trampleForce = o.trampleForce;
        this.pathRecoverySec = o.pathRecoverySec;
        this.pathWidth = o.pathWidth;
        this.antiClipping = o.antiClipping;
        this.enableDirtDust = o.enableDirtDust;
        this.grassRustleVolume = o.grassRustleVolume;
    }

    public static DenseGrassConfig load() {
        try {
            File file = FabricLoader.getInstance().getConfigDir().resolve("densegrass.json").toFile();
            if (file.exists() && file.length() > 5) {
                String json = Files.readString(file.toPath(), StandardCharsets.UTF_8);
                DenseGrassConfig cfg = GSON.fromJson(json, DenseGrassConfig.class);
                if (cfg != null) {
                    if (cfg.grassStyle == null) cfg.grassStyle = GrassStyle.SILK_TAPERED;
                    return cfg;
                }
            }
        } catch (Throwable ignored) {}
        return new DenseGrassConfig();
    }

    public void save() {
        try {
            File file = FabricLoader.getInstance().getConfigDir().resolve("densegrass.json").toFile();
            if (file.getParentFile() != null) file.getParentFile().mkdirs();
            Files.writeString(file.toPath(), GSON.toJson(this), StandardCharsets.UTF_8);
        } catch (Throwable ignored) {}
    }
}
