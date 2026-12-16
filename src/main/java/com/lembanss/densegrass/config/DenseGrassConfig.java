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

    public enum GrassType {
        SILK_BLADE,
        BANDED_RIBBON,
        WILD_MEADOW
    }

    public boolean enabled = true;
    public GrassType grassType = GrassType.SILK_BLADE;

    // 1. Blades & Field
    public int strandsPerBlock = 68;
    public float meadowSparsity = 0.04f;
    public float strandHeight = 0.85f;
    public float heightVariance = 1.65f;
    public float strandWidth = 1.15f;
    public int viewRadiusBlocks = 56;
    public float breezeSpeedCap = 0.75f;
    public boolean replaceVanillaGrass = true;

    // 2. Color & Shading
    public float fieldBrightness = 0.96f;
    public int leafHueShiftDeg = 8;
    public float rootTintMult = 0.85f;
    public float tipGlowMult = 1.12f;
    public float gradientCurve = 1.35f;
    public boolean shaderShadowSync = false;

    // 3. Breeze & Physics
    public int breezeForce = 420;
    public int waveLength = 520;
    public int tipFlutter = 240;
    public boolean physicsEnabled = true;
    public int trampleForce = 850;
    public float recoveryTimeSec = 4.0f;
    public boolean windParticles = true;
    public int particleRate = 250;
    public int maxParticles = 60;
    public boolean stormUprooting = true;

    public static DenseGrassConfig get() {
        if (INSTANCE == null) {
            INSTANCE = load();
        }
        return INSTANCE;
    }

    public void resetDefaults() {
        this.enabled = true;
        this.grassType = GrassType.SILK_BLADE;
        this.strandsPerBlock = 68;
        this.meadowSparsity = 0.04f;
        this.strandHeight = 0.85f;
        this.heightVariance = 1.65f;
        this.strandWidth = 1.15f;
        this.viewRadiusBlocks = 56;
        this.breezeSpeedCap = 0.75f;
        this.replaceVanillaGrass = true;
        this.fieldBrightness = 0.96f;
        this.leafHueShiftDeg = 8;
        this.rootTintMult = 0.85f;
        this.tipGlowMult = 1.12f;
        this.gradientCurve = 1.35f;
        this.shaderShadowSync = false;
        this.breezeForce = 420;
        this.waveLength = 520;
        this.tipFlutter = 240;
        this.physicsEnabled = true;
        this.trampleForce = 850;
        this.recoveryTimeSec = 4.0f;
        this.windParticles = true;
        this.particleRate = 250;
        this.maxParticles = 60;
        this.stormUprooting = true;
    }

    public void applyPreset(int mode) {
        resetDefaults();
        if (mode == 0) {
            this.viewRadiusBlocks = 40;
            this.strandsPerBlock = 40;
            this.particleRate = 80;
            this.maxParticles = 20;
        } else if (mode == 2) {
            this.viewRadiusBlocks = 72;
            this.strandsPerBlock = 130;
            this.strandHeight = 1.10f;
            this.heightVariance = 2.10f;
            this.particleRate = 450;
            this.maxParticles = 120;
        }
    }

    public static DenseGrassConfig load() {
        try {
            File file = FabricLoader.getInstance().getConfigDir().resolve("densegrass.json").toFile();
            if (file.exists() && file.length() > 5) {
                String json = Files.readString(file.toPath(), StandardCharsets.UTF_8);
                DenseGrassConfig cfg = GSON.fromJson(json, DenseGrassConfig.class);
                if (cfg != null) {
                    if (cfg.grassType == null) cfg.grassType = GrassType.SILK_BLADE;
                    if (cfg.maxParticles <= 0 && cfg.windParticles) cfg.maxParticles = 60;
                    return cfg;
                }
            }
        } catch (Throwable ignored) {
        }
        return new DenseGrassConfig();
    }

    public void save() {
        try {
            File file = FabricLoader.getInstance().getConfigDir().resolve("densegrass.json").toFile();
            if (file.getParentFile() != null) file.getParentFile().mkdirs();
            Files.writeString(file.toPath(), GSON.toJson(this), StandardCharsets.UTF_8);
        } catch (Throwable ignored) {
        }
    }
}
