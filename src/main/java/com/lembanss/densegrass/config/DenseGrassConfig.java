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
        CLASSIC_RIBBON,
        SILK_THREADS,
        WILD_MEADOW,
        VELVET_CARPET,
        FINE_NEEDLES
    }

    public boolean enabled = true;
    public GrassType grassType = GrassType.CLASSIC_RIBBON;

    public int renderChunks = 4;
    public int density = 48;
    public int bladeHeight = 58;
    public int bladeWidth = 125;
    public int heightVariation = 480;
    public int clumpScale = 180;
    public int clumpStrength = 620;
    public int randomLean = 480;

    public int windSpeed = 160;
    public int windStrength = 360;
    public int pocketTurbulence = 650;
    public int silkFlexibility = 850;

    public boolean physicalEnabled = true;
    public int entityPush = 850;
    public float bendDurationSec = 4.0f;
    public int recoverySmoothness = 620;

    public int tipColorTone = 500;
    public int sunlitTip = 750;
    public int bladeGradientCurve = 500;
    public int greenSaturation = 550;
    public int rootShadow = 220;
    public int goldenTip = 380;

    public boolean weatherEffects = true;
    public boolean windParticles = true;
    public int particleRate = 280;

    public static DenseGrassConfig get() {
        if (INSTANCE == null) {
            INSTANCE = load();
        }
        return INSTANCE;
    }

    public void resetDefaults() {
        this.enabled = true;
        this.grassType = GrassType.CLASSIC_RIBBON;
        this.renderChunks = 4;
        this.density = 48;
        this.bladeHeight = 58;
        this.bladeWidth = 125;
        this.heightVariation = 480;
        this.clumpScale = 180;
        this.clumpStrength = 620;
        this.randomLean = 480;
        this.windSpeed = 160;
        this.windStrength = 360;
        this.pocketTurbulence = 650;
        this.silkFlexibility = 850;
        this.physicalEnabled = true;
        this.entityPush = 850;
        this.bendDurationSec = 4.0f;
        this.recoverySmoothness = 620;
        this.tipColorTone = 500;
        this.sunlitTip = 750;
        this.bladeGradientCurve = 500;
        this.greenSaturation = 550;
        this.rootShadow = 220;
        this.goldenTip = 380;
        this.weatherEffects = true;
        this.windParticles = true;
        this.particleRate = 280;
    }

    public void applyPreset(int mode) {
        resetDefaults();
        if (mode == 0) {
            this.renderChunks = 3;
            this.density = 24;
            this.silkFlexibility = 250;
            this.particleRate = 120;
        } else if (mode == 2) {
            this.renderChunks = 5;
            this.density = 75;
            this.silkFlexibility = 1000;
            this.particleRate = 450;
        }
    }

    public static DenseGrassConfig load() {
        if (CONFIG_FILE.exists()) {
            try (FileReader reader = new FileReader(CONFIG_FILE)) {
                DenseGrassConfig cfg = GSON.fromJson(reader, DenseGrassConfig.class);
                if (cfg != null) {
                    if (cfg.grassType == null) {
                        cfg.grassType = GrassType.CLASSIC_RIBBON;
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

