package com.lembanss.densegrass.config;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import java.util.Locale;

public class DenseGrassConfigScreen extends Screen {
    private final Screen parent;
    private final DenseGrassConfig cfg;
    private int activeTab = 0;

    public DenseGrassConfigScreen(Screen parent) {
        super(Text.literal("DenseGrass Studio"));
        this.parent = parent;
        this.cfg = DenseGrassConfig.get();
    }

    private void switchTab(int tab) {
        this.activeTab = tab;
        this.clearChildren();
        this.init();
    }

    @Override
    protected void init() {
        int col1 = this.width / 2 - 165;
        int col2 = this.width / 2 + 5;
        int tabW = 106;
        String[] tabs = {"Blades & Field", "Color & Shading", "Breeze & Physics"};

        for (int t = 0; t != 3; t++) {
            final int idx = t;
            String label = (activeTab == idx) ? "§a§l• " + tabs[t] + " •" : "§7" + tabs[t];
            this.addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> switchTab(idx))
                .dimensions(col1 + t * (tabW + 6), 22, tabW, 18).build());
        }

        int y = 46;
        int step = 22;

        if (activeTab == 0) {
            this.addDrawableChild(new IntSlider(col1, y, 160, 18, "Strands Per Block", "", 1, 240, cfg.strandsPerBlock, v -> cfg.strandsPerBlock = v));
            this.addDrawableChild(new FloatSlider(col2, y, 160, 18, "Meadow Sparsity", "", 0.00f, 1.00f, cfg.meadowSparsity, v -> cfg.meadowSparsity = v));
            y += step;

            this.addDrawableChild(new FloatSlider(col1, y, 160, 18, "Strand Height", "", 0.15f, 3.50f, cfg.strandHeight, v -> cfg.strandHeight = v));
            this.addDrawableChild(new FloatSlider(col2, y, 160, 18, "Height Variation", "%", 0.00f, 100.00f, cfg.heightVariance * 33.33f, v -> cfg.heightVariance = v / 33.33f));
            y += step;

            this.addDrawableChild(new FloatSlider(col1, y, 160, 18, "Strand Width", "x", 0.20f, 3.50f, cfg.strandWidth, v -> cfg.strandWidth = v));
            this.addDrawableChild(new IntSlider(col2, y, 160, 18, "View Radius", " blocks", 16, 128, cfg.viewRadiusBlocks, v -> cfg.viewRadiusBlocks = v));
            y += step;

            this.addDrawableChild(new FloatSlider(col1, y, 160, 18, "Breeze Speed Cap", "x", 0.00f, 4.00f, cfg.breezeSpeedCap, v -> cfg.breezeSpeedCap = v));
            this.addDrawableChild(ButtonWidget.builder(Text.literal("Foliage Style: §e" + getStyleName()), b -> {
                DenseGrassConfig.GrassType[] vals = DenseGrassConfig.GrassType.values();
                cfg.grassType = vals[(cfg.grassType.ordinal() + 1) % vals.length];
                b.setMessage(Text.literal("Foliage Style: §e" + getStyleName()));
            }).dimensions(col2, y, 160, 18).build());
            y += step;

            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Replace Vanilla Grass: " + (cfg.replaceVanillaGrass ? "§aON" : "§cOFF")),
                b -> {
                    cfg.replaceVanillaGrass = !cfg.replaceVanillaGrass;
                    b.setMessage(Text.literal("Replace Vanilla Grass: " + (cfg.replaceVanillaGrass ? "§aON" : "§cOFF")));
                }).dimensions(col1, y, 160, 18).build());

            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("DenseGrass Mod: " + (cfg.enabled ? "§aON" : "§cOFF")),
                b -> {
                    cfg.enabled = !cfg.enabled;
                    b.setMessage(Text.literal("DenseGrass Mod: " + (cfg.enabled ? "§aON" : "§cOFF")));
                }).dimensions(col2, y, 160, 18).build());
        } else if (activeTab == 1) {
            this.addDrawableChild(new FloatSlider(col1, y, 160, 18, "Field Brightness", "x", 0.20f, 2.00f, cfg.fieldBrightness, v -> cfg.fieldBrightness = v));
            this.addDrawableChild(new IntSlider(col2, y, 160, 18, "Leaf Hue Shift", " deg", 0, 45, cfg.leafHueShiftDeg, v -> cfg.leafHueShiftDeg = v));
            y += step;

            this.addDrawableChild(new FloatSlider(col1, y, 160, 18, "Root Tint Mult", "x", 0.40f, 1.50f, cfg.rootTintMult, v -> cfg.rootTintMult = v));
            this.addDrawableChild(new FloatSlider(col2, y, 160, 18, "Tip Glow Mult", "x", 0.40f, 2.20f, cfg.tipGlowMult, v -> cfg.tipGlowMult = v));
            y += step;

            this.addDrawableChild(new FloatSlider(col1, y, 160, 18, "Gradient Curve", "", 0.20f, 3.50f, cfg.gradientCurve, v -> cfg.gradientCurve = v));
            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Shader Shadow Sync: " + (cfg.shaderShadowSync ? "§aON" : "§cOFF")),
                b -> {
                    cfg.shaderShadowSync = !cfg.shaderShadowSync;
                    b.setMessage(Text.literal("Shader Shadow Sync: " + (cfg.shaderShadowSync ? "§aON" : "§cOFF")));
                }).dimensions(col2, y, 160, 18).build());
        } else if (activeTab == 2) {
            this.addDrawableChild(new IntSlider(col1, y, 160, 18, "Breeze Force", "", 0, 1000, cfg.breezeForce, v -> cfg.breezeForce = v));
            this.addDrawableChild(new IntSlider(col2, y, 160, 18, "Wave Length", "", 0, 1000, cfg.waveLength, v -> cfg.waveLength = v));
            y += step;

            this.addDrawableChild(new IntSlider(col1, y, 160, 18, "Tip Flutter", "", 0, 1000, cfg.tipFlutter, v -> cfg.tipFlutter = v));
            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Player Trampling: " + (cfg.physicsEnabled ? "§aON" : "§cOFF")),
                b -> {
                    cfg.physicsEnabled = !cfg.physicsEnabled;
                    b.setMessage(Text.literal("Player Trampling: " + (cfg.physicsEnabled ? "§aON" : "§cOFF")));
                }).dimensions(col2, y, 160, 18).build());
            y += step;

            this.addDrawableChild(new IntSlider(col1, y, 160, 18, "Trample Push", "", 0, 1000, cfg.trampleForce, v -> cfg.trampleForce = v));
            this.addDrawableChild(new FloatSlider(col2, y, 160, 18, "Recovery Time", "s", 0.50f, 10.00f, cfg.recoveryTimeSec, v -> cfg.recoveryTimeSec = v));
            y += step;

            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Drifting Leaves: " + (cfg.windParticles ? "§aON" : "§cOFF")),
                b -> {
                    cfg.windParticles = !cfg.windParticles;
                    b.setMessage(Text.literal("Drifting Leaves: " + (cfg.windParticles ? "§aON" : "§cOFF")));
                }).dimensions(col1, y, 160, 18).build());
            this.addDrawableChild(new IntSlider(col2, y, 160, 18, "Leaf Spawn Rate", "", 0, 1000, cfg.particleRate, v -> cfg.particleRate = v));
            y += step;

            this.addDrawableChild(new IntSlider(col1, y, 160, 18, "Max Leaf Particles", "", 0, 250, cfg.maxParticles, v -> cfg.maxParticles = v));
            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Storm Uprooting: " + (cfg.stormUprooting ? "§aON" : "§cOFF")),
                b -> {
                    cfg.stormUprooting = !cfg.stormUprooting;
                    b.setMessage(Text.literal("Storm Uprooting: " + (cfg.stormUprooting ? "§aON" : "§cOFF")));
                }).dimensions(col2, y, 160, 18).build());
        }
        int preY = this.height - 44;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("§bPerformance"), b -> {
            cfg.applyPreset(0);
            cfg.save();
            switchTab(activeTab);
        }).dimensions(col1, preY, 106, 16).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("§aBalanced"), b -> {
            cfg.applyPreset(1);
            cfg.save();
            switchTab(activeTab);
        }).dimensions(col1 + 112, preY, 106, 16).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("§dUltra Lush"), b -> {
            cfg.applyPreset(2);
            cfg.save();
            switchTab(activeTab);
        }).dimensions(col1 + 224, preY, 106, 16).build());

        int btnY = this.height - 24;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Reset Defaults"), b -> {
            cfg.resetDefaults();
            cfg.save();
            switchTab(activeTab);
        }).dimensions(col1, btnY, 160, 18).build());

        this.addDrawableChild(ButtonWidget.builder(ScreenTexts.DONE, b -> {
            cfg.save();
            if (this.client != null) {
                this.client.setScreen(this.parent);
            }
        }).dimensions(col2, btnY, 160, 18).build());
    }

    private String getStyleName() {
        if (cfg.grassType == DenseGrassConfig.GrassType.BANDED_RIBBON) return "Banded 4-Tone";
        if (cfg.grassType == DenseGrassConfig.GrassType.WILD_MEADOW) return "Wild Meadow";
        return "Silk Tapered";
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        int panelLeft = this.width / 2 - 175;
        int panelRight = this.width / 2 + 175;
        context.fill(panelLeft, 4, panelRight, this.height - 4, 0x660B140B);
        context.drawBorder(panelLeft, 4, 350, this.height - 8, 0xAA44CC44);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context, mouseX, mouseY, delta);
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(this.textRenderer, "§a§lDENSEGRASS STUDIO", this.width / 2, 9, 0xFFFFFF);
    }

    @Override
    public void close() {
        cfg.save();
        if (this.client != null) {
            this.client.setScreen(this.parent);
        }
    }

    private static class IntSlider extends SliderWidget {
        private final String label, suffix;
        private final int min, max;
        private final java.util.function.IntConsumer onChange;

        IntSlider(int x, int y, int w, int h, String label, String suffix, int min, int max, int current, java.util.function.IntConsumer onChange) {
            super(x, y, w, h, Text.empty(), Math.max(0.0, Math.min(1.0, (double) (current - min) / (max - min))));
            this.label = label;
            this.suffix = suffix;
            this.min = min;
            this.max = max;
            this.onChange = onChange;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            int val = (int) Math.round(min + this.value * (max - min));
            setMessage(Text.literal(label + ": " + val + suffix));
        }

        @Override
        protected void applyValue() {
            int val = (int) Math.round(min + this.value * (max - min));
            onChange.accept(val);
        }
    }

    private static class FloatSlider extends SliderWidget {
        private final String label, suffix;
        private final float min, max;
        private final java.util.function.Consumer<Float> onChange;

        FloatSlider(int x, int y, int w, int h, String label, String suffix, float min, float max, float current, java.util.function.Consumer<Float> onChange) {
            super(x, y, w, h, Text.empty(), Math.max(0.0, Math.min(1.0, (double) (current - min) / (max - min))));
            this.label = label;
            this.suffix = suffix;
            this.min = min;
            this.max = max;
            this.onChange = onChange;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            float val = (float) (min + this.value * (max - min));
            setMessage(Text.literal(String.format(Locale.ROOT, "%s: %.2f%s", label, val, suffix)));
        }

        @Override
        protected void applyValue() {
            float val = (float) (min + this.value * (max - min));
            onChange.accept(val);
        }
    }
}
