package com.seasonalchanges.client;

import java.util.Collections;
import java.util.List;

import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.common.config.ConfigElement;
import net.minecraftforge.common.config.Property;

import com.seasonalchanges.Config;
import com.seasonalchanges.SeasonalChanges;

import cpw.mods.fml.client.config.GuiConfig;
import cpw.mods.fml.client.config.GuiConfigEntries;
import cpw.mods.fml.client.config.IConfigElement;

/** The in-game settings screen. Only settings that stay on this computer belong here. */
public class ConfigScreen extends GuiConfig {

    public ConfigScreen(GuiScreen parent) {
        super(parent, elements(), SeasonalChanges.MODID, false, false, "Seasonal Changes");
    }

    @SuppressWarnings("rawtypes")
    private static List<IConfigElement> elements() {
        Property snowflakes = Config.snowflakesProperty();
        snowflakes.setConfigEntryClass(GuiConfigEntries.NumberSliderEntry.class);
        return Collections.<IConfigElement>singletonList(new ConfigElement(snowflakes));
    }
}
