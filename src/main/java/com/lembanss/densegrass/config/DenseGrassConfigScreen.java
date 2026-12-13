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

    public DenseGrassConfigScreen(Screen parent) {
        super(Text.literal("DenseGrass Ultimate Settings"));
        this.parent = parent;
        this.cfg = DenseGrassConfig.get();
    }

    @Override
    protected void init() {
        int col1 = this.width / 2 - 155;
        int col2 = this.width / 2 + 5;
        int y = 24;
        int step = 21;

        this.addDrawableChild(ButtonWidget.builder(
            Text.literal("Mod: " + (cfg.enabled ? "ON" : "OFF")),
            btn -> {
                cfg.enabled = !cfg.enabled;
                btn.setMessage(Text.literal("Mod: " + (cfg.enabled ? "ON" : "OFF")));
            }).dimensions(col1, y, 150, 18).build());

        this.addDrawableChild(ButtonWidget.builder(
            Text.literal("Style: " + cfg.grassStyle.name()),
            btn -> {
                DenseGrassConfig.GrassStyle[] styles = DenseGrassConfig.GrassStyle.values();
                cfg.grassStyle = styles[(cfg.grassStyle.ordinal() + 1) % styles.length];
                btn.setMessage(Text.literal("Style: " + cfg.grassStyle.name()));
            }).dimensions(col2, y, 150, 18).build());
        y += step;

        this.addDrawableChild(new IntSlider(col1, y, 150, 18, "Render Chunks", 2, 12, cfg.renderChunks, v -> cfg.renderChunks = v));
        this.addDrawableChild(new IntSlider(col2, y, 150, 18, "Density", 6, 64, cfg.density, v -> cfg.density = v));
        y += step;

        this.addDrawableChild(new FloatSlider(col1, y, 150, 18, "Blade Height", 0.20f, 1.40f, cfg.bladeHeight, v -> cfg.bladeHeight = v));
        this.addDrawableChild(new FloatSlider(col2, y, 150, 18, "Blade Width", 0.03f, 0.22f, cfg.bladeWidth, v -> cfg.bladeWidth = v));
        y += step;

        this.addDrawableChild(new FloatSlider(col1, y, 150, 18, "Height Var %", 0.0f, 100.0f, cfg.heightVariation, v -> cfg.heightVariation = v));
        this.addDrawableChild(new FloatSlider(col2, y, 150, 18, "Patch Scale", 0.05f, 0.50f, cfg.clumpScale, v -> cfg.clumpScale = v));
        y += step;

        this.addDrawableChild(new FloatSlider(col1, y, 150, 18, "Patch Strength %", 0.0f, 100.0f, cfg.clumpStrength, v -> cfg.clumpStrength = v));
        this.addDrawableChild(new FloatSlider(col2, y, 150, 18, "Random Lean %", 0.0f, 100.0f, cfg.randomLean, v -> cfg.randomLean = v));
        y += step;

        this.addDrawableChild(new FloatSlider(col1, y, 150, 18, "Root Shadow %", 0.0f, 60.0f, cfg.rootShadow, v -> cfg.rootShadow = v));
        this.addDrawableChild(new FloatSlider(col2, y, 150, 18, "Golden Tip %", 0.0f, 100.0f, cfg.goldenTip, v -> cfg.goldenTip = v));
        y += step;

        this.addDrawableChild(new FloatSlider(col1, y, 150, 18, "Vibrancy %", 0.0f, 60.0f, cfg.vibrancy, v -> cfg.vibrancy = v));
        this.addDrawableChild(new FloatSlider(col2, y, 150, 18, "Wind Speed", 0.0f, 3.0f, cfg.windSpeed, v -> cfg.windSpeed = v));
        y += step;

        this.addDrawableChild(new FloatSlider(col1, y, 150, 18, "Wind Strength", 0.0f, 1.0f, cfg.windStrength, v -> cfg.windStrength = v));
        this.addDrawableChild(new FloatSlider(col2, y, 150, 18, "Entity Push %", 0.0f, 150.0f, cfg.entityPush, v -> cfg.entityPush = v));

        int btnY = this.height - 22;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Reset Defaults"), btn -> {
            cfg.resetDefaults();
            cfg.save();
            if (this.client != null) {
                this.client.setScreen(new DenseGrassConfigScreen(this.parent));
            }
        }).dimensions(col1, btnY, 150, 18).build());

        this.addDrawableChild(ButtonWidget.builder(ScreenTexts.DONE, btn -> {
            cfg.save();
            if (this.client != null) {
                this.client.setScreen(this.parent);
            }
        }).dimensions(col2, btnY, 150, 18).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 8, 0x55FF55);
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

