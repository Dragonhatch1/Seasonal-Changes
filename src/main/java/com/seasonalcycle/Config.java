package com.seasonalcycle;

import java.io.File;

import net.minecraftforge.common.config.Configuration;

public final class Config {

    public static boolean rainEnabled = true;
    public static int rainSecondsPerLevel = 1200;
    public static boolean cellularWater = true;
    public static int waterBudgetMillis = 5;
    public static int waterMaxChangesPerTick = 2000;
    public static int waterTicksPerStep = 1;
    public static int waterMaxChangesPerChunk = 56;
    public static boolean waterSkipLightCheck = true;
    public static boolean seaEnabled = true;
    public static int seaSecondsPerLevel = 1200;
    public static int seaMaxRiseBlocks = 8;
    public static int seaMaxDropBlocks = 2;
    public static boolean seaKeepTrappedLakes = true;
    public static int seaSurfaceY = 62;
    public static int seaCatchUpMillis = 3;

    private Config() {}

    public static void synchronizeConfiguration(File configFile) {
        Configuration configuration = new Configuration(configFile);

        cellularWater = !configuration
            .getString(
                "engine",
                "water",
                "cellular",
                "Which water engine to use: cellular, or legacy (one block update per water block).",
                new String[] { "cellular", "legacy" })
            .equals("legacy");
        waterBudgetMillis = configuration.getInt(
            "budgetMillis",
            "water",
            waterBudgetMillis,
            1,
            40,
            "Cellular engine: most milliseconds per tick spent moving water, in each dimension. A tick has 50.");
        waterMaxChangesPerTick = configuration.getInt(
            "maxChangesPerTick",
            "water",
            waterMaxChangesPerTick,
            16,
            100000,
            "Cellular engine: water stops for the tick after about this many block changes. Lower it if the game stutters while water flows.");
        waterTicksPerStep = configuration.getInt(
            "ticksPerStep",
            "water",
            waterTicksPerStep,
            1,
            100,
            "Cellular engine: fewest ticks between water steps. 1 is as fast as possible; vanilla water uses 5.");
        waterMaxChangesPerChunk = configuration.getInt(
            "maxChangesPerChunk",
            "water",
            waterMaxChangesPerChunk,
            8,
            100000,
            "Cellular engine: water in one chunk stops for the tick after about this many block changes, and other chunks go on. Kept below Forge's clumpingThreshold (forge.cfg), past which the server resends whole chunk sections instead of the changed blocks.");
        waterSkipLightCheck = configuration.getBoolean(
            "skipLightCheck",
            "water",
            waterSkipLightCheck,
            "Cellular engine: when water and air swap and let the same light through, write the chunk directly and skip the light check, which cannot change anything. Turn off if a mod that watches World.setBlock misses water changes.");

        rainEnabled = configuration.getBoolean("enabled", "rain", rainEnabled, "Whether rain adds water to the world.");
        rainSecondsPerLevel = configuration.getInt(
            "secondsPerLevel",
            "rain",
            rainSecondsPerLevel,
            1,
            86400,
            "Seconds of rain it takes to add one water level (1/8 of a block) to every block open to the sky. Takes longer when many chunks are loaded.");

        seaEnabled = configuration.getBoolean(
            "enabled",
            "sea",
            seaEnabled,
            "Whether the overworld has one shared sea level that rain raises. Needs the cellular water engine.");
        seaSecondsPerLevel = configuration.getInt(
            "secondsPerLevel",
            "sea",
            seaSecondsPerLevel,
            1,
            864000,
            "Seconds of rain it takes to raise the sea by one water level (1/8 of a block), wherever players are.");
        seaMaxRiseBlocks = configuration.getInt(
            "maxRiseBlocks",
            "sea",
            seaMaxRiseBlocks,
            0,
            64,
            "Highest the sea can rise, in blocks above normal.");
        seaMaxDropBlocks = configuration.getInt(
            "maxDropBlocks",
            "sea",
            seaMaxDropBlocks,
            0,
            32,
            "Lowest the sea can fall, in blocks below normal. A lower sea uncovers shallows and drains river mouths.");
        seaKeepTrappedLakes = configuration.getBoolean(
            "keepTrappedLakes",
            "sea",
            seaKeepTrappedLakes,
            "When the sea drops, leave the water a rim holds in as a lake that rain can fill, instead of draining it. Each chunk is checked once, over the three by three chunks around it, so basins wider than that still drain.");
        seaSurfaceY = configuration.getInt(
            "surfaceY",
            "sea",
            seaSurfaceY,
            1,
            250,
            "Y of the top block of normal ocean water. 62 in vanilla world generation.");
        seaCatchUpMillis = configuration.getInt(
            "catchUpMillis",
            "sea",
            seaCatchUpMillis,
            1,
            40,
            "Most milliseconds per tick spent bringing loaded oceans to a changed sea level.");

        if (configuration.hasChanged()) {
            configuration.save();
        }
    }
}
