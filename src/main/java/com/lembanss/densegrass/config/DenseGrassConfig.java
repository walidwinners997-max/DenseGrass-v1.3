package com.lembanss.densegrass.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

public class DenseGrassConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("densegrass.json");
    private static DenseGrassConfig INSTANCE;

    public enum GrassStyle {
        RIBBON,
        TAPERED,
        MEADOW,
        CLASSIC
    }

    public enum WindMode {
        SMOOTH_WIND,
        HARSH_WIND,
        CARPET_SWEEP,
        REALISTIC_WIND
    }

    public enum GrassVibe {
        SUMMER,
        SPRING,
        AUTUMN,
        WINTERED
    }

    // Master Toggle & Vanilla Replace
    public boolean enabled = true;
    public boolean replaceVanillaGrass = true;
    public int viewRadiusBlocks = 32;

    // 1. Grass Customization
    public float strandHeight = 1.00f;
    public float strandWidth = 1.00f;
    public float heightVariance = 45.0f;
    public int strandsPerBlock = 96;
    public GrassStyle grassStyle = GrassStyle.TAPERED;

    // 2. Lighting and Color
    public float grassUniformity = 0.85f;
    public float grassColor = 0.00f;
    public float grassRoot = 0.45f;
    public float tipColor = 0.45f;

    // 3. Grass Movement
    public WindMode grassWind = WindMode.REALISTIC_WIND;
    public float moveSpeed = 0.50f;
    public float moveStrength = 0.55f;

    // 4. Effects & Audio
    public boolean grassParticles = true;
    public GrassVibe grassVibe = GrassVibe.SUMMER;
    public float grassMovingSound = 0.25f;
    public float grassWalkingSound = 0.45f;
    public boolean footprints = true;
    public float footprintsDuration = 7.0f;

    public static DenseGrassConfig get() {
        if (INSTANCE == null) {
            load();
        }
        return INSTANCE;
    }

    public static void load() {
        try {
            if (Files.exists(CONFIG_PATH)) {
                String json = Files.readString(CONFIG_PATH);
                DenseGrassConfig loaded = GSON.fromJson(json, DenseGrassConfig.class);
                if (loaded != null) {
                    if (loaded.grassStyle == null) loaded.grassStyle = GrassStyle.TAPERED;
                    if (loaded.grassWind == null) loaded.grassWind = WindMode.REALISTIC_WIND;
                    if (loaded.grassVibe == null) loaded.grassVibe = GrassVibe.SUMMER;
                    INSTANCE = loaded;
                    return;
                }
            }
        } catch (Throwable ignored) {}
        INSTANCE = new DenseGrassConfig();
        save();
    }

    public static void save() {
        if (INSTANCE == null) return;
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            Files.writeString(CONFIG_PATH, GSON.toJson(INSTANCE));
        } catch (Throwable ignored) {}
    }

    public DenseGrassConfig copy() {
        DenseGrassConfig c = new DenseGrassConfig();
        c.copyFrom(this);
        return c;
    }

    public void copyFrom(DenseGrassConfig o) {
        this.enabled = o.enabled;
        this.replaceVanillaGrass = o.replaceVanillaGrass;
        this.viewRadiusBlocks = o.viewRadiusBlocks;
        this.strandHeight = o.strandHeight;
        this.strandWidth = o.strandWidth;
        this.heightVariance = o.heightVariance;
        this.strandsPerBlock = o.strandsPerBlock;
        this.grassStyle = o.grassStyle;
        this.grassUniformity = o.grassUniformity;
        this.grassColor = o.grassColor;
        this.grassRoot = o.grassRoot;
        this.tipColor = o.tipColor;
        this.grassWind = o.grassWind;
        this.moveSpeed = o.moveSpeed;
        this.moveStrength = o.moveStrength;
        this.grassParticles = o.grassParticles;
        this.grassVibe = o.grassVibe;
        this.grassMovingSound = o.grassMovingSound;
        this.grassWalkingSound = o.grassWalkingSound;
        this.footprints = o.footprints;
        this.footprintsDuration = o.footprintsDuration;
    }
}
