package com.lembanss.densegrass.config;

import com.lembanss.densegrass.DenseGrassClient;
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
        int col1 = this.width / 2 - 158;
        int col2 = this.width / 2 + 4;
        int tabW = 102;
        String[] tabs = {"Grass Control", "Color Grass", "Game Physics"};

        for (int t = 0; t != 3; t++) {
            final int idx = t;
            ButtonWidget tabBtn = ButtonWidget.builder(Text.literal(tabs[t]), b -> switchTab(idx))
                .dimensions(col1 + t * (tabW + 5), 22, tabW, 18).build();
            tabBtn.active = (activeTab != idx);
            this.addDrawableChild(tabBtn);
        }
        int y = 46;
        int step = 22;

        if (activeTab == 0) {
            this.addDrawableChild(new IntSlider(col1, y, 154, 18, "Density", "", 8, 220, cfg.strandsPerBlock, v -> cfg.strandsPerBlock = v));
            this.addDrawableChild(new FloatSlider(col2, y, 154, 18, "Height", "", 0.25f, 3.00f, cfg.strandHeight, v -> cfg.strandHeight = v));
            y += step;

            this.addDrawableChild(new FloatSlider(col1, y, 154, 18, "Thickness", "x", 0.35f, 3.00f, cfg.strandWidth, v -> cfg.strandWidth = v));
            this.addDrawableChild(new FloatSlider(col2, y, 154, 18, "Height Var", "x", 1.00f, 100.0f, cfg.heightVariance, v -> cfg.heightVariance = v));
            y += step;

            this.addDrawableChild(new FloatSlider(col1, y, 154, 18, "Sparsity", "", 0.00f, 0.70f, cfg.meadowSparsity, v -> cfg.meadowSparsity = v));
            this.addDrawableChild(new IntSlider(col2, y, 154, 18, "Distance", "m", 16, 96, cfg.viewRadiusBlocks, v -> cfg.viewRadiusBlocks = v));
            y += step;

            this.addDrawableChild(ButtonWidget.builder(Text.literal("Style: " + getStyleLabel()), b -> {
                DenseGrassConfig.GrassStyle[] vals = DenseGrassConfig.GrassStyle.values();
                cfg.grassStyle = vals[(cfg.grassStyle.ordinal() + 1) % vals.length];
                DenseGrassClient.markDirty();
                b.setMessage(Text.literal("Style: " + getStyleLabel()));
            }).dimensions(col1, y, 154, 18).build());

            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Vanilla: " + (cfg.replaceVanillaGrass ? "Hidden" : "Visible")),
                b -> {
                    cfg.replaceVanillaGrass = !cfg.replaceVanillaGrass;
                    DenseGrassClient.markDirty();
                    b.setMessage(Text.literal("Vanilla: " + (cfg.replaceVanillaGrass ? "Hidden" : "Visible")));
                }).dimensions(col2, y, 154, 18).build());
            y += step;

            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Mod: " + (cfg.enabled ? "ON" : "OFF")),
                b -> {
                    cfg.enabled = !cfg.enabled;
                    DenseGrassClient.markDirty();
                    b.setMessage(Text.literal("Mod: " + (cfg.enabled ? "ON" : "OFF")));
                }).dimensions(col1, y, 316, 18).build());
        } else if (activeTab == 1) {
            this.addDrawableChild(new FloatSlider(col1, y, 154, 18, "Tip Reach", "%", 0.00f, 0.70f, cfg.tipColorReach, v -> cfg.tipColorReach = v));
            this.addDrawableChild(new FloatSlider(col2, y, 154, 18, "Brightness", "x", 0.50f, 1.80f, cfg.fieldBrightness, v -> cfg.fieldBrightness = v));
            y += step;

            this.addDrawableChild(new FloatSlider(col1, y, 154, 18, "Tip Light", "x", 0.70f, 2.00f, cfg.tipBrightness, v -> cfg.tipBrightness = v));
            this.addDrawableChild(new IntSlider(col2, y, 154, 18, "Hue Shift", " deg", 0, 35, cfg.hueShiftDeg, v -> cfg.hueShiftDeg = v));
            y += step;

            this.addDrawableChild(new FloatSlider(col1, y, 154, 18, "Blend Curve", "", 0.30f, 3.00f, cfg.gradientCurve, v -> cfg.gradientCurve = v));
            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Biome Tint: " + (cfg.biomeColorSync ? "ON" : "OFF")),
                b -> {
                    cfg.biomeColorSync = !cfg.biomeColorSync;
                    DenseGrassClient.markDirty();
                    b.setMessage(Text.literal("Biome Tint: " + (cfg.biomeColorSync ? "ON" : "OFF")));
                }).dimensions(col2, y, 154, 18).build());
            y += step;

            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Shadow Sync: " + (cfg.shaderShadowSync ? "ON" : "OFF")),
                b -> {
                    cfg.shaderShadowSync = !cfg.shaderShadowSync;
                    DenseGrassClient.markDirty();
                    b.setMessage(Text.literal("Shadow Sync: " + (cfg.shaderShadowSync ? "ON" : "OFF")));
                }).dimensions(col1, y, 316, 18).build());
        }
        else if (activeTab == 2) {
            this.addDrawableChild(ButtonWidget.builder(Text.literal("Wave: " + getWaveLabel()), b -> {
                DenseGrassConfig.WavePattern[] vals = DenseGrassConfig.WavePattern.values();
                cfg.wavePattern = vals[(cfg.wavePattern.ordinal() + 1) % vals.length];
                b.setMessage(Text.literal("Wave: " + getWaveLabel()));
            }).dimensions(col1, y, 154, 18).build());

            this.addDrawableChild(new FloatSlider(col2, y, 154, 18, "Wave Force", "", 0.00f, 1.80f, cfg.rippleStrength, v -> cfg.rippleStrength = v));
            y += step;

            this.addDrawableChild(new FloatSlider(col1, y, 154, 18, "Wave Speed", "x", 0.10f, 3.00f, cfg.rippleSpeed, v -> cfg.rippleSpeed = v));
            this.addDrawableChild(new FloatSlider(col2, y, 154, 18, "Tip Flutter", "", 0.00f, 1.20f, cfg.tipFlutter, v -> cfg.tipFlutter = v));
            y += step;

            this.addDrawableChild(new FloatSlider(col1, y, 154, 18, "Wind Sheen", "", 0.00f, 1.00f, cfg.windSheen, v -> cfg.windSheen = v));
            this.addDrawableChild(new FloatSlider(col2, y, 154, 18, "Step Force", "", 0.00f, 2.50f, cfg.trampleForce, v -> cfg.trampleForce = v));
            y += step;

            this.addDrawableChild(new FloatSlider(col1, y, 154, 18, "Path Width", "m", 0.25f, 1.10f, cfg.pathWidth, v -> cfg.pathWidth = v));
            this.addDrawableChild(new FloatSlider(col2, y, 154, 18, "Recovery", "s", 0.50f, 12.0f, cfg.pathRecoverySec, v -> cfg.pathRecoverySec = v));
            y += step;

            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Footpath: " + (cfg.carvedFootpath ? "ON" : "OFF")),
                b -> {
                    cfg.carvedFootpath = !cfg.carvedFootpath;
                    b.setMessage(Text.literal("Footpath: " + (cfg.carvedFootpath ? "ON" : "OFF")));
                }).dimensions(col1, y, 154, 18).build());

            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Anti-Clipping: " + (cfg.antiClipping ? "ON" : "OFF")),
                b -> {
                    cfg.antiClipping = !cfg.antiClipping;
                    b.setMessage(Text.literal("Anti-Clipping: " + (cfg.antiClipping ? "ON" : "OFF")));
                }).dimensions(col2, y, 154, 18).build());
        }

        int preY = this.height - 44;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Performance"), b -> {
            cfg.applyPreset(0); cfg.save(); DenseGrassClient.markDirty(); switchTab(activeTab);
        }).dimensions(col1, preY, 102, 16).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Balanced"), b -> {
            cfg.applyPreset(1); cfg.save(); DenseGrassClient.markDirty(); switchTab(activeTab);
        }).dimensions(col1 + 107, preY, 102, 16).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Ultra Lush"), b -> {
            cfg.applyPreset(2); cfg.save(); DenseGrassClient.markDirty(); switchTab(activeTab);
        }).dimensions(col1 + 214, preY, 102, 16).build());
        int btnY = this.height - 24;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Reset"), b -> {
            cfg.resetDefaults(); cfg.save(); DenseGrassClient.markDirty(); switchTab(activeTab);
        }).dimensions(col1, btnY, 154, 18).build());

        this.addDrawableChild(ButtonWidget.builder(ScreenTexts.DONE, b -> {
            DenseGrassClient.markDirty(); cfg.save();
            if (this.client != null) this.client.setScreen(this.parent);
        }).dimensions(col2, btnY, 154, 18).build());
    }

    private String getStyleLabel() {
        if (cfg.grassStyle == DenseGrassConfig.GrassStyle.BANDED_RIBBON) return "Banded Ribbon";
        if (cfg.grassStyle == DenseGrassConfig.GrassStyle.WILD_MEADOW) return "Wild Meadow";
        return "Silk Tapered";
    }

    private String getWaveLabel() {
        if (cfg.wavePattern == DenseGrassConfig.WavePattern.SWIRLING_FIELD) return "Swirling Field";
        if (cfg.wavePattern == DenseGrassConfig.WavePattern.ROLLING_GUSTS) return "Rolling Gusts";
        return "Breathing Ripples";
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context, mouseX, mouseY, delta);
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 8, 0xFFFFFF);
    }

    @Override
    public void close() {
        DenseGrassClient.markDirty(); cfg.save();
        if (this.client != null) this.client.setScreen(this.parent);
    }

    private static class IntSlider extends SliderWidget {
        private final String label, suffix;
        private final int min, max;
        private final java.util.function.IntConsumer onChange;

        IntSlider(int x, int y, int w, int h, String label, String suffix, int min, int max, int current, java.util.function.IntConsumer onChange) {
            super(x, y, w, h, Text.empty(), Math.max(0.0, Math.min(1.0, (double) (current - min) / (max - min))));
            this.label = label; this.suffix = suffix; this.min = min; this.max = max; this.onChange = onChange;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(Text.literal(label + ": " + Math.round(min + this.value * (max - min)) + suffix));
        }

        @Override
        protected void applyValue() {
            onChange.accept((int) Math.round(min + this.value * (max - min)));
            DenseGrassClient.markDirty();
        }
    }

    private static class FloatSlider extends SliderWidget {
        private final String label, suffix;
        private final float min, max;
        private final java.util.function.Consumer<Float> onChange;

        FloatSlider(int x, int y, int w, int h, String label, String suffix, float min, float max, float current, java.util.function.Consumer<Float> onChange) {
            super(x, y, w, h, Text.empty(), Math.max(0.0, Math.min(1.0, (double) (current - min) / (max - min))));
            this.label = label; this.suffix = suffix; this.min = min; this.max = max; this.onChange = onChange;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            float val = (float) (min + this.value * (max - min));
            if ("%".equals(suffix)) {
                setMessage(Text.literal(String.format(Locale.ROOT, "%s: %d%%", label, Math.round(val * 100.0f))));
            } else {
                setMessage(Text.literal(String.format(Locale.ROOT, "%s: %.2f%s", label, val, suffix)));
            }
        }

        @Override
        protected void applyValue() {
            onChange.accept((float) (min + this.value * (max - min)));
            DenseGrassClient.markDirty();
        }
    }
}
