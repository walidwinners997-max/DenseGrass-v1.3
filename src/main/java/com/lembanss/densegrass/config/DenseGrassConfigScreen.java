package com.lembanss.densegrass.config;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;

public class DenseGrassConfigScreen extends Screen {
    private final Screen parent;
    private int page = 0;

    public DenseGrassConfigScreen(Screen parent) {
        super(Text.literal("DenseGrass Settings"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        this.clearChildren();
        DenseGrassConfig cfg = DenseGrassConfig.INSTANCE;

        int midX = this.width / 2;
        int tabW = 96;
        int gap = 6;
        int startTabX = midX - (tabW + gap);

        this.addDrawableChild(ButtonWidget.builder(
                Text.literal(page == 0 ? "[Style & Tips]" : "Style & Tips"),
                btn -> {
                    page = 0;
                    this.init(this.client, this.width, this.height);
                }
        ).dimensions(startTabX, 24, tabW, 20).build());

        this.addDrawableChild(ButtonWidget.builder(
                Text.literal(page == 1 ? "[Wind & Physics]" : "Wind & Physics"),
                btn -> {
                    page = 1;
                    this.init(this.client, this.width, this.height);
                }
        ).dimensions(startTabX + tabW + gap, 24, tabW, 20).build());

        this.addDrawableChild(ButtonWidget.builder(
                Text.literal(page == 2 ? "[Density & View]" : "Density & View"),
                btn -> {
                    page = 2;
                    this.init(this.client, this.width, this.height);
                }
        ).dimensions(startTabX + (tabW + gap) * 2, 24, tabW, 20).build());

        int leftX = midX - 154;
        int rightX = midX + 4;
        int btnW = 150;
        int rowY = 52;
        int rowStep = 26;

        if (page == 0) {
            this.addDrawableChild(ButtonWidget.builder(
                    Text.literal("Mod Enabled: " + (cfg.enabled ? "ON" : "OFF")),
                    btn -> {
                        cfg.enabled = !cfg.enabled;
                        btn.setMessage(Text.literal("Mod Enabled: " + (cfg.enabled ? "ON" : "OFF")));
                        DenseGrassConfig.save();
                    }
            ).dimensions(leftX, rowY, btnW, 20).build());

            this.addDrawableChild(ButtonWidget.builder(
                    Text.literal("Grass Style: " + cfg.grassStyle.name()),
                    btn -> {
                        DenseGrassConfig.GrassStyle[] vals = DenseGrassConfig.GrassStyle.values();
                        cfg.grassStyle = vals[(cfg.grassStyle.ordinal() + 1) % vals.length];
                        btn.setMessage(Text.literal("Grass Style: " + cfg.grassStyle.name()));
                        DenseGrassConfig.save();
                    }
            ).dimensions(rightX, rowY, btnW, 20).build());

            rowY += rowStep;
            this.addDrawableChild(ButtonWidget.builder(
                    Text.literal("Tip Accent: " + cfg.tipAccent.name()),
                    btn -> {
                        DenseGrassConfig.TipAccent[] vals = DenseGrassConfig.TipAccent.values();
                        cfg.tipAccent = vals[(cfg.tipAccent.ordinal() + 1) % vals.length];
                        cfg.customTipColorEnabled = (cfg.tipAccent == DenseGrassConfig.TipAccent.CUSTOM);
                        if (cfg.tipAccent == DenseGrassConfig.TipAccent.GOLDEN) {
                            cfg.customTipColor = 0xF5D05A;
                        } else if (cfg.tipAccent == DenseGrassConfig.TipAccent.SILVER) {
                            cfg.customTipColor = 0xDCE6F2;
                        }
                        btn.setMessage(Text.literal("Tip Accent: " + cfg.tipAccent.name()));
                        DenseGrassConfig.save();
                    }
            ).dimensions(leftX, rowY, btnW, 20).build());

            this.addDrawableChild(ButtonWidget.builder(
                    Text.literal("Snowy Frost Tips: " + (cfg.snowyFrostTips ? "ON" : "OFF")),
                    btn -> {
                        cfg.snowyFrostTips = !cfg.snowyFrostTips;
                        btn.setMessage(Text.literal("Snowy Frost Tips: " + (cfg.snowyFrostTips ? "ON" : "OFF")));
                        DenseGrassConfig.save();
                    }
            ).dimensions(rightX, rowY, btnW, 20).build());

            rowY += rowStep;
            this.addDrawableChild(new IntSlider(leftX, rowY, btnW, 20, "Root Blend", cfg.rootBlendPct, 0, 125, "%", v -> cfg.rootBlendPct = v));
            this.addDrawableChild(new IntSlider(rightX, rowY, btnW, 20, "Brightness", cfg.grassBrightnessPct, 50, 150, "%", v -> cfg.grassBrightnessPct = v));

            rowY += rowStep;
            this.addDrawableChild(new IntSlider(leftX, rowY, btnW, 20, "Tip Gradient", cfg.tipGradientPct, 0, 150, "%", v -> cfg.tipGradientPct = v));
            this.addDrawableChild(new IntSlider(rightX, rowY, btnW, 20, "Tip Blend", cfg.tipColorBlendPct, 0, 100, "%", v -> cfg.tipColorBlendPct = v));

            rowY += rowStep;
            this.addDrawableChild(new IntSlider(leftX, rowY, btnW, 20, "Sheen", cfg.sheenIntensityPct, 0, 100, "%", v -> cfg.sheenIntensityPct = v));
            this.addDrawableChild(new IntSlider(rightX, rowY, btnW, 20, "Hue Jitter", cfg.hueJitterDeg, 0, 45, " deg", v -> cfg.hueJitterDeg = v));
        }

        if (page == 1) {
            this.addDrawableChild(ButtonWidget.builder(
                    Text.literal("Entity Physics: " + (cfg.entityPhysics ? "ON" : "OFF")),
                    btn -> {
                        cfg.entityPhysics = !cfg.entityPhysics;
                        btn.setMessage(Text.literal("Entity Physics: " + (cfg.entityPhysics ? "ON" : "OFF")));
                        DenseGrassConfig.save();
                    }
            ).dimensions(leftX, rowY, btnW, 20).build());

            this.addDrawableChild(ButtonWidget.builder(
                    Text.literal("Movement: " + cfg.movementStyle.name()),
                    btn -> {
                        DenseGrassConfig.MovementStyle[] vals = DenseGrassConfig.MovementStyle.values();
                        cfg.movementStyle = vals[(cfg.movementStyle.ordinal() + 1) % vals.length];
                        btn.setMessage(Text.literal("Movement: " + cfg.movementStyle.name()));
                        DenseGrassConfig.save();
                    }
            ).dimensions(rightX, rowY, btnW, 20).build());

            rowY += rowStep;
            this.addDrawableChild(new IntSlider(leftX, rowY, btnW, 20, "Wind Speed", cfg.windSpeedPct, 0, 250, "%", v -> cfg.windSpeedPct = v));
            this.addDrawableChild(new IntSlider(rightX, rowY, btnW, 20, "Wind Strength", cfg.windStrengthPct, 0, 250, "%", v -> cfg.windStrengthPct = v));

            rowY += rowStep;
            this.addDrawableChild(new IntSlider(leftX, rowY, btnW, 20, "Wind Direction", cfg.windDirection, 0, 360, " deg", v -> cfg.windDirection = v));
            this.addDrawableChild(new IntSlider(rightX, rowY, btnW, 20, "Wave Scale", cfg.waveScalePct, 25, 250, "%", v -> cfg.waveScalePct = v));

            rowY += rowStep;
            this.addDrawableChild(new IntSlider(leftX, rowY, btnW, 20, "Push Force", cfg.pushForcePct, 0, 250, "%", v -> cfg.pushForcePct = v));
            this.addDrawableChild(new IntSlider(rightX, rowY, btnW, 20, "Push Radius", cfg.pushRadiusPct, 25, 250, "%", v -> cfg.pushRadiusPct = v));

            rowY += rowStep;
            this.addDrawableChild(new IntSlider(leftX, rowY, btnW, 20, "Flatten Depth", cfg.flattenDepthPct, 0, 150, "%", v -> cfg.flattenDepthPct = v));
            this.addDrawableChild(new IntSlider(rightX, rowY, btnW, 20, "Trail Recovery", cfg.trailRecoverySec, 4, 60, "s", v -> cfg.trailRecoverySec = v));

            rowY += rowStep;
            this.addDrawableChild(ButtonWidget.builder(
                    Text.literal("Wind Particles: " + (cfg.enableParticles ? "ON" : "OFF")),
                    btn -> {
                        cfg.enableParticles = !cfg.enableParticles;
                        btn.setMessage(Text.literal("Wind Particles: " + (cfg.enableParticles ? "ON" : "OFF")));
                        DenseGrassConfig.save();
                    }
            ).dimensions(leftX, rowY, btnW, 20).build());

            this.addDrawableChild(ButtonWidget.builder(
                    Text.literal("Animate Distant: " + (cfg.animateDistantGrass ? "ON" : "OFF")),
                    btn -> {
                        cfg.animateDistantGrass = !cfg.animateDistantGrass;
                        btn.setMessage(Text.literal("Animate Distant: " + (cfg.animateDistantGrass ? "ON" : "OFF")));
                        DenseGrassConfig.save();
                    }
            ).dimensions(rightX, rowY, btnW, 20).build());
        }

        if (page == 2) {
            this.addDrawableChild(new IntSlider(leftX, rowY, btnW, 20, "Grass Density", cfg.grassDensity, 1, 128, "", v -> cfg.grassDensity = v));
            this.addDrawableChild(new IntSlider(rightX, rowY, btnW, 20, "Render Chunks", cfg.renderChunks, 1, 16, " ch", v -> cfg.renderChunks = v));

            rowY += rowStep;
            this.addDrawableChild(new IntSlider(leftX, rowY, btnW, 20, "Grass Height", cfg.grassHeightPct, 25, 250, "%", v -> cfg.grassHeightPct = v));
            this.addDrawableChild(new IntSlider(rightX, rowY, btnW, 20, "Grass Thickness", cfg.grassThicknessPct, 25, 250, "%", v -> cfg.grassThicknessPct = v));

            rowY += rowStep;
            this.addDrawableChild(new IntSlider(leftX, rowY, btnW, 20, "Height Variation", cfg.heightVariationPct, 0, 100, "%", v -> cfg.heightVariationPct = v));
            this.addDrawableChild(new IntSlider(rightX, rowY, btnW, 20, "Spread Angle", cfg.spreadAnglePct, 0, 100, "%", v -> cfg.spreadAnglePct = v));

            rowY += rowStep;
            this.addDrawableChild(new IntSlider(leftX, rowY, btnW, 20, "Distant Fade", cfg.distantFadePct, 0, 100, "%", v -> cfg.distantFadePct = v));
            this.addDrawableChild(ButtonWidget.builder(
                    Text.literal("Grow On Dirt: " + (cfg.growOnDirt ? "ON" : "OFF")),
                    btn -> {
                        cfg.growOnDirt = !cfg.growOnDirt;
                        btn.setMessage(Text.literal("Grow On Dirt: " + (cfg.growOnDirt ? "ON" : "OFF")));
                        DenseGrassConfig.save();
                    }
            ).dimensions(rightX, rowY, btnW, 20).build());
        }

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Done"), btn -> {
            DenseGrassConfig.save();
            this.client.setScreen(parent);
        }).dimensions(midX - 100, this.height - 28, 200, 20).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 10, 0xFFFFFF);
    }

    @Override
    public void close() {
        DenseGrassConfig.save();
        this.client.setScreen(parent);
    }

    @FunctionalInterface
    private interface IntConsumerSetter {
        void accept(int value);
    }

    private static final class IntSlider extends SliderWidget {
        private final String label;
        private final int min;
        private final int max;
        private final String suffix;
        private final IntConsumerSetter setter;
        private int current;

        IntSlider(int x, int y, int width, int height, String label, int current, int min, int max, String suffix, IntConsumerSetter setter) {
            super(x, y, width, height, Text.empty(), normalize(current, min, max));
            this.label = label;
            this.min = min;
            this.max = max;
            this.suffix = suffix;
            this.setter = setter;
            this.current = clampInt(current, min, max);
            updateMessage();
        }

        private static int clampInt(int v, int min, int max) {
            int out = v;
            if (min > out) out = min;
            if (out > max) out = max;
            return out;
        }

        private static double normalize(int v, int min, int max) {
            if (max == min) return 0.0;
            int clamped = clampInt(v, min, max);
            return (double) (clamped - min) / (double) (max - min);
        }

        @Override
        protected void updateMessage() {
            this.setMessage(Text.literal(label + ": " + current + suffix));
        }

        @Override
        protected void applyValue() {
            current = clampInt(min + (int) Math.round(this.value * (max - min)), min, max);
            setter.accept(current);
            updateMessage();
            DenseGrassConfig.save();
        }
    }
}
