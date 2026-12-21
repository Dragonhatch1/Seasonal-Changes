package com.seasonalchanges.water;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class VanillaWaterTest {

    @Test
    public void metadataRoundTrips() {
        assertEquals(8, VanillaWater.unitsFromMeta(0));
        assertEquals(1, VanillaWater.unitsFromMeta(7));
        assertEquals(8, VanillaWater.unitsFromMeta(8));
        for (int units = 1; units <= 8; units++) {
            assertEquals(units, VanillaWater.unitsFromMeta(VanillaWater.metaFromUnits(units)));
        }
    }
}
