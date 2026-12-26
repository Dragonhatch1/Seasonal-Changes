package com.seasonalchanges.blizzard;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.WorldInfo;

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

    /** Whether players were about to sleep the night away as this tick began, and the time and weather then. */
    private boolean sleeping;
    private long timeBefore;
    private int rainBefore;
    private int thunderBefore;
    private boolean wasRaining;
    private boolean wasThundering;

    @SubscribeEvent
    public void onWorldTick(TickEvent.WorldTickEvent event) {
        if (!(event.world instanceof WorldServer) || event.world.provider.dimensionId != 0) return;

        WorldServer world = (WorldServer) event.world;
        if (event.phase == TickEvent.Phase.START) {
            // As vanilla asks later in the tick, before it skips the night.
            sleeping = world.areAllPlayersAsleep();
            noteWeather(world.getWorldInfo());
            return;
        }
        if (sleeping && Season.isWinter()) keepWeatherWaits(world.getWorldInfo());

        Blizzard.Data data = Blizzard.data(world);
        boolean winter = Season.isWinter();
        // A dedicated server's winter runs on real time, so every tick counts the same. Elsewhere it runs on Minecraft
        // days, which sleeping skips through. A day at most, so that setting the time cannot skip the season, and every
        // tick while the daylight cycle is off, so that a locked time cannot stop it. The thaw always runs on ticks.
        boolean dedicated = MinecraftServer.getServer()
            .isDedicatedServer();
        long time = world.getWorldTime();
        int least = world.getGameRules()
            .getGameRuleBooleanValue("doDaylightCycle") ? 0 : 1;
        long passed = data.seasonTime < 0 ? least
            : Math.max(least, Math.min(SnowDepth.TICKS_PER_MINECRAFT_DAY, time - data.seasonTime));
        data.seasonTime = time;
        data.markDirty();
        long winterTicks = dedicated ? Config.seasonWinterLengthRealDays * SnowDepth.TICKS_PER_REAL_DAY
            : Config.seasonWinterLengthMinecraftDays * SnowDepth.TICKS_PER_MINECRAFT_DAY;
        data.snowBuildup = SnowDepth.buildup(
            data.snowBuildup,
            winter,
            dedicated || !winter ? 1 : passed,
            winterTicks,
            (double) Config.seasonThawHours * TICKS_PER_HOUR);
        if (!winter || dedicated) {
            // Also clears what a world brought to a server from single player.
            data.winterPassed = 0;
            data.winterPlayed = 0;
            data.playedShare = 1;
        } else {
            long day = data.winterPassed / SnowDepth.TICKS_PER_MINECRAFT_DAY;
            data.winterPassed += passed;
            data.winterPlayed++;
            // Only once a day, as every change of the interval makes the schedule jump.
            if (data.winterPassed / SnowDepth.TICKS_PER_MINECRAFT_DAY != day) {
                data.playedShare = SnowDepth.playedShare(data.winterPlayed, data.winterPassed);
            }
        }
        // A blizzard lays its own snow, and nothing melts during one.
        if (data.cycle.active()) return;

        boolean raining = world.getWorldInfo()
            .isRaining();
        if (winter && raining) {
            // Snow only falls in the ticks played, so nights slept through leave less time for it.
            int interval = SnowDepth.winterLayerInterval(
                Config.seasonWinterLayerIntervalTicks,
                (long) (winterTicks * data.playedShare),
                Config.blizzardMaxLayers);
            Blizzard.SNOW.tick(world, 1, data.windAngle, interval);
        } else if (SnowDepth.mayMelt(Config.blizzardMeltEnabled, raining, world.isDaytime())) {
            // Saved, or short sessions would start the round over and only ever reach the same columns.
            melt.tick(world, data.meltTicks++, winter, data.snowBuildup);
            data.markDirty();
        }
    }

    private void noteWeather(WorldInfo info) {
        timeBefore = info.getWorldTime();
        rainBefore = info.getRainTime();
        thunderBefore = info.getThunderTime();
        wasRaining = info.isRaining();
        wasThundering = info.isThundering();
    }

    /**
     * Vanilla picks new waits for rain and thunder whenever players sleep, so with a sleep every night hardly any would
     * ever come. Puts back the waits there were, less the time slept through.
     */
    private void keepWeatherWaits(WorldInfo info) {
        long skipped = info.getWorldTime() - timeBefore;
        info.setRainTime(waitAfter(rainBefore, info.getRainTime(), wasRaining, skipped));
        info.setThunderTime(waitAfter(thunderBefore, info.getThunderTime(), wasThundering, skipped));
    }

    /**
     * A weather timer at the end of a tick in which players slept. That takes one from above 1 to 0, while counting
     * down goes through 1.
     * Weather that was on still ends with the sleep, and leaves its timer at 0 for vanilla to pick a new wait.
     */
    static int waitAfter(int before, int after, boolean wasOn, long skipped) {
        if (after != 0 || before <= 1 || wasOn) return after;
        return (int) Math.max(1, before - Math.max(0, skipped));
    }
}
