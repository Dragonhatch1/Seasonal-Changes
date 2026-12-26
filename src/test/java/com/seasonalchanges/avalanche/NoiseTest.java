package com.seasonalchanges.avalanche;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NoiseTest {

    /** A slope falling east from x = 0 to flat ground at x = 20, with the same snow everywhere. */
    private static SnowGround hill(final int snow) {
        return new SnowGround() {

            @Override
            public int ground(int x, int z) {
                return 84 - Math.max(0, Math.min(20, x));
            }

            @Override
            public int snow(int x, int z) {
                return snow;
            }

            @Override
            public boolean holds(int x, int z) {
                return true;
            }

            @Override
            public boolean swallows(int x, int z) {
                return false;
            }

            @Override
            public int trunksNear(int x, int z, int radius) {
                return 0;
            }

            @Override
            public int take(int x, int z, int layers) {
                return 0;
            }

            @Override
            public int give(int x, int z, int layers) {
                return 0;
            }
        };
    }

    @Test
    public void walkingAloneNeverBuilds() {
        assertTrue(Noise.WALKING < Noise.FADE);
    }

    @Test
    public void noiseStaysInRange() {
        assertEquals(0, Noise.add(2, -Noise.FADE), 0);
        assertEquals(Noise.MAX, Noise.add(Noise.MAX, Noise.SPRINTING), 0);
    }

    @Test
    public void onlyLoudNoiseCounts() {
        assertEquals(0, Noise.loudness(Noise.LOUD), 0);
        assertEquals(1, Noise.loudness(Noise.MAX), 0);
    }

    @Test
    public void ordinaryJumpsLandSoftly() {
        assertEquals(0, Noise.landing(1.25F), 0);
        assertTrue(Noise.landing(4) > 0);
    }

    @Test
    public void findsTheSlopeAboveFromItsFoot() {
        Avalanches.Best best = Noise.above(hill(16), 30, 0, 64);
        assertNotNull(best);
        assertTrue(best.x < 20);
        assertTrue(best.score >= Avalanches.UNSTABLE);
    }

    @Test
    public void ignoresSlopesFacingAway() {
        // West of the top the ground is level, and the slope falls the other way.
        assertNull(Noise.above(hill(16), -15, 0, 64));
    }

    /** Flat ground, snowed on only where x is at least {@code from}. */
    private static SnowGround snowedFrom(final int from) {
        final SnowGround flat = hill(0);
        return new SnowGround() {

            @Override
            public int ground(int x, int z) {
                return 64;
            }

            @Override
            public int snow(int x, int z) {
                return x >= from ? 4 : 0;
            }

            @Override
            public boolean holds(int x, int z) {
                return flat.holds(x, z);
            }

            @Override
            public boolean swallows(int x, int z) {
                return flat.swallows(x, z);
            }

            @Override
            public int trunksNear(int x, int z, int radius) {
                return 0;
            }

            @Override
            public int take(int x, int z, int layers) {
                return 0;
            }

            @Override
            public int give(int x, int z, int layers) {
                return 0;
            }
        };
    }

    @Test
    public void halfTheSurroundingsNeedSnow() {
        // 15 of the 24 spots have x of 0 or more, 9 have x above 0.
        assertTrue(Noise.snowAbout(snowedFrom(0), 0, 0));
        assertFalse(Noise.snowAbout(snowedFrom(1), 0, 0));
    }

    @Test
    public void thinSnowIsLeftAlone() {
        assertNull(Noise.above(hill(2), 30, 0, 64));
        assertFalse(Noise.snowAbout(hill(0), 30, 0));
    }
}
