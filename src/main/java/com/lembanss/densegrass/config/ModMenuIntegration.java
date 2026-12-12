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
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return parent -> {
            DenseGrassConfig cfg = DenseGrassConfig.INSTANCE;
            ConfigBuilder builder = ConfigBuilder.create().setParentScreen(parent)
                    .setTitle(Text.literal("Dense Grass v1.3 Pro")).setSavingRunnable(DenseGrassConfig::save);
            ConfigEntryBuilder eb = builder.entryBuilder();

            ConfigCategory styleCat = builder.getOrCreateCategory(Text.literal("1. Style Grass"));
            styleCat.addEntry(eb.startBooleanToggle(Text.literal("Enable Mod"), cfg.enabled).setDefaultValue(true).setSaveConsumer(v -> cfg.enabled = v).build());
            styleCat.addEntry(eb.startEnumSelector(Text.literal("Grass Shape Style"), GrassStyle.class, cfg.grassStyle).setDefaultValue(GrassStyle.VELVET_TUFTS).setSaveConsumer(v -> cfg.grassStyle = v).build());

            ConfigCategory colorCat = builder.getOrCreateCategory(Text.literal("2. Color Grass"));
            colorCat.addEntry(eb.startIntSlider(Text.literal("Brightness %"), cfg.grassBrightnessPct, 20, 250).setDefaultValue(100).setSaveConsumer(v -> cfg.grassBrightnessPct = v).build());
            colorCat.addEntry(eb.startIntSlider(Text.literal("Root Blend %"), cfg.rootShadowPct, 40, 100).setDefaultValue(96).setSaveConsumer(v -> cfg.rootShadowPct = v).build());
            colorCat.addEntry(eb.startIntSlider(Text.literal("Color Variation %"), cfg.colorVariationPct, 0, 100).setDefaultValue(22).setSaveConsumer(v -> cfg.colorVariationPct = v).build());
            colorCat.addEntry(eb.startIntSlider(Text.literal("Sunlit Sheen %"), cfg.sheenIntensityPct, 0, 200).setDefaultValue(80).setSaveConsumer(v -> cfg.sheenIntensityPct = v).build());
            colorCat.addEntry(eb.startBooleanToggle(Text.literal("Custom Tip Color"), cfg.customTipColorEnabled).setDefaultValue(false).setSaveConsumer(v -> cfg.customTipColorEnabled = v).build());
            colorCat.addEntry(eb.startColorField(Text.literal("Tip Color Picker"), cfg.customTipColor).setDefaultValue(0xE6D87A).setSaveConsumer(v -> cfg.customTipColor = v).build());
            colorCat.addEntry(eb.startIntSlider(Text.literal("Tip Color Blend %"), cfg.tipColorBlendPct, 0, 100).setDefaultValue(65).setSaveConsumer(v -> cfg.tipColorBlendPct = v).build());
            colorCat.addEntry(eb.startBooleanToggle(Text.literal("Snowy Frost Tips"), cfg.snowyFrostTips).setDefaultValue(true).setSaveConsumer(v -> cfg.snowyFrostTips = v).build());

            ConfigCategory physCat = builder.getOrCreateCategory(Text.literal("3. Physical Grass"));
            physCat.addEntry(eb.startBooleanToggle(Text.literal("Entity Physics"), cfg.entityPhysics).setDefaultValue(true).setSaveConsumer(v -> cfg.entityPhysics = v).build());
            physCat.addEntry(eb.startIntSlider(Text.literal("Push Force %"), cfg.pushForcePct, 10, 400).setDefaultValue(135).setSaveConsumer(v -> cfg.pushForcePct = v).build());
            physCat.addEntry(eb.startIntSlider(Text.literal("Push Radius %"), cfg.pushRadiusPct, 30, 300).setDefaultValue(115).setSaveConsumer(v -> cfg.pushRadiusPct = v).build());
            physCat.addEntry(eb.startIntSlider(Text.literal("Flatten Depth %"), cfg.flattenDepthPct, 10, 100).setDefaultValue(85).setSaveConsumer(v -> cfg.flattenDepthPct = v).build());
            physCat.addEntry(eb.startIntSlider(Text.literal("Trail Recovery (Sec)"), cfg.trailRecoverySec, 1, 20).setDefaultValue(6).setSaveConsumer(v -> cfg.trailRecoverySec = v).build());
            physCat.addEntry(eb.startBooleanToggle(Text.literal("Grow on Dirt"), cfg.growOnDirt).setDefaultValue(false).setSaveConsumer(v -> cfg.growOnDirt = v).build());

            ConfigCategory moveCat = builder.getOrCreateCategory(Text.literal("4. Grass Movements"));
            moveCat.addEntry(eb.startEnumSelector(Text.literal("Movement Style"), MovementStyle.class, cfg.movementStyle).setDefaultValue(MovementStyle.SOFT_CARPET).setSaveConsumer(v -> cfg.movementStyle = v).build());
            moveCat.addEntry(eb.startIntSlider(Text.literal("Wind Speed %"), cfg.windSpeedPct, 0, 400).setDefaultValue(100).setSaveConsumer(v -> cfg.windSpeedPct = v).build());
            moveCat.addEntry(eb.startIntSlider(Text.literal("Wind Strength %"), cfg.windStrengthPct, 0, 400).setDefaultValue(90).setSaveConsumer(v -> cfg.windStrengthPct = v).build());
            moveCat.addEntry(eb.startIntSlider(Text.literal("Wind Direction"), cfg.windDirection, 0, 360).setDefaultValue(45).setSaveConsumer(v -> cfg.windDirection = v).build());
            moveCat.addEntry(eb.startIntSlider(Text.literal("Wave Scale %"), cfg.waveScalePct, 20, 400).setDefaultValue(100).setSaveConsumer(v -> cfg.waveScalePct = v).build());
            moveCat.addEntry(eb.startBooleanToggle(Text.literal("Animate Distant Grass"), cfg.animateDistantGrass).setDefaultValue(false).setSaveConsumer(v -> cfg.animateDistantGrass = v).build());
            moveCat.addEntry(eb.startBooleanToggle(Text.literal("Wind Particles"), cfg.enableParticles).setDefaultValue(true).setSaveConsumer(v -> cfg.enableParticles = v).build());

            ConfigCategory custCat = builder.getOrCreateCategory(Text.literal("5. Grass Customization"));
            custCat.addEntry(eb.startIntSlider(Text.literal("Grass Density"), cfg.grassDensity, 4, 1000).setDefaultValue(24).setSaveConsumer(v -> cfg.grassDensity = v).build());
            custCat.addEntry(eb.startIntSlider(Text.literal("Grass Height %"), cfg.grassHeightPct, 10, 1000).setDefaultValue(100).setSaveConsumer(v -> cfg.grassHeightPct = v).build());
            custCat.addEntry(eb.startIntSlider(Text.literal("Height Variation %"), cfg.heightVariationPct, 0, 1000).setDefaultValue(45).setSaveConsumer(v -> cfg.heightVariationPct = v).build());
            custCat.addEntry(eb.startIntSlider(Text.literal("Grass Thickness %"), cfg.grassThicknessPct, 10, 1000).setDefaultValue(100).setSaveConsumer(v -> cfg.grassThicknessPct = v).build());
            custCat.addEntry(eb.startIntSlider(Text.literal("Spread Angle %"), cfg.spreadAnglePct, 0, 1000).setDefaultValue(55).setSaveConsumer(v -> cfg.spreadAnglePct = v).build());
            custCat.addEntry(eb.startIntSlider(Text.literal("Render Chunks"), cfg.renderChunks, 1, 16).setDefaultValue(4).setSaveConsumer(v -> cfg.renderChunks = v).build());
            custCat.addEntry(eb.startIntSlider(Text.literal("Distant Fade %"), cfg.distantFadePct, 0, 100).setDefaultValue(75).setSaveConsumer(v -> cfg.distantFadePct = v).build());

            return builder.build();
        };
    }
}
