package com.seasonalchanges.water;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import net.minecraft.nbt.NBTTagCompound;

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
        // The full block below the empty top one is the surface, so it has to belong to the sea.
        assertEquals(60, SeaLevel.bottomY(SURFACE_Y, -16));
        assertEquals(61, SeaLevel.bottomY(SURFACE_Y, -8));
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
    public void seaAlwaysHoldsItsOwnTopWater() {
        for (int level = -496; level <= 64; level++) {
            int surface = SeaLevel.surfaceUnits(SURFACE_Y, level);
            assertTrue("level " + level, SeaLevel.amountAt(surface, SeaLevel.bottomY(SURFACE_Y, level)) > 0);
        }
        assertEquals(0, SeaLevel.bottomY(SURFACE_Y, -504));
    }

    @Test
    public void aRimAboveTheSeaMakesALake() {
        // Holds water up to the top of y = 62.
        assertFalse(SeaLevel.isLake(63, SeaLevel.surfaceUnits(SURFACE_Y, 0)));
        assertTrue(SeaLevel.isLake(63, SeaLevel.surfaceUnits(SURFACE_Y, -1)));
        assertTrue(SeaLevel.isLake(63, SeaLevel.surfaceUnits(SURFACE_Y, -16)));
        assertFalse(SeaLevel.isLake(61, SeaLevel.surfaceUnits(SURFACE_Y, -16)));
    }

    @Test
    public void remembersEveryLevelAChunkWasPartlyBroughtTo() {
        int[] range = SeaLevel.widen(null, 64);
        assertArrayEquals(new int[] { 64, 64 }, range);
        range = SeaLevel.widen(range, 0);
        range = SeaLevel.widen(range, -8);
        range = SeaLevel.widen(range, 16);
        assertArrayEquals(new int[] { -8, 64 }, range);
    }

    @Test
    public void runoffWaitIsSaved() {
        SeaLevel.Data data = new SeaLevel.Data("test");
        data.ticksSinceRunoff = 1234;
        NBTTagCompound tag = new NBTTagCompound();
        data.writeToNBT(tag);
        SeaLevel.Data restored = new SeaLevel.Data("test");
        restored.readFromNBT(tag);
        assertEquals(1234, restored.ticksSinceRunoff);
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
