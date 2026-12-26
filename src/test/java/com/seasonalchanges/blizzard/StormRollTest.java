package com.seasonalchanges.blizzard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class StormRollTest {

    private static final float LAST_ROLL = Math.nextAfter(1F, 0);

    @Test
    public void lengthIsMeasuredAgainstTheConfig() {
        assertEquals(0, StormRoll.length(300, 300, 600), 0);
        assertEquals(0.5F, StormRoll.length(450, 300, 600), 0.001F);
        assertEquals(1, StormRoll.length(600, 300, 600), 0);
        // A command may ask for any length.
        assertEquals(0, StormRoll.length(10, 300, 600), 0);
        assertEquals(1, StormRoll.length(1800, 300, 600), 0);
        // Only one length allowed, or the limits the wrong way round.
        assertEquals(0.5F, StormRoll.length(300, 300, 300), 0);
        assertEquals(0.5F, StormRoll.length(600, 600, 300), 0);
    }

    @Test
    public void longStormsAreGentleAndShortOnesFierce() {
        assertEquals(5, StormRoll.windSpeed(0, 0), 0.001F);
        assertEquals(8, StormRoll.windSpeed(0, LAST_ROLL), 0.001F);
        assertEquals(1, StormRoll.windSpeed(1, 0), 0.001F);
        assertEquals(4, StormRoll.windSpeed(1, LAST_ROLL), 0.001F);
    }

    @Test
    public void strongWindBringsFastSnow() {
        assertEquals(5000, StormRoll.layerTicks(1));
        assertEquals(1000, StormRoll.layerTicks(8));
        assertEquals(3000, StormRoll.layerTicks(4.5F));
    }

    @Test
    public void everyStormStaysWithinTheLimits() {
        for (int length = 0; length <= 100; length++) {
            for (int roll = 0; roll < 100; roll++) {
                float speed = StormRoll.windSpeed(length / 100F, roll / 100F);
                assertTrue(speed >= Blizzard.MIN_WIND_SPEED && speed <= Blizzard.MAX_WIND_SPEED);
                int ticks = StormRoll.layerTicks(speed);
                assertTrue(ticks >= Blizzard.MIN_LAYER_TICKS && ticks <= Blizzard.MAX_LAYER_TICKS);
            }
        }
    }
}
