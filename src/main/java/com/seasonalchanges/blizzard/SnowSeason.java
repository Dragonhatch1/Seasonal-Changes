package com.seasonalchanges.blizzard;

import net.minecraft.world.WorldServer;

import com.seasonalchanges.Config;
import com.seasonalchanges.Season;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * What the snow does between blizzards. In winter it keeps, and ordinary snowfall slowly adds to it; the rest of the
 * year deep snow melts in clear daytime weather.
 */
public class SnowSeason {

    private final SnowMelt melt = new SnowMelt();

    @SubscribeEvent
    public void onWorldTick(TickEvent.WorldTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.world instanceof WorldServer)
            || event.world.provider.dimensionId != 0) return;

        WorldServer world = (WorldServer) event.world;
        // A blizzard lays its own snow, and nothing melts during one.
        Blizzard.Data data = Blizzard.data(world);
        boolean blizzard = data.cycle.active();
        if (blizzard) return;

        boolean raining = world.getWorldInfo()
            .isRaining();
        if (Season.isWinter()) {
            if (raining) Blizzard.SNOW.tick(world, 1, data.windAngle, Config.seasonWinterLayerIntervalTicks);
        } else if (SnowDepth.mayMelt(Config.blizzardMeltEnabled, raining, world.isDaytime())) {
            // Saved, or short sessions would start the round over and only ever reach the same columns.
            melt.tick(world, data.meltTicks++);
            data.markDirty();
        }
    }
}
