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

    // 1. Style Grass
    public boolean enabled = true;
    public GrassStyle grassStyle = GrassStyle.RIBBON_FUR;

    // 2. Color Grass
    public int grassBrightnessPct = 100;
    public int rootShadowPct = 55;
    public int colorVariationPct = 25;
    public int sheenIntensityPct = 80;
    public boolean customTipColorEnabled = false;
    public int customTipColor = 0xE6D87A;
    public int tipColorBlendPct = 65;
    public boolean snowyFrostTips = true;

    // 3. Physical Grass
    public boolean entityPhysics = true;
    public int pushForcePct = 110;
    public int pushRadiusPct = 100;
    public int flattenDepthPct = 60;
    public boolean growOnDirt = false;
    public int trailRecoverySec = 4;

    // 4. Grass Movements
    public MovementStyle movementStyle = MovementStyle.SOFT_CARPET;
    public int windSpeedPct = 100;
    public int windStrengthPct = 90;
    public int windDirection = 45;
    public int waveScalePct = 100;
    public boolean enableParticles = true;

    // 5. Grass Customization (Up to 1000%)
    public int grassDensity = 24;
    public int shortTuftRatioPct = 45;
    public int grassHeightPct = 100;
    public int heightVariationPct = 45;
    public int grassThicknessPct = 100;
    public int spreadAnglePct = 55;
    public int renderChunks = 3;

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
