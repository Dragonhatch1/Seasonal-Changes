package com.seasonalcycle;

import net.minecraftforge.common.MinecraftForge;

import com.seasonalcycle.water.CellularWater;
import com.seasonalcycle.water.CommandSeaLevel;
import com.seasonalcycle.water.CommandWater;
import com.seasonalcycle.water.RainHandler;
import com.seasonalcycle.water.SeaLevel;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;

@Mod(
    modid = SeasonalCycle.MODID,
    version = Tags.VERSION,
    name = "Seasonal Cycle",
    acceptedMinecraftVersions = "[1.7.10]")
public class SeasonalCycle {

    public static final String MODID = "seasonalcycle";

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        Config.synchronizeConfiguration(event.getSuggestedConfigurationFile());
        FMLCommonHandler.instance()
            .bus()
            .register(new RainHandler());

        // World ticks come on the FML bus, chunk and world events on the Forge bus.
        CellularWater water = new CellularWater();
        FMLCommonHandler.instance()
            .bus()
            .register(water);
        MinecraftForge.EVENT_BUS.register(water);

        SeaLevel sea = new SeaLevel();
        FMLCommonHandler.instance()
            .bus()
            .register(sea);
        MinecraftForge.EVENT_BUS.register(sea);
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        event.registerServerCommand(new CommandWater());
        event.registerServerCommand(new CommandSeaLevel());
    }
}
