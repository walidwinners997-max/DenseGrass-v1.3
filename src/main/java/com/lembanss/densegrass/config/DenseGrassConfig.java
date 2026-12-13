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
        SHORT,
        MEADOW
    }

    public boolean enabled = true;
    public GrassStyle grassStyle = GrassStyle.VELVET;

    public int renderChunks = 4;
    public int density = 32;
    public int bladeHeight = 52;
    public int bladeWidth = 115;
    public int heightVariation = 450;
    public int clumpScale = 180;
    public int clumpStrength = 600;
    public int randomLean = 550;

    public int windSpeed = 120;
    public int windStrength = 280;
    public int waveFluidity = 500;
    public int gustTurbulence = 300;

    public boolean physicalEnabled = true;
    public int entityPush = 850;
    public float bendDurationSec = 4.0f;
    public int recoverySmoothness = 600;

    public int tipSharpness = 550;
    public int curveArch = 500;

    public int tipColorTone = 500;
    public int greenSaturation = 550;
    public int rootShadow = 150;
    public int goldenTip = 300;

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
        this.density = 32;
        this.bladeHeight = 52;
        this.bladeWidth = 115;
        this.heightVariation = 450;
        this.clumpScale = 180;
        this.clumpStrength = 600;
        this.randomLean = 550;
        this.windSpeed = 120;
        this.windStrength = 280;
        this.waveFluidity = 500;
        this.gustTurbulence = 300;
        this.physicalEnabled = true;
        this.entityPush = 850;
        this.bendDurationSec = 4.0f;
        this.recoverySmoothness = 600;
        this.tipSharpness = 550;
        this.curveArch = 500;
        this.tipColorTone = 500;
        this.greenSaturation = 550;
        this.rootShadow = 150;
        this.goldenTip = 300;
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

