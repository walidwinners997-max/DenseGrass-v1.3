package com.lembanss.densegrass.config;

import com.lembanss.densegrass.config.DenseGrassConfig.GrassStyle;
import com.lembanss.densegrass.config.DenseGrassConfig.MovementStyle;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.text.Text;

public class ModMenuIntegration implements ModMenuApi {
        private static Text padLabel(String name) {
        var tr = net.minecraft.client.MinecraftClient.getInstance().textRenderer;
        if (tr == null) return Text.literal(name);
        StringBuilder sb = new StringBuilder(name);
        while (tr.getWidth(sb.toString()) < 145) {
            sb.append(' ');
        }
        sb.append("\u200B");
        return Text.literal(sb.toString());
    }


    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return parent -> {
            DenseGrassConfig cfg = DenseGrassConfig.INSTANCE;
            ConfigBuilder builder = ConfigBuilder.create().setParentScreen(parent)
                    .setTitle(Text.literal("Dense Grass v1.3 Pro")).setSavingRunnable(DenseGrassConfig::save);
            ConfigEntryBuilder eb = builder.entryBuilder();

            ConfigCategory styleCat = builder.getOrCreateCategory(Text.literal("1. Style Grass"));
            styleCat.addEntry(eb.startBooleanToggle(padLabel("Enable Mod"), cfg.enabled).setDefaultValue(true).setSaveConsumer(v -> cfg.enabled = v).build());
            styleCat.addEntry(eb.startEnumSelector(padLabel("Grass Shape Style"), GrassStyle.class, cfg.grassStyle).setDefaultValue(GrassStyle.VELVET_TUFTS).setSaveConsumer(v -> cfg.grassStyle = v).build());

            ConfigCategory colorCat = builder.getOrCreateCategory(Text.literal("2. Color Grass"));
            colorCat.addEntry(eb.startIntSlider(padLabel("Brightness %"), cfg.grassBrightnessPct, 20, 250).setDefaultValue(100).setSaveConsumer(v -> cfg.grassBrightnessPct = v).build());
            colorCat.addEntry(eb.startIntSlider(padLabel("Root Blend %"), cfg.rootShadowPct, 30, 100).setDefaultValue(88).setSaveConsumer(v -> cfg.rootShadowPct = v).build());
            colorCat.addEntry(eb.startIntSlider(padLabel("Color Variation %"), cfg.colorVariationPct, 0, 100).setDefaultValue(25).setSaveConsumer(v -> cfg.colorVariationPct = v).build());
            colorCat.addEntry(eb.startIntSlider(padLabel("Sunlit Sheen %"), cfg.sheenIntensityPct, 0, 200).setDefaultValue(80).setSaveConsumer(v -> cfg.sheenIntensityPct = v).build());
            colorCat.addEntry(eb.startBooleanToggle(padLabel("Custom Tip Color"), cfg.customTipColorEnabled).setDefaultValue(false).setSaveConsumer(v -> cfg.customTipColorEnabled = v).build());
            colorCat.addEntry(eb.startColorField(padLabel("Tip Color Picker"), cfg.customTipColor).setDefaultValue(0xE6D87A).setSaveConsumer(v -> cfg.customTipColor = v).build());
            colorCat.addEntry(eb.startIntSlider(padLabel("Tip Color Blend %"), cfg.tipColorBlendPct, 0, 100).setDefaultValue(65).setSaveConsumer(v -> cfg.tipColorBlendPct = v).build());
            colorCat.addEntry(eb.startBooleanToggle(padLabel("Snowy Frost Tips"), cfg.snowyFrostTips).setDefaultValue(true).setSaveConsumer(v -> cfg.snowyFrostTips = v).build());

            ConfigCategory physCat = builder.getOrCreateCategory(Text.literal("3. Physical Grass"));
            physCat.addEntry(eb.startBooleanToggle(padLabel("Entity Physics"), cfg.entityPhysics).setDefaultValue(true).setSaveConsumer(v -> cfg.entityPhysics = v).build());
            physCat.addEntry(eb.startIntSlider(padLabel("Push Force %"), cfg.pushForcePct, 10, 400).setDefaultValue(110).setSaveConsumer(v -> cfg.pushForcePct = v).build());
            physCat.addEntry(eb.startIntSlider(padLabel("Push Radius %"), cfg.pushRadiusPct, 30, 300).setDefaultValue(100).setSaveConsumer(v -> cfg.pushRadiusPct = v).build());
            physCat.addEntry(eb.startIntSlider(padLabel("Flatten Depth %"), cfg.flattenDepthPct, 10, 100).setDefaultValue(60).setSaveConsumer(v -> cfg.flattenDepthPct = v).build());
            physCat.addEntry(eb.startIntSlider(padLabel("Trail Recovery (Sec)"), cfg.trailRecoverySec, 0, 15).setDefaultValue(4).setSaveConsumer(v -> cfg.trailRecoverySec = v).build());

            physCat.addEntry(eb.startBooleanToggle(padLabel("Grow on Dirt"), cfg.growOnDirt).setDefaultValue(false).setSaveConsumer(v -> cfg.growOnDirt = v).build());

            ConfigCategory moveCat = builder.getOrCreateCategory(Text.literal("4. Grass Movements"));
            moveCat.addEntry(eb.startEnumSelector(padLabel("Movement Style"), MovementStyle.class, cfg.movementStyle).setDefaultValue(MovementStyle.SOFT_CARPET).setSaveConsumer(v -> cfg.movementStyle = v).build());
            moveCat.addEntry(eb.startIntSlider(padLabel("Wind Speed %"), cfg.windSpeedPct, 0, 400).setDefaultValue(100).setSaveConsumer(v -> cfg.windSpeedPct = v).build());
            moveCat.addEntry(eb.startIntSlider(padLabel("Wind Strength %"), cfg.windStrengthPct, 0, 400).setDefaultValue(90).setSaveConsumer(v -> cfg.windStrengthPct = v).build());
            moveCat.addEntry(eb.startIntSlider(padLabel("Wind Direction"), cfg.windDirection, 0, 360).setDefaultValue(45).setSaveConsumer(v -> cfg.windDirection = v).build());
            moveCat.addEntry(eb.startIntSlider(padLabel("Wave Scale %"), cfg.waveScalePct, 20, 400).setDefaultValue(100).setSaveConsumer(v -> cfg.waveScalePct = v).build());
            moveCat.addEntry(eb.startBooleanToggle(padLabel("Wind Particles"), cfg.enableParticles).setDefaultValue(true).setSaveConsumer(v -> cfg.enableParticles = v).build());

            ConfigCategory custCat = builder.getOrCreateCategory(Text.literal("5. Grass Customization"));
            custCat.addEntry(eb.startIntSlider(padLabel("Grass Density"), cfg.grassDensity, 4, 1000).setDefaultValue(24).setSaveConsumer(v -> cfg.grassDensity = v).build());
            custCat.addEntry(eb.startIntSlider(padLabel("Short Tuft Ratio %"), cfg.shortTuftRatioPct, 0, 100).setDefaultValue(45).setSaveConsumer(v -> cfg.shortTuftRatioPct = v).build());
            custCat.addEntry(eb.startIntSlider(padLabel("Grass Height %"), cfg.grassHeightPct, 10, 1000).setDefaultValue(100).setSaveConsumer(v -> cfg.grassHeightPct = v).build());
            custCat.addEntry(eb.startIntSlider(padLabel("Height Variation %"), cfg.heightVariationPct, 0, 1000).setDefaultValue(45).setSaveConsumer(v -> cfg.heightVariationPct = v).build());
            custCat.addEntry(eb.startIntSlider(padLabel("Grass Thickness %"), cfg.grassThicknessPct, 10, 1000).setDefaultValue(100).setSaveConsumer(v -> cfg.grassThicknessPct = v).build());
            custCat.addEntry(eb.startIntSlider(padLabel("Spread Angle %"), cfg.spreadAnglePct, 0, 1000).setDefaultValue(55).setSaveConsumer(v -> cfg.spreadAnglePct = v).build());
            custCat.addEntry(eb.startIntSlider(padLabel("Render Chunks"), cfg.renderChunks, 1, 16).setDefaultValue(3).setSaveConsumer(v -> cfg.renderChunks = v).build());

            return builder.build();
        };
    }
}
