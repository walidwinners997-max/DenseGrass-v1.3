package com.lembanss.densegrass.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;

public class DenseGrassConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final File FILE = new File(FabricLoader.getInstance().getConfigDir().toFile(), "densegrass.json");
    public static DenseGrassConfig INSTANCE = new DenseGrassConfig();

    public enum GrassStyle { CLASSIC_BLADES, WILD_MEADOW, RIBBON_FUR, PRISMATIC_3D }

    public boolean enabled = true;
    public GrassStyle grassStyle = GrassStyle.PRISMATIC_3D;
    public int grassDensity = 24;
    public int grassHeightPct = 95;
    public int heightVariationPct = 45;
    public int grassThicknessPct = 100;
    public int spreadAnglePct = 55;
    public int grassBrightnessPct = 100;
    public int rootShadowPct = 55;
    public int colorVariationPct = 20;
    public int sheenIntensityPct = 75;
    public boolean customTipColorEnabled = false;
    public int customTipColor = 0xE6D87A;
        public int tipColorBlendPct = 65;

    public boolean snowyFrostTips = true;

    public int windSpeedPct = 100;
    public int windStrengthPct = 85;
    public int windDirection = 45;
    public int waveScalePct = 100;
    public boolean enableParticles = true;
    public boolean entityPhysics = true;
    public int pushForcePct = 105;
    public int pushRadiusPct = 100;

    public int renderChunks = 3;
    public boolean growOnDirt = false;

    public static void load() {
        if (FILE.exists()) {
            try (FileReader reader = new FileReader(FILE)) {
                DenseGrassConfig loaded = GSON.fromJson(reader, DenseGrassConfig.class);
                if (loaded != null) INSTANCE = loaded;
            } catch (Exception e) { save(); }
        } else { save(); }
    }

    public static void save() {
        try (FileWriter writer = new FileWriter(FILE)) {
            GSON.toJson(INSTANCE, writer);
        } catch (Exception ignored) {}
    }
}
