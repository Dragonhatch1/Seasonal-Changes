package com.seasonalchanges.water;

import java.util.Arrays;

/**
 * Finds water trapped behind rims. Given the floor of each column in a square window, works out for each column the
 * highest water level it can hold before spilling over the lowest rim on its way to the window's edge. Every edge
 * column is taken to drain, so only basins wholly inside the window count as trapped.
 * <p>
 * Heights are in blocks: a floor of h means water can stand from y = h up, and a level of v means water fills every
 * block below y = v. A column holds trapped water where its level is above its floor.
 * <p>
 * This is the priority-flood method: columns are taken lowest level first from the edge inwards, and each newly reached
 * column's level is the higher of its own floor and the level it was reached from. Heights are small integers, so a
 * bucket per height replaces the priority queue and the whole window takes one pass.
 */
final class SpillHeights {

    private static final int[][] SIDES = { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } };

    private SpillHeights() {}

    /** Levels for a width-by-width window of floors, indexed z * width + x, all at least 0. */
    static int[] compute(int[] floors, int width) {
        int cells = width * width;
        int highest = 0;
        for (int floor : floors) highest = Math.max(highest, floor);

        int[] levels = new int[cells];
        boolean[] reached = new boolean[cells];
        int[] head = new int[highest + 1];
        int[] next = new int[cells];
        Arrays.fill(head, -1);

        for (int z = 0; z < width; z++) {
            for (int x = 0; x < width; x++) {
                if (x != 0 && z != 0 && x != width - 1 && z != width - 1) continue;
                int cell = z * width + x;
                reached[cell] = true;
                levels[cell] = floors[cell];
                next[cell] = head[floors[cell]];
                head[floors[cell]] = cell;
            }
        }

        for (int height = 0; height <= highest; height++) {
            while (head[height] >= 0) {
                int cell = head[height];
                head[height] = next[cell];
                int x = cell % width;
                int z = cell / width;
                for (int[] side : SIDES) {
                    int nx = x + side[0];
                    int nz = z + side[1];
                    if (nx < 0 || nz < 0 || nx >= width || nz >= width) continue;
                    int neighbour = nz * width + nx;
                    if (reached[neighbour]) continue;
                    // Reached first from the lowest level possible, so this is final.
                    reached[neighbour] = true;
                    int level = Math.max(height, floors[neighbour]);
                    levels[neighbour] = level;
                    next[neighbour] = head[level];
                    head[level] = neighbour;
                }
            }
        }
        return levels;
    }
}
