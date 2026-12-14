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
        super(Text.literal("DenseGrass v2.0 - Ultimate Icon Edition"));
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
        int tabW = 62;
        int startX = this.width / 2 - 160;
        String[] names = {"1.Custom", "2.Move", "3.Physics", "4.Types", "5.Color"};

        for (int t = 0; t != 5; t++) {
            final int idx = t;
            String label = (activeTab == idx) ? "§a[" + names[t] + "]" : names[t];
            this.addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> switchTab(idx))
                .dimensions(startX + t * (tabW + 2), 20, tabW, 18).build());
        }

        int col1 = this.width / 2 - 155;
        int col2 = this.width / 2 + 5;
        int y = 42;
        int step = 21;

        if (activeTab == 0) {
            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Mod Enabled: " + (cfg.enabled ? "§aON" : "§cOFF")),
                b -> {
                    cfg.enabled = !cfg.enabled;
                    b.setMessage(Text.literal("Mod Enabled: " + (cfg.enabled ? "§aON" : "§cOFF")));
                }).dimensions(col1, y, 150, 18).build());
            this.addDrawableChild(new IntSlider(col2, y, 150, 18, "Render Chunks", 2, 12, cfg.renderChunks, v -> cfg.renderChunks = v));
            y += step;

            this.addDrawableChild(new IntSlider(col1, y, 150, 18, "Density", 4, 1000, cfg.density, v -> cfg.density = v));
            this.addDrawableChild(new IntSlider(col2, y, 150, 18, "Blade Height", 10, 1000, cfg.bladeHeight, v -> cfg.bladeHeight = v));
            y += step;

            this.addDrawableChild(new IntSlider(col1, y, 150, 18, "Blade Width", 20, 1000, cfg.bladeWidth, v -> cfg.bladeWidth = v));
            this.addDrawableChild(new IntSlider(col2, y, 150, 18, "Height Var", 0, 1000, cfg.heightVariation, v -> cfg.heightVariation = v));
            y += step;

            this.addDrawableChild(new IntSlider(col1, y, 150, 18, "Patch Scale", 10, 1000, cfg.clumpScale, v -> cfg.clumpScale = v));
            this.addDrawableChild(new IntSlider(col2, y, 150, 18, "Patch Strength", 0, 1000, cfg.clumpStrength, v -> cfg.clumpStrength = v));
            y += step;

            this.addDrawableChild(new IntSlider(col1, y, 310, 18, "Random Scatter & Lean", 0, 1000, cfg.randomLean, v -> cfg.randomLean = v));
        } else if (activeTab == 1) {
            this.addDrawableChild(new IntSlider(col1, y, 150, 18, "Wind Speed", 0, 1000, cfg.windSpeed, v -> cfg.windSpeed = v));
            this.addDrawableChild(new IntSlider(col2, y, 150, 18, "Wind Strength", 0, 1000, cfg.windStrength, v -> cfg.windStrength = v));
            y += step;

            this.addDrawableChild(new IntSlider(col1, y, 150, 18, "Pocket Swirl", 0, 1000, cfg.pocketTurbulence, v -> cfg.pocketTurbulence = v));
            this.addDrawableChild(new IntSlider(col2, y, 150, 18, "Silk Flexibility", 0, 1000, cfg.silkFlexibility, v -> cfg.silkFlexibility = v));
            y += step;

            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Wind Particles: " + (cfg.windParticles ? "§aON" : "§cOFF")),
                b -> {
                    cfg.windParticles = !cfg.windParticles;
                    b.setMessage(Text.literal("Wind Particles: " + (cfg.windParticles ? "§aON" : "§cOFF")));
                }).dimensions(col1, y, 150, 18).build());
            this.addDrawableChild(new IntSlider(col2, y, 150, 18, "Particle Rate", 0, 1000, cfg.particleRate, v -> cfg.particleRate = v));
        } else if (activeTab == 2) {
            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Physics: " + (cfg.physicalEnabled ? "§aON" : "§cOFF")),
                b -> {
                    cfg.physicalEnabled = !cfg.physicalEnabled;
                    b.setMessage(Text.literal("Physics: " + (cfg.physicalEnabled ? "§aON" : "§cOFF")));
                }).dimensions(col1, y, 150, 18).build());
            this.addDrawableChild(new IntSlider(col2, y, 150, 18, "Push Force", 0, 1000, cfg.entityPush, v -> cfg.entityPush = v));
            y += step;

            this.addDrawableChild(new FloatSlider(col1, y, 150, 18, "Bend Time (s)", 0.5f, 10.0f, cfg.bendDurationSec, v -> cfg.bendDurationSec = v));
            this.addDrawableChild(new IntSlider(col2, y, 150, 18, "Rise Smoothness", 0, 1000, cfg.recoverySmoothness, v -> cfg.recoverySmoothness = v));
        } else if (activeTab == 3) {
            DenseGrassConfig.GrassType[] types = DenseGrassConfig.GrassType.values();
            String[] labels = {
                "1. Classic Ribbon (Wide Flat Top)",
                "2. Silk Threads (Ultra Flexible)",
                "3. Wild Meadow (Tangled & Tall)",
                "4. Velvet Carpet (Dense & Plush)",
                "5. Fine Needles (Sharp & Sleek)"
            };
            for (int i = 0; i != types.length; i++) {
                final DenseGrassConfig.GrassType gt = types[i];
                String prefix = (cfg.grassType == gt) ? "§a[SELECTED] " : "§7";
                this.addDrawableChild(ButtonWidget.builder(Text.literal(prefix + labels[i]), b -> {
                    cfg.grassType = gt;
                    switchTab(3);
                }).dimensions(col1, y, 310, 18).build());
                y += 20;
            }
        } else if (activeTab == 4) {
            this.addDrawableChild(new IntSlider(col1, y, 310, 18, "Tip Color (0:Black-250:DarkGreen-500:Green-1000:White)", 0, 1000, cfg.tipColorTone, v -> cfg.tipColorTone = v));
            y += step;

            this.addDrawableChild(new IntSlider(col1, y, 150, 18, "Pocket Sunlit", 0, 1000, cfg.sunlitTip, v -> cfg.sunlitTip = v));
            this.addDrawableChild(new IntSlider(col2, y, 150, 18, "Gradient Curve", 0, 1000, cfg.bladeGradientCurve, v -> cfg.bladeGradientCurve = v));
            y += step;

            this.addDrawableChild(new IntSlider(col1, y, 150, 18, "Green Richness", 0, 1000, cfg.greenSaturation, v -> cfg.greenSaturation = v));
            this.addDrawableChild(new IntSlider(col2, y, 150, 18, "Root Shadow", 0, 1000, cfg.rootShadow, v -> cfg.rootShadow = v));
            y += step;

            this.addDrawableChild(new IntSlider(col1, y, 150, 18, "Golden Sun Tip", 0, 1000, cfg.goldenTip, v -> cfg.goldenTip = v));
            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Snow & Weather: " + (cfg.weatherEffects ? "§aON" : "§cOFF")),
                b -> {
                    cfg.weatherEffects = !cfg.weatherEffects;
                    b.setMessage(Text.literal("Snow & Weather: " + (cfg.weatherEffects ? "§aON" : "§cOFF")));
                }).dimensions(col2, y, 150, 18).build());
        }

        int preY = this.height - 44;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("§bUltra FPS"), b -> {
            cfg.applyPreset(0);
            cfg.save();
            switchTab(activeTab);
        }).dimensions(col1, preY, 100, 16).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("§aBalanced"), b -> {
            cfg.applyPreset(1);
            cfg.save();
            switchTab(activeTab);
        }).dimensions(col1 + 105, preY, 100, 16).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("§dCinematic"), b -> {
            cfg.applyPreset(2);
            cfg.save();
            switchTab(activeTab);
        }).dimensions(col1 + 210, preY, 100, 16).build());

        int btnY = this.height - 24;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Reset Defaults"), b -> {
            cfg.resetDefaults();
            cfg.save();
            switchTab(activeTab);
        }).dimensions(col1, btnY, 150, 18).build());

        this.addDrawableChild(ButtonWidget.builder(ScreenTexts.DONE, b -> {
            cfg.save();
            if (this.client != null) {
                this.client.setScreen(this.parent);
            }
        }).dimensions(col2, btnY, 150, 18).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 7, 0x55FF55);
    }

    @Override
    public void close() {
        cfg.save();
        if (this.client != null) {
            this.client.setScreen(this.parent);
        }
    }

    private static class IntSlider extends SliderWidget {
        private final String label;
        private final int min, max;
        private final java.util.function.IntConsumer onChange;

        IntSlider(int x, int y, int w, int h, String label, int min, int max, int current, java.util.function.IntConsumer onChange) {
            super(x, y, w, h, Text.empty(), Math.max(0.0, Math.min(1.0, (double) (current - min) / (max - min))));
            this.label = label;
            this.min = min;
            this.max = max;
            this.onChange = onChange;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            int val = (int) Math.round(min + this.value * (max - min));
            setMessage(Text.literal(label + ": " + val));
        }

        @Override
        protected void applyValue() {
            int val = (int) Math.round(min + this.value * (max - min));
            onChange.accept(val);
        }
    }

    private static class FloatSlider extends SliderWidget {
        private final String label;
        private final float min, max;
        private final java.util.function.Consumer<Float> onChange;

        FloatSlider(int x, int y, int w, int h, String label, float min, float max, float current, java.util.function.Consumer<Float> onChange) {
            super(x, y, w, h, Text.empty(), Math.max(0.0, Math.min(1.0, (double) (current - min) / (max - min))));
            this.label = label;
            this.min = min;
            this.max = max;
            this.onChange = onChange;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            float val = (float) (min + this.value * (max - min));
            setMessage(Text.literal(String.format(Locale.ROOT, "%s: %.2f", label, val)));
        }

        @Override
        protected void applyValue() {
            float val = (float) (min + this.value * (max - min));
            onChange.accept(val);
        }
    }
}

