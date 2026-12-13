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
        RIBBON,
        VELVET,
        SILK,
        WILD,
        SHORT
    }

    public boolean enabled = true;
    public GrassStyle grassStyle = GrassStyle.RIBBON;

    public int renderChunks = 4;
    public int density = 45;
    public int bladeHeight = 55;
    public int bladeWidth = 135;
    public int heightVariation = 450;
    public int clumpScale = 180;
    public int clumpStrength = 600;
    public int randomLean = 450;

    public int windSpeed = 160;
    public int windStrength = 320;
    public int waveFluidity = 650;
    public int gustTurbulence = 250;

    public boolean physicalEnabled = true;
    public int entityPush = 850;
    public float bendDurationSec = 4.0f;
    public int recoverySmoothness = 600;

    public int tipSharpness = 300;
    public int curveArch = 550;

    public int tipColorTone = 500;
    public int sunlitTip = 620;
    public int greenSaturation = 550;
    public int rootShadow = 180;
    public int goldenTip = 350;

    public static DenseGrassConfig get() {
        if (INSTANCE == null) {
            INSTANCE = load();
        }
        return INSTANCE;
    }

    public void resetDefaults() {
        this.enabled = true;
        this.grassStyle = GrassStyle.RIBBON;
        this.renderChunks = 4;
        this.density = 45;
        this.bladeHeight = 55;
        this.bladeWidth = 135;
        this.heightVariation = 450;
        this.clumpScale = 180;
        this.clumpStrength = 600;
        this.randomLean = 450;
        this.windSpeed = 160;
        this.windStrength = 320;
        this.waveFluidity = 650;
        this.gustTurbulence = 250;
        this.physicalEnabled = true;
        this.entityPush = 850;
        this.bendDurationSec = 4.0f;
        this.recoverySmoothness = 600;
        this.tipSharpness = 300;
        this.curveArch = 550;
        this.tipColorTone = 500;
        this.sunlitTip = 620;
        this.greenSaturation = 550;
        this.rootShadow = 180;
        this.goldenTip = 350;
    }

    public static DenseGrassConfig load() {
        if (CONFIG_FILE.exists()) {
            try (FileReader reader = new FileReader(CONFIG_FILE)) {
                DenseGrassConfig cfg = GSON.fromJson(reader, DenseGrassConfig.class);
                if (cfg != null) {
                    if (cfg.grassStyle == null) {
                        cfg.grassStyle = GrassStyle.RIBBON;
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

