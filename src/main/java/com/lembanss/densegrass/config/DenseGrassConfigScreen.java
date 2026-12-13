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
        super(Text.literal("DenseGrass Settings"));
        this.parent = parent;
        this.cfg = DenseGrassConfig.get();
    }

    @Override
    protected void init() {
        int col1 = this.width / 2 - 155;
        int col2 = this.width / 2 + 5;
        int y = 36;
        int step = 25;

        this.addDrawableChild(ButtonWidget.builder(
            Text.literal("Mod Enabled: " + (cfg.enabled ? "ON" : "OFF")),
            btn -> {
                cfg.enabled = !cfg.enabled;
                btn.setMessage(Text.literal("Mod Enabled: " + (cfg.enabled ? "ON" : "OFF")));
            }).dimensions(col1, y, 150, 20).build());

        this.addDrawableChild(new IntSlider(col2, y, 150, 20, "Render Chunks", 2, 12, cfg.renderChunks, v -> cfg.renderChunks = v));
        y += step;

        this.addDrawableChild(new IntSlider(col1, y, 150, 20, "Density", 4, 64, cfg.density, v -> cfg.density = v));
        this.addDrawableChild(new FloatSlider(col2, y, 150, 20, "Blade Height", 0.20f, 1.50f, cfg.bladeHeight, v -> cfg.bladeHeight = v));
        y += step;

        this.addDrawableChild(new FloatSlider(col1, y, 150, 20, "Blade Width", 0.02f, 0.15f, cfg.bladeWidth, v -> cfg.bladeWidth = v));
        this.addDrawableChild(new FloatSlider(col2, y, 150, 20, "Height Var %", 0.0f, 100.0f, cfg.heightVariation, v -> cfg.heightVariation = v));
        y += step;

        this.addDrawableChild(new FloatSlider(col1, y, 150, 20, "Wind Speed", 0.0f, 3.0f, cfg.windSpeed, v -> cfg.windSpeed = v));
        this.addDrawableChild(new FloatSlider(col2, y, 150, 20, "Wind Strength", 0.0f, 1.0f, cfg.windStrength, v -> cfg.windStrength = v));
        y += step;

        this.addDrawableChild(new FloatSlider(col1, y, 310, 20, "Golden Tip %", 0.0f, 100.0f, cfg.goldenTip, v -> cfg.goldenTip = v));

        this.addDrawableChild(ButtonWidget.builder(ScreenTexts.DONE, btn -> {
            cfg.save();
            if (this.client != null) {
                this.client.setScreen(this.parent);
            }
        }).dimensions(this.width / 2 - 100, this.height - 28, 200, 20).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 14, 0xFFFFFF);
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
            super(x, y, w, h, Text.empty(), (double) (current - min) / (max - min));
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
            super(x, y, w, h, Text.empty(), (double) (current - min) / (max - min));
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

