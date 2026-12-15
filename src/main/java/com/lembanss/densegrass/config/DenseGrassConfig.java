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
    private static final File CONFIG_FILE = new File(FabricLoader.getInstance().getConfigDir().toFile(), "densegrass.json");
    public static DenseGrassConfig INSTANCE = new DenseGrassConfig();

    public enum GrassType {
        SILK_BLADE,
        BANDED_RIBBON,
        WILD_MEADOW
    }

    public boolean enabled = true;
    public GrassType grassType = GrassType.SILK_BLADE;

    // 1. Blades & Field (مدى ضخم وفرق واضح)
    public int strandsPerBlock = 72;        // 1 -> 240
    public float meadowSparsity = 0.08f;    // 0.00 -> 1.00
    public float strandHeight = 1.00f;      // 0.15 -> 4.00
    public float heightVariance = 0.90f;    // 0.00x -> 3.00x
    public float strandWidth = 1.15f;       // 0.20x -> 4.00x
    public int viewRadiusBlocks = 56;       // 16 -> 128 blocks
    public float breezeSpeedCap = 1.25f;    // 0.00x -> 5.00x
    public boolean replaceVanillaGrass = false;

    // 2. Color & Shading
    public float fieldBrightness = 1.00f;   // 0.20x -> 2.50x
    public int leafHueShiftDeg = 10;        // 0 -> 60 degrees
    public float rootTintMult = 1.00f;      // 0.40x -> 1.80x
    public float tipGlowMult = 1.35f;       // 0.40x -> 3.00x
    public float gradientCurve = 1.45f;     // 0.20 -> 4.00
    public boolean shaderShadowSync = false;

    // 3. Breeze & Physics
    public int breezeForce = 450;
    public int waveLength = 550;
    public int tipFlutter = 320;
    public boolean physicsEnabled = true;
    public int trampleForce = 900;
    public float recoveryTimeSec = 4.0f;
    public boolean windParticles = true;
    public int particleRate = 250;
    public int maxParticles = 60;
    public static DenseGrassConfig get() {
        if (INSTANCE == null) {
            INSTANCE = load();
        }
        return INSTANCE;
    }

    public void resetDefaults() {
        this.enabled = true;
        this.grassType = GrassType.SILK_BLADE;
        this.strandsPerBlock = 72;
        this.meadowSparsity = 0.08f;
        this.strandHeight = 1.00f;
        this.heightVariance = 0.90f;
        this.strandWidth = 1.15f;
        this.viewRadiusBlocks = 56;
        this.breezeSpeedCap = 1.25f;
        this.replaceVanillaGrass = false;
        this.fieldBrightness = 1.00f;
        this.leafHueShiftDeg = 10;
        this.rootTintMult = 1.00f;
        this.tipGlowMult = 1.35f;
        this.gradientCurve = 1.45f;
        this.shaderShadowSync = false;
        this.breezeForce = 450;
        this.waveLength = 550;
        this.tipFlutter = 320;
        this.physicsEnabled = true;
        this.trampleForce = 900;
        this.recoveryTimeSec = 4.0f;
        this.windParticles = true;
        this.particleRate = 250;
        this.maxParticles = 60;
    }

    public void applyPreset(int mode) {
        resetDefaults();
        if (mode == 0) { // High FPS
            this.viewRadiusBlocks = 40;
            this.strandsPerBlock = 38;
            this.particleRate = 80;
            this.maxParticles = 20;
        } else if (mode == 2) { // Ultra Lush
            this.viewRadiusBlocks = 72;
            this.strandsPerBlock = 130;
            this.strandHeight = 1.35f;
            this.heightVariance = 1.35f;
            this.particleRate = 500;
            this.maxParticles = 140;
        }
    }

    public static DenseGrassConfig load() {
        if (CONFIG_FILE.exists()) {
            try (FileReader reader = new FileReader(CONFIG_FILE)) {
                DenseGrassConfig cfg = GSON.fromJson(reader, DenseGrassConfig.class);
                if (cfg != null) {
                    if (cfg.grassType == null) {
                        cfg.grassType = GrassType.SILK_BLADE;
                    }
                    if (cfg.maxParticles <= 0 && cfg.windParticles) {
                        cfg.maxParticles = 60;
                    }
                    return cfg;
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        DenseGrassConfig def = new DenseGrassConfig();
        def.save();
        return def;
    }

    public void save() {
        try (FileWriter writer = new FileWriter(CONFIG_FILE)) {
            GSON.toJson(this, writer);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
