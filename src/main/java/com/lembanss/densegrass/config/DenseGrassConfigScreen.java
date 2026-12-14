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
        super(Text.literal("DenseGrass v3.0 - Silk & Shadow Edition"));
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
        String[] names = {"1.Shape", "2.Wind", "3.Physics", "4.Types", "5.Shadow"};

        for (int t = 0; t != 5; t++) {
            final int idx = t;
            String label = (activeTab == idx) ? "§a[" + names[t] + "]" : names[t];
            this.addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> switchTab(idx))
                .dimensions(startX + t * (tabW + 2), 20, tabW, 18).build());
        }

        int col1 = this.width / 2 - 155;
        int col2 = this.width / 2 + 5;
        int y = 44;
        int step = 22;

        if (activeTab == 0) {
            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Mod Enabled: " + (cfg.enabled ? "§aON" : "§cOFF")),
                b -> {
                    cfg.enabled = !cfg.enabled;
                    b.setMessage(Text.literal("Mod Enabled: " + (cfg.enabled ? "§aON" : "§cOFF")));
                }).dimensions(col1, y, 150, 18).build());
            this.addDrawableChild(new IntSlider(col2, y, 150, 18, "Render Chunks", 2, 10, cfg.renderChunks, v -> cfg.renderChunks = v));
            y += step;

            this.addDrawableChild(new IntSlider(col1, y, 150, 18, "Density", 8, 250, cfg.density, v -> cfg.density = v));
            this.addDrawableChild(new IntSlider(col2, y, 150, 18, "Blade Height", 15, 250, cfg.bladeHeight, v -> cfg.bladeHeight = v));
            y += step;

            this.addDrawableChild(new IntSlider(col1, y, 150, 18, "Blade Width", 30, 300, cfg.bladeWidth, v -> cfg.bladeWidth = v));
            this.addDrawableChild(new IntSlider(col2, y, 150, 18, "Height Var", 0, 1000, cfg.heightVariation, v -> cfg.heightVariation = v));
            y += step;

            this.addDrawableChild(new IntSlider(col1, y, 310, 18, "Meadow Patch Contrast", 0, 1000, cfg.patchContrast, v -> cfg.patchContrast = v));
        } else if (activeTab == 1) {
            this.addDrawableChild(new IntSlider(col1, y, 150, 18, "Wind Speed", 0, 500, cfg.windSpeed, v -> cfg.windSpeed = v));
            this.addDrawableChild(new IntSlider(col2, y, 150, 18, "Wind Strength", 0, 1000, cfg.windStrength, v -> cfg.windStrength = v));
            y += step;

            this.addDrawableChild(new IntSlider(col1, y, 150, 18, "Wave Patch Scale", 0, 1000, cfg.waveScale, v -> cfg.waveScale = v));
            this.addDrawableChild(new IntSlider(col2, y, 150, 18, "Tip Silk Sway", 0, 1000, cfg.tipSway, v -> cfg.tipSway = v));
            y += step;

            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Wind Leaves: " + (cfg.windParticles ? "§aON" : "§cOFF")),
                b -> {
                    cfg.windParticles = !cfg.windParticles;
                    b.setMessage(Text.literal("Wind Leaves: " + (cfg.windParticles ? "§aON" : "§cOFF")));
                }).dimensions(col1, y, 150, 18).build());
            this.addDrawableChild(new IntSlider(col2, y, 150, 18, "Leaf Rate", 0, 1000, cfg.particleRate, v -> cfg.particleRate = v));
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
                "1. Silk Blade (Sharp & Clean Tapered Grass)",
                "2. Banded Ribbon (4-Tone Stepped Silk)",
                "3. Wild Meadow (Tall & Flowing Field)"
            };
            for (int i = 0; i != types.length; i++) {
                final DenseGrassConfig.GrassType gt = types[i];
                String prefix = (cfg.grassType == gt) ? "§a[SELECTED] " : "§7";
                this.addDrawableChild(ButtonWidget.builder(Text.literal(prefix + labels[i]), b -> {
                    cfg.grassType = gt;
                    switchTab(3);
                }).dimensions(col1, y, 310, 20).build());
                y += 24;
            }
        } else if (activeTab == 4) {
            this.addDrawableChild(new IntSlider(col1, y, 310, 18, "Tip Color (0:Black - 250:Dark - 500:Green - 1000:White)", 0, 1000, cfg.tipColorTone, v -> cfg.tipColorTone = v));
            y += step;

            this.addDrawableChild(new IntSlider(col1, y, 150, 18, "Root Deep Shadow", 0, 1000, cfg.rootShadow, v -> cfg.rootShadow = v));
            this.addDrawableChild(new IntSlider(col2, y, 150, 18, "Blade Shadow Contrast", 0, 1000, cfg.bladeShadowContrast, v -> cfg.bladeShadowContrast = v));
            y += step;

            this.addDrawableChild(new IntSlider(col1, y, 150, 18, "Pure Green Vibrance", 0, 1000, cfg.greenVibrance, v -> cfg.greenVibrance = v));
            this.addDrawableChild(new IntSlider(col2, y, 150, 18, "Sunlit Wave Glow", 0, 1000, cfg.sunHighlight, v -> cfg.sunHighlight = v));
            y += step;

            this.addDrawableChild(new IntSlider(col1, y, 150, 18, "Warm Sun Tint", 0, 1000, cfg.warmTipTint, v -> cfg.warmTipTint = v));
            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Snow & Weather: " + (cfg.weatherEffects ? "§aON" : "§cOFF")),
                b -> {
                    cfg.weatherEffects = !cfg.weatherEffects;
                    b.setMessage(Text.literal("Snow & Weather: " + (cfg.weatherEffects ? "§aON" : "§cOFF")));
                }).dimensions(col2, y, 150, 18).build());
        }

        int preY = this.height - 44;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("§bUltra FPS (90+)"), b -> {
            cfg.applyPreset(0);
            cfg.save();
            switchTab(activeTab);
        }).dimensions(col1, preY, 100, 16).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("§aBalanced"), b -> {
            cfg.applyPreset(1);
            cfg.save();
            switchTab(activeTab);
        }).dimensions(col1 + 105, preY, 100, 16).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("§dLush Cinema"), b -> {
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
