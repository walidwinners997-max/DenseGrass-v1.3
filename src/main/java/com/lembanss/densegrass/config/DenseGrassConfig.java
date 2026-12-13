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

    public enum GrassStyle { SILK_BLADES, VELVET_RIBBONS, WILD_MEADOW, SHORT_LAWN }
    public enum MovementStyle { GENTLE_BREEZE, ROLLING_WAVES, DYNAMIC_FLOW, STORMY_WIND }
    public enum TipAccent { NATURAL, GOLDEN, SILVER, CUSTOM }

    public boolean enabled = true;
    public GrassStyle grassStyle = GrassStyle.SILK_BLADES;
    public TipAccent tipAccent = TipAccent.NATURAL;

    public int grassBrightnessPct = 100;
    public int rootBlendPct = 100;
    public int tipGradientPct = 75;
    public int hueJitterDeg = 22;
    public int sheenIntensityPct = 65;
    public boolean customTipColorEnabled = false;
    public int customTipColor = 0xE6D87A;
    public int tipColorBlendPct = 60;
    public boolean snowyFrostTips = true;

    public boolean entityPhysics = true;
    public int pushForcePct = 130;
    public int pushRadiusPct = 115;
    public int flattenDepthPct = 85;
    public int trailRecoverySec = 6;
    public boolean growOnDirt = false;

    public MovementStyle movementStyle = MovementStyle.ROLLING_WAVES;
    public int windSpeedPct = 100;
    public int windStrengthPct = 95;
    public int windDirection = 45;
    public int waveScalePct = 110;
    public boolean animateDistantGrass = false;
    public boolean enableParticles = true;

    public int grassDensity = 28;
    public int grassHeightPct = 105;
    public int heightVariationPct = 40;
    public int grassThicknessPct = 100;
    public int spreadAnglePct = 15;
    public int renderChunks = 4;
    public int distantFadePct = 75;

    public static void load() {
        if (FILE.exists()) {
            try (FileReader reader = new FileReader(FILE)) {
                DenseGrassConfig loaded = GSON.fromJson(reader, DenseGrassConfig.class);
                if (loaded != null) {
                    if (4 > loaded.trailRecoverySec) loaded.trailRecoverySec = 4;
                    if (loaded.trailRecoverySec > 60) loaded.trailRecoverySec = 60;
                    if (loaded.grassStyle == null) loaded.grassStyle = GrassStyle.SILK_BLADES;
                    if (loaded.movementStyle == null) loaded.movementStyle = MovementStyle.ROLLING_WAVES;
                    if (loaded.tipAccent == null) {
                        loaded.tipAccent = loaded.customTipColorEnabled ? TipAccent.CUSTOM : TipAccent.NATURAL;
                    }
                    if (loaded.tipAccent == TipAccent.GOLDEN && !loaded.customTipColorEnabled) {
                        loaded.customTipColor = 0xF5D05A;
                    } else if (loaded.tipAccent == TipAccent.SILVER && !loaded.customTipColorEnabled) {
                        loaded.customTipColor = 0xDCE6F2;
                    }
                    INSTANCE = loaded;
                }
            } catch (Exception e) {
                save();
            }
        } else {
            save();
        }
    }

    public static void save() {
        try (FileWriter writer = new FileWriter(FILE)) {
            GSON.toJson(INSTANCE, writer);
        } catch (Exception ignored) {
        }
    }
}
