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

    // 1. Blades & Field
    public int strandsPerBlock = 68;        // 1 -> 240
    public float meadowSparsity = 0.06f;    // 0.00 -> 1.00
    public float strandHeight = 0.90f;      // 0.15 -> 3.50
    public float heightVariance = 1.25f;    // 0.00x -> 3.00x (FBM Multi-Octave)
    public float strandWidth = 1.05f;       // 0.20x -> 3.50x
    public int viewRadiusBlocks = 56;       // 16 -> 128 blocks (مربوط تلقائياً بشنك اللعبة)
    public float breezeSpeedCap = 1.15f;    // 0.00x -> 4.00x
    public boolean replaceVanillaGrass = false;

    // 2. Color & Shading (ألوان طبيعية واقعية بدون إفراط في الإشراق)
    public float fieldBrightness = 0.96f;   // 0.20x -> 2.00x
    public int leafHueShiftDeg = 7;         // 0 -> 45 degrees
    public float rootTintMult = 0.85f;      // 0.40x -> 1.50x
    public float tipGlowMult = 1.12f;       // 0.40x -> 2.20x
    public float gradientCurve = 1.35f;     // 0.20 -> 3.50
    public boolean shaderShadowSync = false;

    // 3. Breeze & Physics
    public int breezeForce = 380;
    public int waveLength = 580;
    public int tipFlutter = 260;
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
        this.heightVariance = 1.25f;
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
        this.breezeForce = 380;
        this.waveLength = 580;
        this.tipFlutter = 260;
        this.physicsEnabled = true;
        this.trampleForce = 850;
        this.recoveryTimeSec = 4.0f;
        this.windParticles = true;
        this.particleRate = 220;
        this.maxParticles = 50;
    }

    public void applyPreset(int mode) {
        resetDefaults();
        if (mode == 0) { // High FPS
            this.viewRadiusBlocks = 40;
            this.strandsPerBlock = 40;
            this.particleRate = 80;
            this.maxParticles = 20;
        } else if (mode == 2) { // Ultra Lush
            this.viewRadiusBlocks = 72;
            this.strandsPerBlock = 120;
            this.strandHeight = 1.15f;
            this.heightVariance = 1.50f;
            this.particleRate = 420;
            this.maxParticles = 110;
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
                        cfg.maxParticles = 50;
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

