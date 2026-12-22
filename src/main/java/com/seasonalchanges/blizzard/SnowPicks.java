package com.seasonalchanges.blizzard;

import java.util.ArrayDeque;

import com.seasonalchanges.water.RainSchedule;

/**
 * Columns due for snowfall or melting, oldest first. What a tick has no time for waits here for the next one, rather
 * than being missed until the schedule comes round again. Plain Java, so it can be tested on its own.
 */
final class SnowPicks {

    /** Picks that fell due together in one chunk: from start up to, not including, end. */
    static final class Batch {

        final int chunkX;
        final int chunkZ;
        final int start;
        final int end;

        Batch(int chunkX, int chunkZ, int start, int end) {
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
            this.start = start;
            this.end = end;
        }
    }

    /** Picks in one pass over a chunk: one for each column. */
    private static final int PASS = 256;

    private final ArrayDeque<Batch> batches = new ArrayDeque<Batch>();
    private int picks;
    private long lastTime;

    /** Call first each tick. Forgets what was left when the snow last stopped falling or melting. */
    void begin(long time) {
        if (time < lastTime || time > lastTime + 1) clear();
        lastTime = time;
    }

    /** Adds what falls due in this chunk on this tick. */
    void add(int chunkX, int chunkZ, long time, int interval) {
        // The same stagger as rain, so chunks do not all update on the same tick.
        int offset = (chunkX * 7919 + chunkZ * 104729) & 0x7FFFFFFF;
        long phase = (time + offset) % interval;
        int start = RainSchedule.start(phase, interval);
        int end = RainSchedule.end(phase, interval);
        if (start >= end) return;
        batches.add(new Batch(chunkX, chunkZ, start, end));
        picks += end - start;
    }

    /**
     * Drops the oldest beyond one pass over this many chunks, or an interval too short to keep up with would pile up.
     */
    void trim(int chunks) {
        while (picks > chunks * PASS) next();
    }

    boolean isEmpty() {
        return batches.isEmpty();
    }

    /** Takes the oldest batch, or null if there is none. */
    Batch next() {
        Batch batch = batches.poll();
        if (batch != null) picks -= batch.end - batch.start;
        return batch;
    }

    private void clear() {
        batches.clear();
        picks = 0;
    }
}
