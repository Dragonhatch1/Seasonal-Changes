package com.seasonalchanges.blizzard;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ShelterTest {

    private static final int HEAD = 65;

    /** Ground that stands up to this height from this far west of the origin, and open everywhere else. */
    private static boolean blocked(final int distance, final int top) {
        Shelter.Terrain terrain = new Shelter.Terrain() {

            @Override
            public boolean solid(int x, int y, int z) {
                return x <= -distance && y <= top;
            }
        };
        // The wind blows east, so upwind is west.
        return Shelter.blocked(terrain, 0.5, HEAD, 0.5, -1, 0);
    }

    @Test
    public void wallCloseByStopsTheWind() {
        assertTrue(blocked(1, HEAD));
        assertTrue(blocked(4, HEAD));
        assertFalse(blocked(5, HEAD));
        assertFalse(blocked(1, HEAD - 1));
    }

    @Test
    public void mountainFurtherOffStopsTheWind() {
        assertTrue(blocked(20, HEAD + 10));
        assertTrue(blocked(64, HEAD + 16));
    }

    @Test
    public void lowOrDistantGroundDoesNot() {
        assertFalse(blocked(20, HEAD));
        assertFalse(blocked(70, HEAD + 30));
    }
}
