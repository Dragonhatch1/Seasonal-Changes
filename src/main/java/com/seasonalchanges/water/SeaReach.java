package com.seasonalchanges.water;

/**
 * Finds the low ground joined to the sea. Given a square window of columns, each marked as part of the sea already or
 * as able to carry it further, works out which columns the sea reaches through side neighbours.
 */
final class SeaReach {

    private static final int[][] SIDES = { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } };

    private SeaReach() {}

    /** Columns no more than reach away from a source along both x and z, such as the mouths of rivers. */
    static boolean[] near(boolean[] sources, int width, int reach) {
        return spread(spread(sources, width, reach, 1), width, reach, width);
    }

    /** Marks every cell within reach of a marked one along one axis: step 1 for x, width for z. */
    private static boolean[] spread(boolean[] marked, int width, int reach, int step) {
        boolean[] result = new boolean[marked.length];
        for (int cell = 0; cell < marked.length; cell++) {
            if (!marked[cell]) continue;
            int along = step == 1 ? cell % width : cell / width;
            for (int offset = -Math.min(reach, along); offset <= Math.min(reach, width - 1 - along); offset++) {
                result[cell + offset * step] = true;
            }
        }
        return result;
    }

    /** Columns reached, for width-by-width windows indexed z * width + x. Sources count as reached. */
    static boolean[] compute(boolean[] sources, boolean[] open, int width) {
        boolean[] reached = new boolean[width * width];
        int[] queue = new int[width * width];
        int tail = 0;
        for (int cell = 0; cell < reached.length; cell++) {
            if (!sources[cell]) continue;
            reached[cell] = true;
            queue[tail++] = cell;
        }
        for (int head = 0; head < tail; head++) {
            int x = queue[head] % width;
            int z = queue[head] / width;
            for (int[] side : SIDES) {
                int nx = x + side[0];
                int nz = z + side[1];
                if (nx < 0 || nz < 0 || nx >= width || nz >= width) continue;
                int neighbour = nz * width + nx;
                if (reached[neighbour] || !open[neighbour]) continue;
                reached[neighbour] = true;
                queue[tail++] = neighbour;
            }
        }
        return reached;
    }
}
