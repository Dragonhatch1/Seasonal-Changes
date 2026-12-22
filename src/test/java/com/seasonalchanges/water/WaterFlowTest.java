package com.seasonalchanges.water;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Random;

import org.junit.Test;

public class WaterFlowTest {

    private static final int MAX = 8;

    /** A stone box; positions outside it are blocked. */
    private static class Box implements WaterGrid {

        final int[][][] cells;
        int changes;
        /** The last jump reported, as from x, y, z and to x, y, z. */
        int[] jump;

        @Override
        public void jumped(int fromX, int fromY, int fromZ, int toX, int toY, int toZ) {
            jump = new int[] { fromX, fromY, fromZ, toX, toY, toZ };
        }

        /** Positions holding something like a torch. */
        int fragileX = -1;

        @Override
        public int minimumEntry(int x, int y, int z) {
            return x == fragileX ? 2 : 1;
        }

        Box(int width, int height, int depth) {
            cells = new int[width][height][depth];
        }

        @Override
        public int amount(int x, int y, int z) {
            if (x < 0 || y < 0 || z < 0) return -1;
            if (x >= cells.length || y >= cells[0].length || z >= cells[0][0].length) return -1;
            return cells[x][y][z] < 0 ? -1 : cells[x][y][z];
        }

        @Override
        public void setAmount(int x, int y, int z, int amount) {
            assertTrue("amount out of range: " + amount, amount >= 0 && amount <= MAX);
            assertTrue("wrote into a wall", amount(x, y, z) >= 0);
            if (cells[x][y][z] != amount) changes++;
            cells[x][y][z] = amount;
        }

        int total() {
            int total = 0;
            for (int[][] plane : cells) for (int[] row : plane) for (int value : row) if (value > 0) total += value;
            return total;
        }

        /** Updates every cell until a full pass changes nothing. */
        void settle() {
            Random random = new Random(1);
            for (int pass = 0; pass < 2000; pass++) {
                int before = changes;
                for (int x = 0; x < cells.length; x++) {
                    for (int y = 0; y < cells[0].length; y++) {
                        for (int z = 0; z < cells[0][0].length; z++) {
                            WaterFlow.update(this, x, y, z, MAX, 8, random);
                        }
                    }
                }
                if (before == changes) return;
            }
            throw new AssertionError("water never came to rest");
        }
    }

    @Test
    public void onlyDeeperWaterEntersFragileSpots() {
        Box box = new Box(2, 1, 1);
        box.fragileX = 1;
        box.cells[0][0][0] = 3;
        box.settle();
        assertEquals(0, box.cells[1][0][0]);
        assertEquals(0, WaterFlow.pour(box, 1, 0, 0, 1, MAX));

        box.cells[0][0][0] = 4;
        box.settle();
        assertEquals(2, box.cells[1][0][0]);
    }

    @Test
    public void aFragileSpotBelowIsNotSomewhereToFall() {
        // Like a film over grass or torches: open below, but too shallow to wash them away.
        Box box = new Box(4, 2, 1) {

            @Override
            public int minimumEntry(int x, int y, int z) {
                return y == 0 ? 2 : 1;
            }
        };
        box.cells[0][1][0] = 1;
        box.settle();
        assertEquals(1, box.cells[0][1][0]);
        assertEquals(0, box.changes);
    }

    @Test
    public void thinFilmRunsToADistantDrop() {
        Box box = new Box(6, 2, 1);
        for (int x = 0; x < 5; x++) box.cells[x][0][0] = -1;
        box.cells[0][1][0] = 1;
        box.settle();
        assertEquals(1, box.cells[5][0][0]);
    }

    @Test
    public void deepWaterPoursOverAnEdgeInOneMoveAndLeavesAFilm() {
        Box box = new Box(2, 2, 1);
        box.cells[0][0][0] = -1;
        box.cells[0][1][0] = 8;
        WaterFlow.update(box, 0, 1, 0, MAX, 8, new Random(1));
        assertEquals(1, box.cells[0][1][0]);
        assertEquals(0, box.cells[1][1][0]);
        assertEquals(7, box.cells[1][0][0]);
        assertEquals(2, box.changes);

        box.settle();
        assertEquals(8, box.cells[1][0][0]);
        assertEquals(0, box.cells[0][1][0]);
    }

    @Test
    public void pouringOverAnEdgeOnlyFillsTheRoomBelow() {
        Box box = new Box(2, 2, 1);
        box.cells[0][0][0] = -1;
        box.cells[0][1][0] = 8;
        box.cells[1][0][0] = 5;
        WaterFlow.update(box, 0, 1, 0, MAX, 8, new Random(1));
        assertEquals(5, box.cells[0][1][0]);
        assertEquals(8, box.cells[1][0][0]);
    }

    @Test
    public void waterRunsDownStairsAndComesToRest() {
        Box box = new Box(12, 13, 6);
        for (int x = 0; x < 12; x++) {
            for (int y = 0; y < 11 - x; y++) for (int z = 0; z < 6; z++) box.cells[x][y][z] = -1;
        }
        for (int z = 0; z < 6; z++) box.cells[0][11][z] = 8;
        box.settle();
        assertEquals(48, box.total());
        int bottom = 0;
        for (int z = 0; z < 6; z++) bottom += box.cells[11][0][z];
        assertEquals(48, bottom);
    }

