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

    public enum GrassStyle { VELVET_TUFTS, SILK_LAWN, CLASSIC_BLADES, WILD_MEADOW, RIBBON_FUR, PRISMATIC_3D, TWIN_SPIKES }
    public enum MovementStyle { SOFT_CARPET, GENTLE_BREEZE, OCEAN_WAVES, STORMY_GUSTS }

    public boolean enabled = true;
    public GrassStyle grassStyle = GrassStyle.VELVET_TUFTS;

    public int grassBrightnessPct = 100;
    public int rootShadowPct = 98;
    public int gradientTipPct = 65;
    public int colorVariationPct = 22;
    public int sheenIntensityPct = 80;
    public boolean customTipColorEnabled = false;
    public int customTipColor = 0xE6D87A;
    public int tipColorBlendPct = 65;
    public boolean snowyFrostTips = true;

    public boolean entityPhysics = true;
    public int pushForcePct = 135;
    public int pushRadiusPct = 115;
    public int flattenDepthPct = 85;
    public int trailRecoverySec = 6;
    public boolean growOnDirt = false;

    public MovementStyle movementStyle = MovementStyle.SOFT_CARPET;
    public int windSpeedPct = 100;
    public int windStrengthPct = 90;
    public int windDirection = 45;
    public int waveScalePct = 100;
    public boolean animateDistantGrass = false;
    public boolean enableParticles = true;

    public int grassDensity = 24;
    public int grassHeightPct = 100;
    public int heightVariationPct = 55;
    public int grassThicknessPct = 100;
    public int spreadAnglePct = 55;
    public int renderChunks = 4;
    public int distantFadePct = 75;

    public static void load() {
        if (FILE.exists()) {
            try (FileReader reader = new FileReader(FILE)) {
                DenseGrassConfig loaded = GSON.fromJson(reader, DenseGrassConfig.class);
                if (loaded != null) {
                    if (loaded.trailRecoverySec < 1) loaded.trailRecoverySec = 6;
                    INSTANCE = loaded;
                }
            } catch (Exception e) { save(); }
        } else { save(); }
    }

    public static void save() {
        try (FileWriter writer = new FileWriter(FILE)) {
            GSON.toJson(INSTANCE, writer);
        } catch (Exception ignored) {}
    }
}
