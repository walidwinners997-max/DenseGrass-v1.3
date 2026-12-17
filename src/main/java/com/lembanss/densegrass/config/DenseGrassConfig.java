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

    public enum WavePattern {
        BREATHING_RIPPLES,
        SWIRLING_FIELD,
        ROLLING_GUSTS
    }

    // 1. Grass Control
    public boolean enabled = true;
    public GrassStyle grassStyle = GrassStyle.BANDED_RIBBON;
    public int strandsPerBlock = 72;
    public float strandHeight = 0.90f;
    public float strandWidth = 1.05f;
    public float heightVariance = 4.00f;
    public float meadowSparsity = 0.00f;
    public int viewRadiusBlocks = 40;
    public boolean replaceVanillaGrass = true;

    // 2. Color Grass (Bottom 30% locked to biome ground, top reaches up to 70% max)
    public float tipColorReach = 0.65f;
    public float fieldBrightness = 1.00f;
    public float tipBrightness = 1.22f;
    public int hueShiftDeg = 10;
    public float gradientCurve = 1.20f;
    public boolean biomeColorSync = true;
    public boolean shaderShadowSync = true;

    // 3. Game Physics
    public WavePattern wavePattern = WavePattern.BREATHING_RIPPLES;
    public float rippleStrength = 0.65f;
    public float rippleSpeed = 1.05f;
    public float tipFlutter = 0.30f;
    public float windSheen = 0.35f;
    public boolean carvedFootpath = true;
    public float trampleForce = 1.15f;
    public float pathWidth = 0.52f;
    public float pathRecoverySec = 5.0f;
    public boolean antiClipping = true;
    public static DenseGrassConfig get() {
        if (INSTANCE == null) INSTANCE = load();
        return INSTANCE;
    }

    public void applyPreset(int id) {
        if (id == 0) {
            this.strandsPerBlock = 40;
            this.viewRadiusBlocks = 28;
            this.meadowSparsity = 0.08f;
            this.antiClipping = false;
        } else if (id == 1) {
            resetDefaults();
        } else if (id == 2) {
            this.strandsPerBlock = 130;
            this.viewRadiusBlocks = 56;
            this.meadowSparsity = 0.00f;
            this.heightVariance = 18.0f;
            this.antiClipping = true;
        }
    }

    public void resetDefaults() {
        this.enabled = true;
        this.grassStyle = GrassStyle.BANDED_RIBBON;
        this.strandsPerBlock = 72;
        this.strandHeight = 0.90f;
        this.strandWidth = 1.05f;
        this.heightVariance = 4.00f;
        this.meadowSparsity = 0.00f;
        this.viewRadiusBlocks = 40;
        this.replaceVanillaGrass = true;

        this.tipColorReach = 0.65f;
        this.fieldBrightness = 1.00f;
        this.tipBrightness = 1.22f;
        this.hueShiftDeg = 10;
        this.gradientCurve = 1.20f;
        this.biomeColorSync = true;
        this.shaderShadowSync = true;

        this.wavePattern = WavePattern.BREATHING_RIPPLES;
        this.rippleStrength = 0.65f;
        this.rippleSpeed = 1.05f;
        this.tipFlutter = 0.30f;
        this.windSheen = 0.35f;
        this.carvedFootpath = true;
        this.trampleForce = 1.15f;
        this.pathWidth = 0.52f;
        this.pathRecoverySec = 5.0f;
        this.antiClipping = true;
    }

    public static DenseGrassConfig load() {
        try {
            File file = FabricLoader.getInstance().getConfigDir().resolve("densegrass.json").toFile();
            if (file.exists() && file.length() > 5) {
                String json = Files.readString(file.toPath(), StandardCharsets.UTF_8);
                DenseGrassConfig cfg = GSON.fromJson(json, DenseGrassConfig.class);
                if (cfg != null) {
                    if (cfg.grassStyle == null) cfg.grassStyle = GrassStyle.BANDED_RIBBON;
                    if (cfg.wavePattern == null) cfg.wavePattern = WavePattern.BREATHING_RIPPLES;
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
