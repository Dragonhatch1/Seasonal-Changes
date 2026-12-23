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

    /** Floors of a level beach with a square wall of this height on it, dry ground inside. */
    private static int[] walled(int wallTop) {
        int[] floors = new int[48 * 48];
        java.util.Arrays.fill(floors, 63);
        for (int i = 16; i <= 32; i++) {
            for (int cell : new int[] { 16 * 48 + i, 32 * 48 + i, i * 48 + 16, i * 48 + 32 }) floors[cell] = wallTop;
        }
        return floors;
    }

    @Test
    public void wallKeepsTheSeaOutUpToItsTop() {
        int[] levels = SpillHeights.compute(walled(67), 48);
        int inside = levels[24 * 48 + 24];
        int outside = levels[5 * 48 + 5];
        assertTrue(SeaLevel.keepsOut(inside, SeaLevel.surfaceUnits(SURFACE_Y, 1)));
        assertTrue(SeaLevel.keepsOut(inside, SeaLevel.surfaceUnits(SURFACE_Y, 32)));
        assertFalse(SeaLevel.keepsOut(inside, SeaLevel.surfaceUnits(SURFACE_Y, 33)));
        assertFalse(SeaLevel.keepsOut(outside, SeaLevel.surfaceUnits(SURFACE_Y, 1)));
    }

    @Test
    public void gapInTheWallLetsTheSeaIn() {
        int[] floors = walled(67);
        floors[16 * 48 + 24] = 63;
        int inside = SpillHeights.compute(floors, 48)[24 * 48 + 24];
        assertFalse(SeaLevel.keepsOut(inside, SeaLevel.surfaceUnits(SURFACE_Y, 1)));
    }

    @Test
    public void chunkWithoutRimsKeepsNothingOut() {
        assertFalse(SeaLevel.keepsOut(0, 0));
        assertFalse(SeaLevel.keepsOut(0, SeaLevel.surfaceUnits(SURFACE_Y, 0)));
    }

    @Test
    public void noticesOnlyColumnsThatOpened() {
        int surface = SeaLevel.surfaceUnits(SURFACE_Y, 8);
        byte[] low = { 63, 63 };
        byte[] high = { 63, (byte) 200 };
        assertTrue(SeaLevel.opened(high, low, surface));
        assertFalse(SeaLevel.opened(low, high, surface));
        assertFalse(SeaLevel.opened(high, high, surface));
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
