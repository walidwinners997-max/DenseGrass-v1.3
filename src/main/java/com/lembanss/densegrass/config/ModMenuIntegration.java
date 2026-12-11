package com.lembanss.densegrass.config;

import com.lembanss.densegrass.config.DenseGrassConfig.GrassStyle;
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
            ConfigBuilder builder = ConfigBuilder.create()
                    .setParentScreen(parent)
                    .setTitle(Text.literal("Dense Grass v1.3 Settings"))
                    .setSavingRunnable(DenseGrassConfig::save);
            ConfigEntryBuilder eb = builder.entryBuilder();

            ConfigCategory style = builder.getOrCreateCategory(Text.literal("Appearance & Style"));
            style.addEntry(eb.startBooleanToggle(Text.literal("Enable Mod"), cfg.enabled).setDefaultValue(true).setSaveConsumer(v -> cfg.enabled = v).build());
            style.addEntry(eb.startEnumSelector(Text.literal("Grass Style"), GrassStyle.class, cfg.grassStyle).setDefaultValue(GrassStyle.PRISMATIC_3D).setSaveConsumer(v -> cfg.grassStyle = v).build());
            style.addEntry(eb.startIntSlider(Text.literal("Density (Blades/Block)"), cfg.grassDensity, 4, 64).setDefaultValue(24).setSaveConsumer(v -> cfg.grassDensity = v).build());
            style.addEntry(eb.startIntSlider(Text.literal("Height %"), cfg.grassHeightPct, 30, 200).setDefaultValue(95).setSaveConsumer(v -> cfg.grassHeightPct = v).build());
            style.addEntry(eb.startIntSlider(Text.literal("Height Variation %"), cfg.heightVariationPct, 0, 100).setDefaultValue(45).setSaveConsumer(v -> cfg.heightVariationPct = v).build());
            style.addEntry(eb.startIntSlider(Text.literal("Thickness %"), cfg.grassThicknessPct, 40, 200).setDefaultValue(100).setSaveConsumer(v -> cfg.grassThicknessPct = v).build());
            style.addEntry(eb.startIntSlider(Text.literal("Spread Angle %"), cfg.spreadAnglePct, 0, 100).setDefaultValue(55).setSaveConsumer(v -> cfg.spreadAnglePct = v).build());
            style.addEntry(eb.startIntSlider(Text.literal("Brightness %"), cfg.grassBrightnessPct, 50, 150).setDefaultValue(100).setSaveConsumer(v -> cfg.grassBrightnessPct = v).build());
            style.addEntry(eb.startIntSlider(Text.literal("Root Shadow %"), cfg.rootShadowPct, 20, 100).setDefaultValue(55).setSaveConsumer(v -> cfg.rootShadowPct = v).build());
            style.addEntry(eb.startIntSlider(Text.literal("Color Variation %"), cfg.colorVariationPct, 0, 60).setDefaultValue(20).setSaveConsumer(v -> cfg.colorVariationPct = v).build());
            style.addEntry(eb.startIntSlider(Text.literal("Sunlit Sheen %"), cfg.sheenIntensityPct, 0, 150).setDefaultValue(75).setSaveConsumer(v -> cfg.sheenIntensityPct = v).build());
            style.addEntry(eb.startBooleanToggle(Text.literal("Custom Tip Color"), cfg.customTipColorEnabled).setDefaultValue(false).setSaveConsumer(v -> cfg.customTipColorEnabled = v).build());
            style.addEntry(eb.startColorField(Text.literal("Tip Color"), cfg.customTipColor).setDefaultValue(0xE6D87A).setSaveConsumer(v -> cfg.customTipColor = v).build());
            style.addEntry(eb.startBooleanToggle(Text.literal("Snowy Frost Tips"), cfg.snowyFrostTips).setDefaultValue(true).setSaveConsumer(v -> cfg.snowyFrostTips = v).build());

            ConfigCategory physics = builder.getOrCreateCategory(Text.literal("Wind & Radial Physics"));
            physics.addEntry(eb.startIntSlider(Text.literal("Wind Speed %"), cfg.windSpeedPct, 0, 250).setDefaultValue(100).setSaveConsumer(v -> cfg.windSpeedPct = v).build());
            physics.addEntry(eb.startIntSlider(Text.literal("Wind Strength %"), cfg.windStrengthPct, 0, 250).setDefaultValue(85).setSaveConsumer(v -> cfg.windStrengthPct = v).build());
            physics.addEntry(eb.startIntSlider(Text.literal("Wind Direction (Deg)"), cfg.windDirection, 0, 360).setDefaultValue(45).setSaveConsumer(v -> cfg.windDirection = v).build());
            physics.addEntry(eb.startIntSlider(Text.literal("Wave Scale %"), cfg.waveScalePct, 30, 250).setDefaultValue(100).setSaveConsumer(v -> cfg.waveScalePct = v).build());
            physics.addEntry(eb.startBooleanToggle(Text.literal("Wind Grass Particles"), cfg.enableParticles).setDefaultValue(true).setSaveConsumer(v -> cfg.enableParticles = v).build());
            physics.addEntry(eb.startBooleanToggle(Text.literal("Entity Radial Physics"), cfg.entityPhysics).setDefaultValue(true).setSaveConsumer(v -> cfg.entityPhysics = v).build());
            physics.addEntry(eb.startIntSlider(Text.literal("Push Force %"), cfg.pushForcePct, 30, 200).setDefaultValue(105).setSaveConsumer(v -> cfg.pushForcePct = v).build());
            physics.addEntry(eb.startIntSlider(Text.literal("Push Radius %"), cfg.pushRadiusPct, 50, 200).setDefaultValue(100).setSaveConsumer(v -> cfg.pushRadiusPct = v).build());

            ConfigCategory perf = builder.getOrCreateCategory(Text.literal("Performance & World"));
            perf.addEntry(eb.startIntSlider(Text.literal("Render Distance (Chunks)"), cfg.renderChunks, 1, 16).setDefaultValue(3).setSaveConsumer(v -> cfg.renderChunks = v).build());
            perf.addEntry(eb.startBooleanToggle(Text.literal("Grow on Dirt"), cfg.growOnDirt).setDefaultValue(false).setSaveConsumer(v -> cfg.growOnDirt = v).build());

            return builder.build();
        };
    }
}
