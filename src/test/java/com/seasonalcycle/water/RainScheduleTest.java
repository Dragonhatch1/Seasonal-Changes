package com.seasonalcycle.water;

import static org.junit.Assert.assertEquals;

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
    public void intervalStretchesWhenManyChunksAreLoaded() {
        assertEquals(600, RainSchedule.interval(600, 60));
        assertEquals(6000, RainSchedule.interval(600, 600));
        assertEquals(12000, RainSchedule.interval(12000, 600));
    }
}
