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

    public int renderChunks = 4;
    public int density = 56;
    public int bladeHeight = 62;
    public int bladeWidth = 115;
    public int heightVariation = 420;
    public int patchContrast = 550;

    public int windSpeed = 140;
    public int windStrength = 420;
    public int waveScale = 520;
    public int tipSway = 650;

    public boolean physicalEnabled = true;
    public int entityPush = 850;
    public float bendDurationSec = 4.0f;
    public int recoverySmoothness = 650;

    public int rootShadow = 780;
    public int greenVibrance = 680;
    public int sunHighlight = 720;
    public int bladeShadowContrast = 650;
    public int warmTipTint = 340;
    public int tipBrightness = 580;

    public boolean weatherEffects = true;
    public boolean windParticles = true;
    public int particleRate = 220;
    public static DenseGrassConfig get() {
        if (INSTANCE == null) {
            INSTANCE = load();
        }
        return INSTANCE;
    }

    public void resetDefaults() {
        this.enabled = true;
        this.grassType = GrassType.SILK_BLADE;
        this.renderChunks = 4;
        this.density = 56;
        this.bladeHeight = 62;
        this.bladeWidth = 115;
        this.heightVariation = 420;
        this.patchContrast = 550;
        this.windSpeed = 140;
        this.windStrength = 420;
        this.waveScale = 520;
        this.tipSway = 650;
        this.physicalEnabled = true;
        this.entityPush = 850;
        this.bendDurationSec = 4.0f;
        this.recoverySmoothness = 650;
        this.rootShadow = 780;
        this.greenVibrance = 680;
        this.sunHighlight = 720;
        this.bladeShadowContrast = 650;
        this.warmTipTint = 340;
        this.tipBrightness = 580;
        this.weatherEffects = true;
        this.windParticles = true;
        this.particleRate = 220;
    }

    public void applyPreset(int mode) {
        resetDefaults();
        if (mode == 0) {
            this.renderChunks = 3;
            this.density = 36;
            this.particleRate = 100;
        } else if (mode == 2) {
            this.renderChunks = 5;
            this.density = 80;
            this.bladeHeight = 72;
            this.particleRate = 350;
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
