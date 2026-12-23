package com.seasonalchanges.blizzard;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ColdMeterTest {

    private static final float EXACT = 0.01F;

    @Test
    public void freezesInTheConfiguredTime() {
        float meter = 0;
        for (int second = 0; second < 90; second++) {
            meter = ColdMeter.next(meter, ColdMeter.gain(1, 1, 0, false, 90), false);
        }
        assertEquals(ColdMeter.MAX, meter, EXACT);
    }

    @Test
    public void leatherSlowsButNeverStopsItAndWetDoublesIt() {
        float bare = ColdMeter.gain(1, 1, 0, false, 100);
        assertEquals(1, bare, EXACT);
        assertEquals(0.8F, ColdMeter.gain(1, 1, 1, false, 100), EXACT);
        assertEquals(0.2F, ColdMeter.gain(1, 1, 4, false, 100), EXACT);
        assertEquals(2, ColdMeter.gain(1, 1, 0, true, 100), EXACT);
        assertEquals(0.5F, ColdMeter.gain(1, 0.5F, 0, false, 100), EXACT);
    }

    @Test
    public void fallsOutOfTheColdAndFasterByAFire() {
        assertEquals(48, ColdMeter.next(50, 0, false), EXACT);
        assertEquals(40, ColdMeter.next(50, 0, true), EXACT);
        assertEquals(0, ColdMeter.next(1, 0, true), EXACT);
        assertEquals(51, ColdMeter.next(50, 1, false), EXACT);
    }

    @Test
    public void aFireIsWeighedAgainstTheStorm() {
        assertEquals(49.5F, ColdMeter.next(50, 1, true), EXACT);
        assertEquals(51.5F, ColdMeter.next(50, 3, true), EXACT);
        assertEquals(0, ColdMeter.next(0, 1, true), EXACT);
    }

    @Test
    public void shelterAndCavesKeepTheStormOut() {
        assertEquals(1, ColdMeter.exposure(0, 15), EXACT);
        assertEquals(0.5F, ColdMeter.exposure(0.5F, 15), EXACT);
        assertEquals(0, ColdMeter.exposure(1, 15), EXACT);
        assertEquals(0, ColdMeter.exposure(0.5F, 0), EXACT);
    }
}
