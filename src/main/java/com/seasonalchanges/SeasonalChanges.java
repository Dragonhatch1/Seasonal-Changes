package com.seasonalchanges;

import net.minecraftforge.common.MinecraftForge;

import com.seasonalchanges.avalanche.AvalancheTriggers;
import com.seasonalchanges.avalanche.Avalanches;
import com.seasonalchanges.avalanche.CommandAvalanche;
import com.seasonalchanges.blizzard.Blizzard;
import com.seasonalchanges.blizzard.ColdExposure;
import com.seasonalchanges.blizzard.CommandBlizzard;
import com.seasonalchanges.blizzard.SnowSeason;
import com.seasonalchanges.water.CellularWater;
import com.seasonalchanges.water.CommandSeaLevel;
import com.seasonalchanges.water.CommandWater;
import com.seasonalchanges.water.RainHandler;
import com.seasonalchanges.water.SeaLevel;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.event.FMLServerStoppingEvent;

@Mod(
    modid = SeasonalChanges.MODID,
    version = Tags.VERSION,
    name = "Seasonal Changes",
    guiFactory = "com.seasonalchanges.client.ConfigGuiFactory",
    acceptedMinecraftVersions = "[1.7.10]")
public class SeasonalChanges {

    public static final String MODID = "seasonalchanges";

    @SidedProxy(clientSide = "com.seasonalchanges.ClientProxy", serverSide = "com.seasonalchanges.CommonProxy")
    public static CommonProxy proxy;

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

        Blizzard.registerPackets();
        FMLCommonHandler.instance()
            .bus()
            .register(new Blizzard());
        FMLCommonHandler.instance()
            .bus()
            .register(new ColdExposure());
        FMLCommonHandler.instance()
            .bus()
            .register(new SnowSeason());
        FMLCommonHandler.instance()
            .bus()
            .register(new Avalanches());
        AvalancheTriggers triggers = new AvalancheTriggers();
        FMLCommonHandler.instance()
            .bus()
            .register(triggers);
        MinecraftForge.EVENT_BUS.register(triggers);
        proxy.preInit();
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        event.registerServerCommand(new CommandWater());
        event.registerServerCommand(new CommandSeaLevel());
        event.registerServerCommand(new CommandBlizzard());
        event.registerServerCommand(new CommandAvalanche());
    }

    /** Comes before the last save, unlike the unloading of the worlds. */
    @Mod.EventHandler
    public void serverStopping(FMLServerStoppingEvent event) {
        Avalanches.shutdown();
    }
}
