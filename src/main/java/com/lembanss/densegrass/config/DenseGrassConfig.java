package com.lembanss.densegrass.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class DenseGrassConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static DenseGrassConfig INSTANCE = load();

    public enum GrassStyle {
        SILK_ARC,
        CLASSIC_RIBBON
    }

    // 1. Grass Control
    public boolean enabled = true;
    public GrassStyle grassStyle = GrassStyle.SILK_ARC;
    public int strandsPerBlock = 56;
    public float strandHeight = 0.85f;
    public float strandWidth = 1.00f;
    public float heightVariance = 1.45f;
    public int viewRadiusBlocks = 40;
    public boolean replaceVanillaGrass = true;

    // 2. Color Grass (Root 30% locked to biome, Tip reaches up to 70% max)
    public float tipColorReach = 0.55f;
    public float tipBrightness = 1.12f;
    public int hueShiftDeg = 6;
    public float gradientCurve = 1.25f;

    // 3. Game Physics
    public float rippleStrength = 0.45f;
    public float rippleSpeed = 1.00f;
    public float tipFlutter = 0.25f;
    public boolean carvedFootpath = true;
    public float pathRecoverySec = 4.0f;
    public boolean antiClipping = true;
    public static DenseGrassConfig get() {
        if (INSTANCE == null) {
            INSTANCE = load();
        }
        return INSTANCE;
    }

    public void resetDefaults() {
        this.enabled = true;
        this.grassStyle = GrassStyle.SILK_ARC;
        this.strandsPerBlock = 56;
        this.strandHeight = 0.85f;
        this.strandWidth = 1.00f;
        this.heightVariance = 1.45f;
        this.viewRadiusBlocks = 40;
        this.replaceVanillaGrass = true;

        this.tipColorReach = 0.55f;
        this.tipBrightness = 1.12f;
        this.hueShiftDeg = 6;
        this.gradientCurve = 1.25f;

        this.rippleStrength = 0.45f;
        this.rippleSpeed = 1.00f;
        this.tipFlutter = 0.25f;
        this.carvedFootpath = true;
        this.pathRecoverySec = 4.0f;
        this.antiClipping = true;
    }

    public static DenseGrassConfig load() {
        try {
            File file = FabricLoader.getInstance().getConfigDir().resolve("densegrass.json").toFile();
            if (file.exists() && file.length() > 5) {
                String json = Files.readString(file.toPath(), StandardCharsets.UTF_8);
                DenseGrassConfig cfg = GSON.fromJson(json, DenseGrassConfig.class);
                if (cfg != null) {
                    if (cfg.grassStyle == null) cfg.grassStyle = GrassStyle.SILK_ARC;
                    if (cfg.tipColorReach > 0.70f) cfg.tipColorReach = 0.70f;
                    return cfg;
                }
            }
        } catch (Throwable ignored) {
        }
        return new DenseGrassConfig();
    }

    public void save() {
        try {
            if (this.tipColorReach > 0.70f) this.tipColorReach = 0.70f;
            File file = FabricLoader.getInstance().getConfigDir().resolve("densegrass.json").toFile();
            if (file.getParentFile() != null) file.getParentFile().mkdirs();
            Files.writeString(file.toPath(), GSON.toJson(this), StandardCharsets.UTF_8);
        } catch (Throwable ignored) {
        }
    }
}
