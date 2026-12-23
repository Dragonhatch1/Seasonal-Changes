package com.seasonalchanges;

import net.minecraftforge.common.MinecraftForge;

import com.seasonalchanges.client.AvalancheClient;
import com.seasonalchanges.client.BlizzardClient;

import cpw.mods.fml.common.FMLCommonHandler;

public class ClientProxy extends CommonProxy {

    @Override
    public void preInit() {
        // Ticks and connections come on the FML bus, fog events on the Forge bus.
        BlizzardClient blizzard = new BlizzardClient();
        FMLCommonHandler.instance()
            .bus()
            .register(blizzard);
        MinecraftForge.EVENT_BUS.register(blizzard);
        FMLCommonHandler.instance()
            .bus()
            .register(new AvalancheClient());
    }
}
