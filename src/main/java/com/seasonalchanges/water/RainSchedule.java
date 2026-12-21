package com.seasonalchanges.water;

/**
 * Spreads rain evenly: every column of a chunk is picked exactly once per interval. Picks come in batches of scattered
 * columns that land on the same tick, so the client redraws a chunk once per batch instead of once per drop.
 */
public final class RainSchedule {

    private static final int COLUMNS = 256;
    /** Columns of one chunk rained on together. Divides {@link #COLUMNS}. */
    static final int DROPS_PER_BATCH = 16;
    /** Caps rain at just under 60 blocks per second across the world: one chunk's worth every 86 ticks. */
    private static final int MIN_TICKS_PER_LOADED_CHUNK = 86;
    /** The stretched interval moves in one-minute steps so it stays steady as chunks load and unload. */
    private static final int STEP = 1200;

    private RainSchedule() {}

    /**
     * The configured interval, stretched when there are too many chunks to cover that quickly. Optional: see Config.
     */
    public static int interval(int configured, int loadedChunks) {
        int needed = loadedChunks * MIN_TICKS_PER_LOADED_CHUNK;
        if (needed <= configured) return configured;

        return (needed + STEP - 1) / STEP * STEP;
    }

    /** First pick for this tick. Picks run from here up to, not including, {@link #end}. */
    public static int start(long phase, int interval) {
        return batchStart(phase, interval);
    }

    public static int end(long phase, int interval) {
        return batchStart(phase + 1, interval);
    }

    /** Rounds the even spread down to whole batches, so a batch only lands on the tick its last pick falls due. */
    private static int batchStart(long phase, int interval) {
        return (int) (phase * COLUMNS / interval) / DROPS_PER_BATCH * DROPS_PER_BATCH;
    }

    /** Scatters consecutive picks across the chunk. Returns x in the low four bits and z above them. */
    public static int column(int pick) {
        return (pick * 97 + 31) & (COLUMNS - 1);
    }
}
