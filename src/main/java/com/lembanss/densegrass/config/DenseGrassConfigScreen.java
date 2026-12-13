package com.lembanss.densegrass.config;

import com.lembanss.densegrass.config.DenseGrassConfig.GrassStyle;
import com.lembanss.densegrass.config.DenseGrassConfig.MovementStyle;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import java.util.function.Consumer;

public class DenseGrassConfigScreen extends Screen {
    private final Screen parent;
    private int tab = 0;
    private static final String[] TABS = {"1. Style", "2. Color", "3. Physics", "4. Wind", "5. Custom"};

    public DenseGrassConfigScreen(Screen parent) {
        super(Text.literal("Dense Grass v2.0 — Clean Edition"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        DenseGrassConfig cfg = DenseGrassConfig.INSTANCE;
        int w = this.width, h = this.height;
        int tabW = Math.min(92, (w - 40) / 5);
        int startTabX = (w - (tabW * 5 + 16)) / 2;

        int i = 0;
        while (i != 5) {
            final int idx = i;
            ButtonWidget b = ButtonWidget.builder(Text.literal(TABS[i]), btn -> { this.tab = idx; this.clearAndInit(); })
                    .dimensions(startTabX + i * (tabW + 4), 28, tabW, 20).build();
            b.active = (this.tab != idx);
            this.addDrawableChild(b);
            i++;
        }

        int itemW = Math.min(280, w - 40);
        int x = (w - itemW) / 2;
        int y = 58, step = 24;

        if (tab == 0) {
            addToggle(x, y, itemW, "Enable Mod", cfg.enabled, v -> cfg.enabled = v);
            addCycle(x, y + step, itemW, "Grass Style", cfg.grassStyle.name(), () -> {
                GrassStyle[] vals = GrassStyle.values();
                cfg.grassStyle = vals[(cfg.grassStyle.ordinal() + 1) % vals.length];
            });
        } else if (tab == 1) {
            addSlider(x, y, itemW, "Brightness %", cfg.grassBrightnessPct, 0, 250, v -> cfg.grassBrightnessPct = v);
            addSlider(x, y + step, itemW, "Root Blend %", cfg.rootBlendPct, 50, 100, v -> cfg.rootBlendPct = v);
            addSlider(x, y + step * 2, itemW, "Tip Gradient %", cfg.tipGradientPct, 0, 150, v -> cfg.tipGradientPct = v);
            addSlider(x, y + step * 3, itemW, "Hue Jitter (Deg)", cfg.hueJitterDeg, 0, 60, v -> cfg.hueJitterDeg = v);
            addSlider(x, y + step * 4, itemW, "Sunlit Sheen %", cfg.sheenIntensityPct, 0, 200, v -> cfg.sheenIntensityPct = v);
            addToggle(x, y + step * 5, itemW, "Custom Tip Color", cfg.customTipColorEnabled, v -> cfg.customTipColorEnabled = v);
            addSlider(x, y + step * 6, itemW, "Tip Color Blend %", cfg.tipColorBlendPct, 0, 100, v -> cfg.tipColorBlendPct = v);
            addToggle(x, y + step * 7, itemW, "Snowy Frost Tips", cfg.snowyFrostTips, v -> cfg.snowyFrostTips = v);
        } else if (tab == 2) {
            addToggle(x, y, itemW, "Entity Physics", cfg.entityPhysics, v -> cfg.entityPhysics = v);
            addSlider(x, y + step, itemW, "Push Force %", cfg.pushForcePct, 10, 400, v -> cfg.pushForcePct = v);
            addSlider(x, y + step * 2, itemW, "Push Radius %", cfg.pushRadiusPct, 30, 300, v -> cfg.pushRadiusPct = v);
            addSlider(x, y + step * 3, itemW, "Flatten Depth %", cfg.flattenDepthPct, 10, 100, v -> cfg.flattenDepthPct = v);
            addSlider(x, y + step * 4, itemW, "Trail Recovery (Sec)", cfg.trailRecoverySec, 1, 20, v -> cfg.trailRecoverySec = v);
            addToggle(x, y + step * 5, itemW, "Grow on Dirt", cfg.growOnDirt, v -> cfg.growOnDirt = v);
        } else if (tab == 3) {
            addCycle(x, y, itemW, "Movement Style", cfg.movementStyle.name(), () -> {
                MovementStyle[] vals = MovementStyle.values();
                cfg.movementStyle = vals[(cfg.movementStyle.ordinal() + 1) % vals.length];
            });
            addSlider(x, y + step, itemW, "Wind Speed %", cfg.windSpeedPct, 0, 400, v -> cfg.windSpeedPct = v);
            addSlider(x, y + step * 2, itemW, "Wind Strength %", cfg.windStrengthPct, 0, 400, v -> cfg.windStrengthPct = v);
            addSlider(x, y + step * 3, itemW, "Wind Direction", cfg.windDirection, 0, 360, v -> cfg.windDirection = v);
            addSlider(x, y + step * 4, itemW, "Wave Scale %", cfg.waveScalePct, 20, 400, v -> cfg.waveScalePct = v);
            addToggle(x, y + step * 5, itemW, "Animate Distant Grass", cfg.animateDistantGrass, v -> cfg.animateDistantGrass = v);
            addToggle(x, y + step * 6, itemW, "Wind Particles", cfg.enableParticles, v -> cfg.enableParticles = v);
        } else {
            addSlider(x, y, itemW, "Grass Density", cfg.grassDensity, 4, 1000, v -> cfg.grassDensity = v);
            addSlider(x, y + step, itemW, "Grass Height %", cfg.grassHeightPct, 10, 1000, v -> cfg.grassHeightPct = v);
            addSlider(x, y + step * 2, itemW, "Height Variation %", cfg.heightVariationPct, 0, 1000, v -> cfg.heightVariationPct = v);
            addSlider(x, y + step * 3, itemW, "Grass Thickness %", cfg.grassThicknessPct, 10, 1000, v -> cfg.grassThicknessPct = v);
            addSlider(x, y + step * 4, itemW, "Spread Angle %", cfg.spreadAnglePct, 0, 1000, v -> cfg.spreadAnglePct = v);
            addSlider(x, y + step * 5, itemW, "Render Chunks", cfg.renderChunks, 1, 16, v -> cfg.renderChunks = v);
            addSlider(x, y + step * 6, itemW, "Distant Fade %", cfg.distantFadePct, 0, 100, v -> cfg.distantFadePct = v);
        }

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Save & Done"), b -> { DenseGrassConfig.save(); this.close(); })
                .dimensions((w - 160) / 2, h - 28, 160, 20).build());
    }

    private void addToggle(int x, int y, int w, String label, boolean val, Consumer<Boolean> setter) {
        this.addDrawableChild(ButtonWidget.builder(Text.literal(label + ": " + (val ? "ON" : "OFF")), b -> {
            setter.accept(!val); this.clearAndInit();
        }).dimensions(x, y, w, 20).build());
    }

    private void addCycle(int x, int y, int w, String label, String val, Runnable next) {
        this.addDrawableChild(ButtonWidget.builder(Text.literal(label + ": " + val), b -> {
            next.run(); this.clearAndInit();
        }).dimensions(x, y, w, 20).build());
    }

    private void addSlider(int x, int y, int w, String label, int val, int min, int max, Consumer<Integer> setter) {
        double norm = MathHelper.clamp((double) (val - min) / (max - min), 0.0, 1.0);
        this.addDrawableChild(new SliderWidget(x, y, w, 20, Text.literal(label + ": " + val), norm) {
            @Override protected void updateMessage() {
                int cur = min + (int) Math.round(this.value * (max - min));
                setMessage(Text.literal(label + ": " + cur));
            }
            @Override protected void applyValue() {
                setter.accept(min + (int) Math.round(this.value * (max - min)));
            }
        });
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        this.renderBackground(ctx, mouseX, mouseY, delta);
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 10, 0x88FF88);
    }

    @Override
    public void close() {
        if (this.client != null) this.client.setScreen(this.parent);
    }
}
