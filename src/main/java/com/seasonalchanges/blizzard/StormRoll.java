package com.seasonalchanges.blizzard;

/**
 * What a new blizzard is like. Its length is rolled first, its wind speed to suit the length, and its snow follows from
 * the speed: short storms are fierce and long ones gentle. Plain Java, so it can be tested on its own.
 */
final class StormRoll {

    /** The middle of the wind speeds the shortest and the longest storms roll, and how far either side they go. */
    private static final float SHORTEST_SPEED = 6.5F;
    private static final float LONGEST_SPEED = 2.5F;
    private static final float SPREAD = 1.5F;

    private StormRoll() {}

    /**
     * How long a storm is for the lengths in the config: 0 for the shortest or less, 1 for the longest or more. Halfway
     * where the config allows only one length.
     */
    static float length(int seconds, int minSeconds, int maxSeconds) {
        if (seconds < minSeconds) return 0;
        if (seconds > Math.max(minSeconds, maxSeconds)) return 1;
        return maxSeconds <= minSeconds ? 0.5F : (seconds - minSeconds) / (float) (maxSeconds - minSeconds);
    }

    /**
     * The wind speed of a storm.
     *
     * @param length how long it is, from {@link #length}
     * @param roll   a random number from 0 up to 1
     */
    static float windSpeed(float length, float roll) {
        float middle = SHORTEST_SPEED + (LONGEST_SPEED - SHORTEST_SPEED) * length;
        return middle + (roll * 2 - 1) * SPREAD;
    }

    /** Ticks between snow layers at this wind speed: the fastest at the highest speed, the slowest at the lowest. */
    static int layerTicks(float windSpeed) {
        float strong = (windSpeed - Blizzard.MIN_WIND_SPEED) / (Blizzard.MAX_WIND_SPEED - Blizzard.MIN_WIND_SPEED);
        return Math.round(Blizzard.MAX_LAYER_TICKS - strong * (Blizzard.MAX_LAYER_TICKS - Blizzard.MIN_LAYER_TICKS));
    }
}
