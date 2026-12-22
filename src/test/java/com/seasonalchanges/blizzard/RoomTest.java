package com.seasonalchanges.blizzard;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RoomTest {

    private static final double EAST = 0;
    private static final double SOUTH = Math.PI / 2;
    private static final double WEST = Math.PI;
    private static final double NORTH = -Math.PI / 2;

    /**
     * Rows run north to south, columns west to east. '#' is wall, '.' is floor under the roof, 'P' the player, and a
     * space is open ground.
     */
    private static boolean indoors(double wind, final String... rows) {
        Room.Plan plan = new Room.Plan() {

            private char at(int x, int z) {
                return z < 0 || z >= rows.length || x < 0 || x >= rows[z].length() ? ' ' : rows[z].charAt(x);
            }

            @Override
            public boolean solid(int x, int z) {
                return at(x, z) == '#';
            }

            @Override
            public boolean roofed(int x, int z) {
                return at(x, z) != ' ';
            }
        };
        for (int z = 0; z < rows.length; z++) {
            int x = rows[z].indexOf('P');
            if (x >= 0) return Room.indoors(plan, x, z, wind);
        }
        throw new AssertionError("no player");
    }

    @Test
    public void aDoorwayTowardsTheWindStaysIndoors() {
        // Wind blowing south comes in from the north, through the door.
        assertTrue(indoors(SOUTH, "###.###", "#.....#", "#..P..#", "#.....#", "#######"));
        assertTrue(indoors(SOUTH, "###..##", "#.....#", "#..P..#", "#.....#", "#######"));
    }

    @Test
    public void doorsAtBothEndsStayIndoors() {
        assertTrue(indoors(SOUTH, "###.###", "#.....#", "#..P..#", "#.....#", "###.###"));
    }

    @Test
    public void anOpenSideTowardsTheWindIsNotIndoors() {
        String[] shed = { "#...#", "#...#", "#.P.#", "#...#", "#####" };
        assertFalse(indoors(SOUTH, shed));
        assertTrue(indoors(NORTH, shed));
        assertTrue(indoors(EAST, shed));
        assertTrue(indoors(WEST, shed));
    }

    @Test
    public void aRoofOnPostsOrTwoWallsIsNotIndoors() {
        assertFalse(indoors(SOUTH, "#...#", ".....", "..P..", ".....", "#...#"));
        assertFalse(indoors(NORTH, "#####", "#....", "#.P..", "#....", "#...."));
    }
}
