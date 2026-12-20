package com.seasonalcycle.water;

/** Spreads rain evenly: every column of a chunk is picked exactly once per interval. */
public final class RainSchedule {

    private static final int COLUMNS = 256;
    /** Caps rain at just under 30 blocks per second across the world: one chunk's worth every 171 ticks. */
    private static final int MIN_TICKS_PER_LOADED_CHUNK = 171;
    /** The stretched interval moves in one-minute steps so it stays steady as chunks load and unload. */
    private static final int STEP = 1200;

    private RainSchedule() {}

    /** The configured interval, stretched when there are too many chunks to cover that quickly. */
    public static int interval(int configured, int loadedChunks) {
        int needed = loadedChunks * MIN_TICKS_PER_LOADED_CHUNK;
        if (needed <= configured) return configured;

        return (needed + STEP - 1) / STEP * STEP;
    }

    /** First pick for this tick. Picks run from here up to, not including, {@link #end}. */
    public static int start(long phase, int interval) {
        return (int) (phase * COLUMNS / interval);
    }

    public static int end(long phase, int interval) {
        return (int) ((phase + 1) * COLUMNS / interval);
    }

    /** Scatters consecutive picks across the chunk. Returns x in the low four bits and z above them. */
    public static int column(int pick) {
        return (pick * 97 + 31) & (COLUMNS - 1);
    }
}
