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
