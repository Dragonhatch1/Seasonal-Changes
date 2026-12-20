package com.seasonalcycle;

import java.io.File;

import net.minecraftforge.common.config.Configuration;

public final class Config {

    public static boolean rainEnabled = true;
    public static int rainSecondsPerLevel = 1200;

    private Config() {}

    public static void synchronizeConfiguration(File configFile) {
        Configuration configuration = new Configuration(configFile);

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