    @Test
    public void onlyFilmThatPassesOverBlocksReportsAJump() {
        Box box = new Box(4, 2, 1);
        for (int x = 0; x < 3; x++) box.cells[x][0][0] = -1;
        box.cells[2][1][0] = 1;
        WaterFlow.update(box, 2, 1, 0, MAX, 8, new Random(1));
        assertNull(box.jump);

        box.cells[0][1][0] = 1;
        WaterFlow.update(box, 0, 1, 0, MAX, 8, new Random(1));
        assertArrayEquals(new int[] { 0, 1, 0, 3, 1, 0 }, box.jump);
    }

    @Test
    public void dripLandsInOneMove() {
        Box box = new Box(1, 10, 1);
        box.cells[0][9][0] = 2;
        WaterFlow.update(box, 0, 9, 0, MAX, 8, new Random(1));
        assertEquals(2, box.cells[0][0][0]);
        assertEquals(2, box.changes);
        assertArrayEquals(new int[] { 0, 8, 0, 0, 0, 0 }, box.jump);
    }

    @Test
    public void dripFillsWaterItLandsOn() {
        Box box = new Box(1, 10, 1);
        box.cells[0][0][0] = 7;
        box.cells[0][9][0] = 2;
        WaterFlow.update(box, 0, 9, 0, MAX, 8, new Random(1));
        assertEquals(8, box.cells[0][0][0]);
        assertEquals(1, box.cells[0][1][0]);
        assertEquals(9, box.total());
    }

    @Test
    public void thickWaterStillFallsBlockByBlock() {
        Box box = new Box(1, 10, 1);
        box.cells[0][9][0] = 3;
        WaterFlow.update(box, 0, 9, 0, MAX, 8, new Random(1));
        assertEquals(3, box.cells[0][8][0]);
    }

    @Test
    public void filmDrainsStraightToTheBottomOfADrop() {
        Box box = new Box(2, 6, 1);
        for (int y = 0; y < 5; y++) box.cells[0][y][0] = -1;
        box.cells[0][5][0] = 1;
        WaterFlow.update(box, 0, 5, 0, MAX, 8, new Random(1));
        assertEquals(1, box.cells[1][0][0]);
        assertEquals(2, box.changes);
    }

    @Test
    public void pouringAddsToWaterAndStacksUpwards() {
        Box box = new Box(1, 3, 1);
        box.cells[0][0][0] = 5;
        assertEquals(8, WaterFlow.pour(box, 0, 0, 0, 8, MAX));
        assertEquals(8, box.cells[0][0][0]);
        assertEquals(5, box.cells[0][1][0]);
    }

    @Test
    public void bucketsFillA2x2PoolWithoutRisingAboveIt() {
        Box box = new Box(2, 2, 2);
        for (int bucket = 0; bucket < 4; bucket++) {
            assertEquals(8, WaterFlow.fill(box, 0, 0, 0, 8, MAX, 8, true));
            box.settle();
            for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) assertEquals(0, box.cells[x][1][z]);
        }
        assertEquals(32, box.total());
    }

    @Test
    public void bucketGoesSidewaysBeforeUp() {
        Box box = new Box(2, 2, 1);
        box.cells[0][0][0] = 5;
        assertEquals(8, WaterFlow.fill(box, 0, 0, 0, 8, MAX, 8, true));
        assertEquals(8, box.cells[0][0][0]);
        assertEquals(5, box.cells[1][0][0]);
        assertEquals(0, box.cells[0][1][0]);
    }

    @Test
    public void bucketStacksUpwardsOnceTheLevelIsFull() {
        Box box = new Box(2, 2, 1);
        box.cells[0][0][0] = 8;
        box.cells[1][0][0] = 5;
        assertEquals(8, WaterFlow.fill(box, 0, 0, 0, 8, MAX, 8, true));
        assertEquals(8, box.cells[1][0][0]);
        assertEquals(5, box.cells[0][1][0]);
    }

    @Test
    public void countingAFillChangesNothing() {
        Box box = new Box(2, 1, 1);
        box.cells[0][0][0] = 5;
        assertEquals(11, WaterFlow.fill(box, 0, 0, 0, 20, MAX, 8, false));
        assertEquals(0, box.changes);
    }

    @Test
    public void fullBlockNextToEmptyOneSplitsEvenly() {
        Box box = new Box(2, 1, 1);
        box.cells[0][0][0] = 8;
        box.settle();
        assertEquals(4, box.cells[0][0][0]);
        assertEquals(4, box.cells[1][0][0]);
    }

    @Test
    public void waterFallsBeforeSpreading() {
        Box box = new Box(3, 3, 1);
        box.cells[1][2][0] = 8;
        box.settle();
        assertEquals(8, box.total());
        for (int x = 0; x < 3; x++) {
            assertEquals(0, box.cells[x][1][0]);
            assertEquals(0, box.cells[x][2][0]);
        }
    }

    @Test
    public void pouredColumnLevelsOutWithoutSlopes() {
        Box box = new Box(6, 8, 1);
        for (int y = 0; y < 8; y++) box.cells[0][y][0] = 8;
        box.settle();
        assertEquals(64, box.total());

        int low = MAX;
        int high = 0;
        for (int x = 0; x < 6; x++) {
            low = Math.min(low, box.cells[x][1][0]);
            high = Math.max(high, box.cells[x][1][0]);
            assertEquals(MAX, box.cells[x][0][0]);
        }
        assertTrue("surface is sloped: " + low + " to " + high, high - low <= 1);
    }

    @Test
    public void largeFloorConservesWaterAndComesToRest() {
        Box box = new Box(20, 10, 20);
        for (int y = 0; y < 10; y++) {
            for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) box.cells[x][y][z] = 8;
        }
        box.settle();
        assertEquals(720, box.total());
    }
}
