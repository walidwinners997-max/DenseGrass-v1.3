package com.lembanss.densegrass.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;

public class DenseGrassConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static DenseGrassConfig INSTANCE = null;

    private static File getConfigFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("densegrass.json").toFile();
    }

    public enum GrassType {
        SILK_BLADE,
        BANDED_RIBBON,
        WILD_MEADOW
    }

    public boolean enabled = true;
    public GrassType grassType = GrassType.SILK_BLADE;

    // 1. Blades & Field
    public int strandsPerBlock = 68;
    public float meadowSparsity = 0.06f;
    public float strandHeight = 0.90f;
    public float heightVariance = 1.35f;
    public float strandWidth = 1.05f;
    public int viewRadiusBlocks = 56;
    public float breezeSpeedCap = 1.15f;
    public boolean replaceVanillaGrass = false;

    // 2. Color & Shading
    public float fieldBrightness = 0.96f;
    public int leafHueShiftDeg = 7;
    public float rootTintMult = 0.85f;
    public float tipGlowMult = 1.12f;
    public float gradientCurve = 1.35f;
    public boolean shaderShadowSync = false;

    // 3. Breeze & Physics
    public int breezeForce = 400;
    public int waveLength = 600;
    public int tipFlutter = 280;
    public boolean physicsEnabled = true;
    public int trampleForce = 850;
    public float recoveryTimeSec = 4.0f;
    public boolean windParticles = true;
    public int particleRate = 220;
    public int maxParticles = 50;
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
        this.meadowSparsity = 0.06f;
        this.strandHeight = 0.90f;
        this.heightVariance = 1.35f;
        this.strandWidth = 1.05f;
        this.viewRadiusBlocks = 56;
        this.breezeSpeedCap = 1.15f;
        this.replaceVanillaGrass = false;
        this.fieldBrightness = 0.96f;
        this.leafHueShiftDeg = 7;
        this.rootTintMult = 0.85f;
        this.tipGlowMult = 1.12f;
        this.gradientCurve = 1.35f;
        this.shaderShadowSync = false;
        this.breezeForce = 400;
        this.waveLength = 600;
        this.tipFlutter = 280;
        this.physicsEnabled = true;
        this.trampleForce = 850;
        this.recoveryTimeSec = 4.0f;
        this.windParticles = true;
        this.particleRate = 220;
        this.maxParticles = 50;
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
            this.strandsPerBlock = 120;
            this.strandHeight = 1.15f;
            this.heightVariance = 1.65f;
            this.particleRate = 420;
            this.maxParticles = 110;
        }
    }

    public static DenseGrassConfig load() {
        try {
            File file = getConfigFile();
            if (file.exists()) {
                try (FileReader reader = new FileReader(file)) {
                    DenseGrassConfig cfg = GSON.fromJson(reader, DenseGrassConfig.class);
                    if (cfg != null) {
                        if (cfg.grassType == null) {
                            cfg.grassType = GrassType.SILK_BLADE;
                        }
                        if (cfg.maxParticles <= 0 && cfg.windParticles) {
                            cfg.maxParticles = 50;
                        }
                        return cfg;
                    }
                }
            }
        } catch (Throwable e) {
            e.printStackTrace();
        }
        DenseGrassConfig def = new DenseGrassConfig();
        def.save();
        return def;
    }

    public void save() {
        try {
            File file = getConfigFile();
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            try (FileWriter writer = new FileWriter(file)) {
                GSON.toJson(this, writer);
            }
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }
}
