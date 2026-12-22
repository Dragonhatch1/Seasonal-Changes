package com.seasonalchanges.blizzard;

/**
 * Whether a roofed spot counts as indoors: closed on at least three sides, with nothing open towards the wind. A side
 * is
 * closed by a wall, or by a doorway no wider than two blocks. Plain Java over a floor plan at head height, so it can be
 * tested on its own.
 */
public final class Room {

    /** The floor plan at head height. */
    public interface Plan {

        boolean solid(int x, int z);

        boolean roofed(int x, int z);
    }

    /** How far off a wall or doorway may be. */
    private static final int REACH = 12;
    private static final int DOOR_WIDTH = 2;
    private static final int CLOSED_SIDES = 3;
    /** The wind blows into a side that faces within about 67 degrees of where it comes from. */
    private static final double FACING = 0.38;
    private static final int[][] SIDES = { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } };

    private Room() {}

    public static boolean indoors(Plan plan, int x, int z, double windAngle) {
        int closed = 0;
        for (int[] side : SIDES) {
            if (closed(plan, x, z, side[0], side[1])) {
                closed++;
                // The wind blows towards its angle, so a side facing the other way takes it head on.
            } else if (-(Math.cos(windAngle) * side[0] + Math.sin(windAngle) * side[1]) > FACING) {
                return false;
            }
        }
        return closed >= CLOSED_SIDES;
    }

    /** Whether a wall or a doorway is reached in the direction dx, dz before the roof runs out. */
    private static boolean closed(Plan plan, int x, int z, int dx, int dz) {
        for (int step = 1; step <= REACH; step++) {
            int atX = x + dx * step;
            int atZ = z + dz * step;
            if (plan.solid(atX, atZ)) return true;
            if (!plan.roofed(atX, atZ)) return false;
            // The opening here, measured across the way: this block and what is clear to either side of it.
            int width = 1 + clear(plan, atX, atZ, dz, dx) + clear(plan, atX, atZ, -dz, -dx);
            if (width <= DOOR_WIDTH) return true;
        }
        return false;
    }

    /** Blocks clear of anything solid beside x, z, counted only as far as it takes to outgrow a doorway. */
    private static int clear(Plan plan, int x, int z, int dx, int dz) {
        int blocks = 0;
        while (blocks < DOOR_WIDTH && !plan.solid(x + dx * (blocks + 1), z + dz * (blocks + 1))) blocks++;
        return blocks;
    }
}
