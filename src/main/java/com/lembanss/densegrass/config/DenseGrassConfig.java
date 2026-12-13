package com.lembanss.densegrass.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

public class DenseGrassConfig {
    public enum GrassStyle {
        SILK_BLADES,
        WILD_MEADOW,
        SHORT_LAWN,
        VELVET_RIBBONS
    }

    public enum TipAccent {
        NATURAL,
        GOLDEN,
        SILVER,
        CUSTOM
    }

    public enum MovementStyle {
        SMOOTH_WAVE,
        GUST_FLOW,
        BREEZE_SWAY
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance()
            .getConfigDir()
            .resolve("densegrass.json");

    public static DenseGrassConfig INSTANCE = new DenseGrassConfig();

    public boolean enabled = true;
    public GrassStyle grassStyle = GrassStyle.SILK_BLADES;
    public TipAccent tipAccent = TipAccent.NATURAL;
    public boolean customTipColorEnabled = false;
    public int customTipColor = 0xF5D05A;
    public boolean snowyFrostTips = true;

    public int rootBlendPct = 65;
    public int grassBrightnessPct = 100;
    public int tipGradientPct = 70;
    public int tipColorBlendPct = 60;
    public int sheenIntensityPct = 35;
    public int hueJitterDeg = 12;

    public boolean entityPhysics = true;
    public MovementStyle movementStyle = MovementStyle.SMOOTH_WAVE;
    public int windSpeedPct = 100;
    public int windStrengthPct = 100;
    public int windDirection = 45;
    public int waveScalePct = 100;
    public int pushForcePct = 115;
    public int pushRadiusPct = 110;
    public int flattenDepthPct = 85;
    public int trailRecoverySec = 10;
    public boolean enableParticles = true;
    public boolean animateDistantGrass = true;

    public int grassDensity = 24;
    public int renderChunks = 8;
    public int grassHeightPct = 100;
    public int grassThicknessPct = 100;
    public int heightVariationPct = 35;
    public int spreadAnglePct = 40;
    public int distantFadePct = 35;
    public boolean growOnDirt = false;

    public static void load() {
        try {
            if (Files.exists(CONFIG_PATH)) {
                try (Reader reader = Files.newBufferedReader(CONFIG_PATH)) {
                    DenseGrassConfig loaded = GSON.fromJson(reader, DenseGrassConfig.class);
                    if (loaded != null) {
                        INSTANCE = loaded;
                    }
                }
            }
            INSTANCE.clampValues();
            save();
        } catch (Exception ignored) {
            INSTANCE.clampValues();
        }
    }

    public static void save() {
        try {
            INSTANCE.clampValues();
            Path parent = CONFIG_PATH.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (Writer writer = Files.newBufferedWriter(CONFIG_PATH)) {
                GSON.toJson(INSTANCE, writer);
            }
        } catch (Exception ignored) {
        }
    }

    public void clampValues() {
        if (grassStyle == null) grassStyle = GrassStyle.SILK_BLADES;
        if (tipAccent == null) tipAccent = TipAccent.NATURAL;
        if (movementStyle == null) movementStyle = MovementStyle.SMOOTH_WAVE;

        rootBlendPct = clamp(rootBlendPct, 0, 125);
        grassBrightnessPct = clamp(grassBrightnessPct, 50, 150);
        tipGradientPct = clamp(tipGradientPct, 0, 150);
        tipColorBlendPct = clamp(tipColorBlendPct, 0, 100);
        sheenIntensityPct = clamp(sheenIntensityPct, 0, 100);
        hueJitterDeg = clamp(hueJitterDeg, 0, 45);

        windSpeedPct = clamp(windSpeedPct, 0, 250);
        windStrengthPct = clamp(windStrengthPct, 0, 250);
        windDirection = clamp(windDirection, 0, 360);
        waveScalePct = clamp(waveScalePct, 25, 250);
        pushForcePct = clamp(pushForcePct, 0, 250);
        pushRadiusPct = clamp(pushRadiusPct, 25, 250);
        flattenDepthPct = clamp(flattenDepthPct, 0, 150);
        trailRecoverySec = clamp(trailRecoverySec, 4, 60);

        grassDensity = clamp(grassDensity, 1, 128);
        renderChunks = clamp(renderChunks, 1, 16);
        grassHeightPct = clamp(grassHeightPct, 25, 250);
        grassThicknessPct = clamp(grassThicknessPct, 25, 250);
        heightVariationPct = clamp(heightVariationPct, 0, 100);
        spreadAnglePct = clamp(spreadAnglePct, 0, 100);
        distantFadePct = clamp(distantFadePct, 0, 100);

        customTipColor = customTipColor & 0xFFFFFF;
        customTipColorEnabled = (tipAccent == TipAccent.CUSTOM);
    }

    private static int clamp(int value, int min, int max) {
        int out = value;
        if (min > out) out = min;
        if (out > max) out = max;
        return out;
    }
}
