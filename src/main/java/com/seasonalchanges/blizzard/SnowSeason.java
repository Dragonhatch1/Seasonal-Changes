package com.seasonalchanges.blizzard;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;

import com.seasonalchanges.Config;
import com.seasonalchanges.Season;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * What the snow does between blizzards. It melts in clear daytime weather, down to a depth that rises through winter,
 * while ordinary winter snowfall slowly adds to it, and falls again in the thaw afterwards.
 */
public class SnowSeason {

    private static final int TICKS_PER_HOUR = 72000;

    private final SnowMelt melt = new SnowMelt();

    @SubscribeEvent
    public void onWorldTick(TickEvent.WorldTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.world instanceof WorldServer)
            || event.world.provider.dimensionId != 0) return;

        WorldServer world = (WorldServer) event.world;
        Blizzard.Data data = Blizzard.data(world);
        boolean winter = Season.isWinter();
        // A dedicated server's winter runs on real time, so every tick counts the same. Elsewhere it runs on Minecraft
        // days, which sleeping skips through. A day at most, so that setting the time cannot skip the season.
        boolean dedicated = MinecraftServer.getServer()
            .isDedicatedServer();
        long time = world.getWorldTime();
        long passed = data.seasonTime < 0 ? 0
            : Math.max(0, Math.min(SnowDepth.TICKS_PER_MINECRAFT_DAY, time - data.seasonTime));
        data.seasonTime = time;
        data.markDirty();
        long winterTicks = dedicated ? Config.seasonWinterLengthRealDays * SnowDepth.TICKS_PER_REAL_DAY
            : Config.seasonWinterLengthMinecraftDays * SnowDepth.TICKS_PER_MINECRAFT_DAY;
        data.snowBuildup = SnowDepth.buildup(
            data.snowBuildup,
            winter,
            dedicated ? 1 : passed,
            winterTicks,
            (double) Config.seasonThawHours * TICKS_PER_HOUR);
        // A blizzard lays its own snow, and nothing melts during one.
        if (data.cycle.active()) return;

        boolean raining = world.getWorldInfo()
            .isRaining();
        if (winter && raining) {
            int interval = SnowDepth
                .winterLayerInterval(Config.seasonWinterLayerIntervalTicks, winterTicks, Config.blizzardMaxLayers);
            Blizzard.SNOW.tick(world, 1, data.windAngle, interval);
        } else if (SnowDepth.mayMelt(Config.blizzardMeltEnabled, raining, world.isDaytime())) {
            // Saved, or short sessions would start the round over and only ever reach the same columns.
            melt.tick(world, data.meltTicks++, winter, data.snowBuildup);
            data.markDirty();
        }
    }
}
