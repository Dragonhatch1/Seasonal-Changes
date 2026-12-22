package com.seasonalchanges;

import com.seasonalchanges.client.BlizzardClient;

import cpw.mods.fml.common.FMLCommonHandler;

public class ClientProxy extends CommonProxy {

    @Override
    public void preInit() {
        FMLCommonHandler.instance()
            .bus()
            .register(new BlizzardClient());
    }
}
