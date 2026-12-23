package com.seasonalchanges.water;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;

import org.junit.Test;

public class SpillHeightsTest {

    /** Void worlds: every column drains at the bottom of the world. */
    @Test
    public void emptyColumnsHoldNothing() {
        for (int level : SpillHeights.compute(new int[48 * 48], 48)) assertEquals(0, level);
    }

    private static final int WIDTH = 7;

    private static int[] flat(int floor) {
        int[] floors = new int[WIDTH * WIDTH];
        Arrays.fill(floors, floor);
        return floors;
    }

    private static void set(int[] floors, int x, int z, int floor) {
        floors[z * WIDTH + x] = floor;
    }

    private static int level(int[] levels, int x, int z) {
        return levels[z * WIDTH + x];
    }

    @Test
    public void flatGroundHoldsNothing() {
        int[] floors = flat(50);
        int[] levels = SpillHeights.compute(floors, WIDTH);
        for (int i = 0; i < floors.length; i++) assertEquals(floors[i], levels[i]);
    }

    @Test
    public void bowlFillsToItsLowestRim() {
        int[] floors = flat(45);
        // A ring of rim at 56 around (3, 3), with one lower notch at 54.
        for (int x = 2; x <= 4; x++) {
            for (int z = 2; z <= 4; z++) set(floors, x, z, 56);
        }
        set(floors, 4, 3, 54);
        set(floors, 3, 3, 50);

        int[] levels = SpillHeights.compute(floors, WIDTH);
        assertEquals(54, level(levels, 3, 3));
        assertEquals(45, level(levels, 0, 0));
    }

    @Test
    public void dipOpenToTheEdgeDrains() {
        int[] floors = flat(56);
        // A channel from the middle out to the edge, all at 50.
        for (int x = 0; x <= 3; x++) set(floors, x, 3, 50);

        int[] levels = SpillHeights.compute(floors, WIDTH);
        assertEquals(50, level(levels, 3, 3));
    }

    @Test
    public void deepPitBehindARimHoldsWaterToTheRim() {
        int[] floors = flat(40);
        for (int x = 2; x <= 4; x++) {
            for (int z = 2; z <= 4; z++) set(floors, x, z, 55);
        }
        set(floors, 3, 3, 30);

        int[] levels = SpillHeights.compute(floors, WIDTH);
        assertEquals(55, level(levels, 3, 3));
    }
}
