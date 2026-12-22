package com.seasonalchanges.client;

import com.seasonalchanges.blizzard.BlizzardView;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent;

/** The client's side of the blizzard. */
public class BlizzardClient {

    /** Forgets the storm on leaving, or the next world would open in it. */
    @SubscribeEvent
    public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        BlizzardView.reset();
    }
}
