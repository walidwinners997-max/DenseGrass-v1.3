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

    public enum GrassStyle {
        VELVET,
        SILK,
        WILD,
        SHORT
    }

    public boolean enabled = true;
    public GrassStyle grassStyle = GrassStyle.VELVET;
    public int renderChunks = 4;
    public int density = 26;
    public float bladeHeight = 0.52f;
    public float bladeWidth = 0.115f;
    public float heightVariation = 35.0f;
    public float clumpScale = 0.18f;
    public float clumpStrength = 55.0f;
    public float randomLean = 45.0f;
    public float rootShadow = 18.0f;
    public float goldenTip = 35.0f;
    public float vibrancy = 15.0f;
    public float windSpeed = 1.0f;
    public float windStrength = 0.24f;
    public float entityPush = 85.0f;

    public static DenseGrassConfig get() {
        if (INSTANCE == null) {
            INSTANCE = load();
        }
        return INSTANCE;
    }

    public void resetDefaults() {
        this.enabled = true;
        this.grassStyle = GrassStyle.VELVET;
        this.renderChunks = 4;
        this.density = 26;
        this.bladeHeight = 0.52f;
        this.bladeWidth = 0.115f;
        this.heightVariation = 35.0f;
        this.clumpScale = 0.18f;
        this.clumpStrength = 55.0f;
        this.randomLean = 45.0f;
        this.rootShadow = 18.0f;
        this.goldenTip = 35.0f;
        this.vibrancy = 15.0f;
        this.windSpeed = 1.0f;
        this.windStrength = 0.24f;
        this.entityPush = 85.0f;
    }

    public static DenseGrassConfig load() {
        if (CONFIG_FILE.exists()) {
            try (FileReader reader = new FileReader(CONFIG_FILE)) {
                DenseGrassConfig cfg = GSON.fromJson(reader, DenseGrassConfig.class);
                if (cfg != null) {
                    if (cfg.grassStyle == null) {
                        cfg.grassStyle = GrassStyle.VELVET;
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

