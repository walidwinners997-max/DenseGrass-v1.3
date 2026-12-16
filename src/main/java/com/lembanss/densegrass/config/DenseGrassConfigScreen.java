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
        super(Text.literal("DenseGrass Settings"));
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
        int col1 = this.width / 2 - 155;
        int col2 = this.width / 2 + 5;
        int tabW = 100;
        String[] tabs = {"Grass Control", "Color Grass", "Game Physics"};

        for (int t = 0; t != 3; t++) {
            final int idx = t;
            ButtonWidget tabBtn = ButtonWidget.builder(Text.literal(tabs[t]), b -> switchTab(idx))
                .dimensions(col1 + t * (tabW + 5), 26, tabW, 20).build();
            tabBtn.active = (activeTab != idx);
            this.addDrawableChild(tabBtn);
        }
        int y = 56;
        int step = 24;

        if (activeTab == 0) {
            this.addDrawableChild(new IntSlider(col1, y, 150, 20, "Density", "", 8, 160, cfg.strandsPerBlock, v -> cfg.strandsPerBlock = v));
            this.addDrawableChild(new FloatSlider(col2, y, 150, 20, "Height", "", 0.30f, 2.20f, cfg.strandHeight, v -> cfg.strandHeight = v));
            y += step;

            this.addDrawableChild(new FloatSlider(col1, y, 150, 20, "Thickness", "x", 0.40f, 2.50f, cfg.strandWidth, v -> cfg.strandWidth = v));
            this.addDrawableChild(new FloatSlider(col2, y, 150, 20, "Height Var", "x", 1.00f, 3.50f, cfg.heightVariance, v -> cfg.heightVariance = v));
            y += step;

            this.addDrawableChild(new IntSlider(col1, y, 150, 20, "Distance", "m", 16, 96, cfg.viewRadiusBlocks, v -> cfg.viewRadiusBlocks = v));
            this.addDrawableChild(ButtonWidget.builder(Text.literal("Style: " + getStyleLabel()), b -> {
                DenseGrassConfig.GrassStyle[] vals = DenseGrassConfig.GrassStyle.values();
                cfg.grassStyle = vals[(cfg.grassStyle.ordinal() + 1) % vals.length];
                DenseGrassClient.markDirty();
                b.setMessage(Text.literal("Style: " + getStyleLabel()));
            }).dimensions(col2, y, 150, 20).build());
            y += step;

            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Vanilla Grass: " + (cfg.replaceVanillaGrass ? "Hidden" : "Visible")),
                b -> {
                    cfg.replaceVanillaGrass = !cfg.replaceVanillaGrass;
                    DenseGrassClient.markDirty();
                    b.setMessage(Text.literal("Vanilla Grass: " + (cfg.replaceVanillaGrass ? "Hidden" : "Visible")));
                }).dimensions(col1, y, 150, 20).build());

            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Mod: " + (cfg.enabled ? "ON" : "OFF")),
                b -> {
                    cfg.enabled = !cfg.enabled;
                    DenseGrassClient.markDirty();
                    b.setMessage(Text.literal("Mod: " + (cfg.enabled ? "ON" : "OFF")));
                }).dimensions(col2, y, 150, 20).build());
        } else if (activeTab == 1) {
            this.addDrawableChild(new FloatSlider(col1, y, 150, 20, "Tip Reach", "%", 0.00f, 0.70f, cfg.tipColorReach, v -> cfg.tipColorReach = v));
            this.addDrawableChild(new FloatSlider(col2, y, 150, 20, "Tip Light", "x", 0.70f, 1.60f, cfg.tipBrightness, v -> cfg.tipBrightness = v));
            y += step;

            this.addDrawableChild(new IntSlider(col1, y, 150, 20, "Hue Shift", " deg", 0, 25, cfg.hueShiftDeg, v -> cfg.hueShiftDeg = v));
            this.addDrawableChild(new FloatSlider(col2, y, 150, 20, "Blend Curve", "", 0.40f, 2.50f, cfg.gradientCurve, v -> cfg.gradientCurve = v));
        } else if (activeTab == 2) {
            this.addDrawableChild(new FloatSlider(col1, y, 150, 20, "Ripple Force", "", 0.00f, 1.50f, cfg.rippleStrength, v -> cfg.rippleStrength = v));
            this.addDrawableChild(new FloatSlider(col2, y, 150, 20, "Ripple Speed", "x", 0.10f, 2.50f, cfg.rippleSpeed, v -> cfg.rippleSpeed = v));
            y += step;

            this.addDrawableChild(new FloatSlider(col1, y, 150, 20, "Tip Flutter", "", 0.00f, 1.00f, cfg.tipFlutter, v -> cfg.tipFlutter = v));
            this.addDrawableChild(new FloatSlider(col2, y, 150, 20, "Path Recovery", "s", 0.50f, 10.0f, cfg.pathRecoverySec, v -> cfg.pathRecoverySec = v));
            y += step;

            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Carved Path: " + (cfg.carvedFootpath ? "ON" : "OFF")),
                b -> {
                    cfg.carvedFootpath = !cfg.carvedFootpath;
                    b.setMessage(Text.literal("Carved Path: " + (cfg.carvedFootpath ? "ON" : "OFF")));
                }).dimensions(col1, y, 150, 20).build());

            this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Anti-Clipping: " + (cfg.antiClipping ? "ON" : "OFF")),
                b -> {
                    cfg.antiClipping = !cfg.antiClipping;
                    b.setMessage(Text.literal("Anti-Clipping: " + (cfg.antiClipping ? "ON" : "OFF")));
                }).dimensions(col2, y, 150, 20).build());
        }
        int btnY = this.height - 28;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Reset"), b -> {
            cfg.resetDefaults();
            cfg.save();
            DenseGrassClient.markDirty();
            switchTab(activeTab);
        }).dimensions(col1, btnY, 150, 20).build());

        this.addDrawableChild(ButtonWidget.builder(ScreenTexts.DONE, b -> {
            DenseGrassClient.markDirty();
            cfg.save();
            if (this.client != null) this.client.setScreen(this.parent);
        }).dimensions(col2, btnY, 150, 20).build());
    }

    private String getStyleLabel() {
        return cfg.grassStyle == DenseGrassConfig.GrassStyle.CLASSIC_RIBBON ? "Classic Ribbon" : "Silk Arc";
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context, mouseX, mouseY, delta);
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 10, 0xFFFFFF);
    }

    @Override
    public void close() {
        DenseGrassClient.markDirty();
        cfg.save();
        if (this.client != null) this.client.setScreen(this.parent);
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
