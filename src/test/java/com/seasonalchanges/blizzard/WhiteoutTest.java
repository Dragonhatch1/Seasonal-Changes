package com.seasonalchanges.blizzard;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class WhiteoutTest {

    private static final float EXACT = 0.001F;

    @Test
    public void openSpotSeesItAllAndCavesNone() {
        assertEquals(1, Whiteout.open(0, 15), EXACT);
        assertEquals(0.5F, Whiteout.open(0.5F, 15), EXACT);
        assertEquals(0.15F, Whiteout.open(1, 15), EXACT);
        assertEquals(0, Whiteout.open(0.5F, 0), EXACT);
    }

    @Test
    public void shelterThinsTheFogLessThanTheWind() {
        assertEquals(1, Whiteout.fog(0, 15), EXACT);
        assertEquals(0.6F, Whiteout.fog(0.5F, 15), EXACT);
        assertEquals(0.6F, Whiteout.fog(1, 15), EXACT);
        assertEquals(0.3F, Whiteout.fog(1, 4), EXACT);
        assertEquals(0, Whiteout.fog(1, 0), EXACT);
    }

    @Test
    public void fogRunsFromVanillaToTheConfiguredDistance() {
        assertEquals(192, Whiteout.fogEnd(192, 16, 0), EXACT);
        assertEquals(16, Whiteout.fogEnd(192, 16, 1), EXACT);
        assertEquals(144, Whiteout.fogStart(144, 192, 192, 0), EXACT);
        assertEquals(2, Whiteout.fogStart(144, 192, 16, 1), EXACT);
        // The sky's fog starts at the player and stays there.
        assertEquals(0, Whiteout.fogStart(0, 192, 16, 1), EXACT);
    }

    @Test
    public void fogIsNeverPushedFarther() {
        assertEquals(8, Whiteout.fogEnd(8, 16, 1), EXACT);
        assertEquals(0.4F, Whiteout.fogStart(0.4F, 8, 8, 1), EXACT);
    }

    @Test
    public void approachStopsAtTheTarget() {
        assertEquals(0.5F, Whiteout.approach(0.4F, 1, 0.1F), EXACT);
        assertEquals(1, Whiteout.approach(0.95F, 1, 0.1F), EXACT);
        assertEquals(0, Whiteout.approach(0.05F, 0, 0.1F), EXACT);
    }
}
