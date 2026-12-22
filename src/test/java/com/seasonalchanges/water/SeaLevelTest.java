package com.seasonalchanges.water;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SeaLevelTest {

    private static final int SURFACE_Y = 62;

    @Test
    public void normalSeaFillsItsTopBlockAndAbsorbsAbove() {
        int surface = SeaLevel.surfaceUnits(SURFACE_Y, 0);
        assertEquals(8, SeaLevel.amountAt(surface, 62));
        assertEquals(0, SeaLevel.amountAt(surface, 63));
        assertEquals(63, SeaLevel.topY(surface));
    }

    @Test
    public void partRaisedSeaHoldsAPartialBlock() {
        int surface = SeaLevel.surfaceUnits(SURFACE_Y, 3);
        assertEquals(8, SeaLevel.amountAt(surface, 62));
        assertEquals(3, SeaLevel.amountAt(surface, 63));
        assertEquals(0, SeaLevel.amountAt(surface, 64));
        assertEquals(63, SeaLevel.topY(surface));
    }

    @Test
    public void threeBlocksUpFillsThreeMoreBlocks() {
        int surface = SeaLevel.surfaceUnits(SURFACE_Y, 24);
        for (int y = 62; y <= 65; y++) assertEquals(8, SeaLevel.amountAt(surface, y));
        assertEquals(0, SeaLevel.amountAt(surface, 66));
        assertEquals(66, SeaLevel.topY(surface));
    }

    @Test
    public void twoBlocksDownEmptiesTheTopTwoBlocks() {
        int surface = SeaLevel.surfaceUnits(SURFACE_Y, -16);
        assertEquals(8, SeaLevel.amountAt(surface, 60));
        assertEquals(0, SeaLevel.amountAt(surface, 61));
        assertEquals(0, SeaLevel.amountAt(surface, 62));
        assertEquals(61, SeaLevel.topY(surface));
        assertEquals(61, SeaLevel.bottomY(SURFACE_Y, -16));
    }

    @Test
    public void partLoweredSeaLeavesAPartialTopBlock() {
        int surface = SeaLevel.surfaceUnits(SURFACE_Y, -3);
        assertEquals(5, SeaLevel.amountAt(surface, 62));
        assertEquals(62, SeaLevel.topY(surface));
        assertEquals(62, SeaLevel.bottomY(SURFACE_Y, -3));
    }

    @Test
    public void bottomStaysAtNormalSurfaceWhenRaised() {
        assertEquals(62, SeaLevel.bottomY(SURFACE_Y, 0));
        assertEquals(62, SeaLevel.bottomY(SURFACE_Y, 24));
    }

    @Test
    public void describesUnitsAsBlocks() {
        assertEquals("0", SeaLevel.describe(0));
        assertEquals("3", SeaLevel.describe(24));
        assertEquals("2 5/8", SeaLevel.describe(21));
        assertEquals("1/8", SeaLevel.describe(1));
        assertEquals("-1 1/8", SeaLevel.describe(-9));
    }

    @Test
    public void bankedRunoffIsCappedBothWays() {
        assertEquals(30, SeaLevel.bank(10, 20, 100));
        assertEquals(100, SeaLevel.bank(90, 5000, 100));
        assertEquals(-800, SeaLevel.bank(0, -5000, 100));
    }
}
