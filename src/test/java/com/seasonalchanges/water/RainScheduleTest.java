package com.seasonalchanges.water;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RainScheduleTest {

    @Test
    public void everyColumnIsRainedOnOncePerInterval() {
        for (int interval : new int[] { 20, 255, 256, 6000 }) {
            int[] hits = new int[256];
            for (long phase = 0; phase < interval; phase++) {
                for (int pick = RainSchedule.start(phase, interval); pick < RainSchedule.end(phase, interval); pick++) {
                    hits[RainSchedule.column(pick)]++;
                }
            }
            for (int count : hits) assertEquals(1, count);
        }
    }

    @Test
    public void picksLandInWholeBatches() {
        for (int interval : new int[] { 20, 255, 256, 6000 }) {
            for (long phase = 0; phase < interval; phase++) {
                int start = RainSchedule.start(phase, interval);
                int end = RainSchedule.end(phase, interval);
                assertEquals(0, start % RainSchedule.DROPS_PER_BATCH);
                assertEquals(0, end % RainSchedule.DROPS_PER_BATCH);
            }
        }
    }

    @Test
    public void batchIsSpreadAcrossTheChunk() {
        boolean[] rows = new boolean[16];
        for (int pick = 0; pick < RainSchedule.DROPS_PER_BATCH; pick++) {
            rows[RainSchedule.column(pick) & 15] = true;
        }
        for (boolean row : rows) assertTrue(row);
    }

    @Test
    public void intervalStretchesWhenManyChunksAreLoaded() {
        assertEquals(600, RainSchedule.interval(600, 3));
        assertEquals(51600, RainSchedule.interval(600, 600));
        assertEquals(120000, RainSchedule.interval(120000, 600));
    }
}
