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

        rainEnabled = configuration.getBoolean("enabled", "rain", rainEnabled, "Whether rain adds water to the world.");
        rainSecondsPerLevel = configuration.getInt(
            "secondsPerLevel",
            "rain",
            rainSecondsPerLevel,
            1,
            86400,
            "Seconds of rain it takes to add one water level (1/8 of a block) to every block open to the sky. Takes longer when many chunks are loaded.");

        if (configuration.hasChanged()) {
            configuration.save();
        }
    }
}
