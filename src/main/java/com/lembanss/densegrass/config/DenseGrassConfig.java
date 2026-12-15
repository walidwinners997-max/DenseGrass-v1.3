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
    public int strandsPerBlock = 64;        // 1 -> 160
    public float meadowSparsity = 0.08f;    // 0.00 -> 1.00
    public float strandHeight = 0.95f;      // 0.20 -> 2.50
    public float heightVariance = 0.45f;    // 0.00x -> 1.50x
    public float strandWidth = 1.15f;       // 0.30x -> 2.50x
    public int viewRadiusBlocks = 56;       // 16 -> 128 blocks
    public float breezeSpeedCap = 1.25f;    // 0.00x -> 3.00x
    public boolean replaceVanillaGrass = false;

    // 2. Color & Shading
    public float fieldBrightness = 1.00f;   // 0.30x -> 1.80x
    public int leafHueShiftDeg = 8;         // 0 -> 35 degrees
    public float rootTintMult = 1.00f;      // 0.50x -> 1.50x
    public float tipGlowMult = 1.35f;       // 0.50x -> 2.20x
    public float gradientCurve = 1.45f;     // 0.30 -> 3.00
    public boolean shaderShadowSync = false;

    // 3. Breeze & Physics
    public int breezeForce = 420;
    public int waveLength = 550;
    public int tipFlutter = 300;
    public boolean physicsEnabled = true;
    public int trampleForce = 850;
    public float recoveryTimeSec = 4.0f;
    public boolean windParticles = true;
    public int particleRate = 180;
    public int maxParticles = 35;

    public static DenseGrassConfig get() {
        if (INSTANCE == null) {
            INSTANCE = load();
        }
        return INSTANCE;
    }

    public void resetDefaults() {
        this.enabled = true;
        this.grassType = GrassType.SILK_BLADE;
        this.strandsPerBlock = 64;
        this.meadowSparsity = 0.08f;
        this.strandHeight = 0.95f;
        this.heightVariance = 0.45f;
        this.strandWidth = 1.15f;
        this.viewRadiusBlocks = 56;
        this.breezeSpeedCap = 1.25f;
        this.replaceVanillaGrass = false;
        this.fieldBrightness = 1.00f;
        this.leafHueShiftDeg = 8;
        this.rootTintMult = 1.00f;
        this.tipGlowMult = 1.35f;
        this.gradientCurve = 1.45f;
        this.shaderShadowSync = false;
        this.breezeForce = 420;
        this.waveLength = 550;
        this.tipFlutter = 300;
        this.physicsEnabled = true;
        this.trampleForce = 850;
        this.recoveryTimeSec = 4.0f;
        this.windParticles = true;
        this.particleRate = 180;
        this.maxParticles = 35;
    }

    public void applyPreset(int mode) {
        resetDefaults();
        if (mode == 0) { // High FPS
            this.viewRadiusBlocks = 40;
            this.strandsPerBlock = 38;
            this.particleRate = 60;
            this.maxParticles = 15;
        } else if (mode == 2) { // Ultra Lush
            this.viewRadiusBlocks = 72;
            this.strandsPerBlock = 96;
            this.strandHeight = 1.15f;
            this.particleRate = 300;
            this.maxParticles = 75;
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

