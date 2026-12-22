package com.seasonalchanges;

/**
 * The time of year. PLACEHOLDER until the mod has a season clock: winter is whatever the config says. Everything that
 * depends on the season asks here, so the clock only has to replace this class.
 */
public final class Season {

    private Season() {}

    public static boolean isWinter() {
        return Config.seasonWinter;
    }
}
