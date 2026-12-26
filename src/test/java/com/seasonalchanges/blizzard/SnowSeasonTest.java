package com.seasonalchanges.blizzard;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SnowSeasonTest {

    @Test
    public void sleepingCountsTowardsTheWaitForWeather() {
        assertEquals(38500, SnowSeason.waitAfter(50000, 0, false, 11500));
        // Due during the night: it comes on waking.
        assertEquals(1, SnowSeason.waitAfter(5000, 0, false, 11500));
        // The time is locked, so nothing was skipped.
        assertEquals(50000, SnowSeason.waitAfter(50000, 0, false, 0));
    }

    @Test
    public void sleepingStillEndsAStorm() {
        assertEquals(0, SnowSeason.waitAfter(9000, 0, true, 11500));
    }

    @Test
    public void ordinaryCountingIsLeftAlone() {
        assertEquals(49999, SnowSeason.waitAfter(50000, 49999, false, 1));
        assertEquals(0, SnowSeason.waitAfter(1, 0, false, 1));
        assertEquals(20000, SnowSeason.waitAfter(0, 20000, false, 1));
    }
}
