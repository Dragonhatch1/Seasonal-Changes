package com.seasonalchanges.client;

import java.util.Arrays;
import java.util.List;

import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.common.config.ConfigElement;
import net.minecraftforge.common.config.Property;

import com.seasonalchanges.Config;
import com.seasonalchanges.SeasonalChanges;

import cpw.mods.fml.client.config.GuiConfig;
import cpw.mods.fml.client.config.GuiConfigEntries;
import cpw.mods.fml.client.config.IConfigElement;

/**
 * The in-game settings screen. It edits this computer's config, so the layer override only reaches worlds run here.
 */
public class ConfigScreen extends GuiConfig {

    public ConfigScreen(GuiScreen parent) {
        super(parent, elements(), SeasonalChanges.MODID, false, false, "Seasonal Changes");
    }

    @SuppressWarnings("rawtypes")
    private static List<IConfigElement> elements() {
        Property snowflakes = Config.snowflakesProperty();
        snowflakes.setConfigEntryClass(GuiConfigEntries.NumberSliderEntry.class);
        Property layerTicks = Config.layerOverrideTicksProperty();
        layerTicks.setConfigEntryClass(GuiConfigEntries.NumberSliderEntry.class);
        return Arrays.<IConfigElement>asList(
            new ConfigElement(snowflakes),
            new ConfigElement(Config.layerOverrideProperty()),
            new ConfigElement(layerTicks),
            new ConfigElement(Config.showNoiseProperty()),
            new ConfigElement(Config.noiseStyleProperty()));
    }
}
