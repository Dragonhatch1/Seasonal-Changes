package com.seasonalcycle.water;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Queue;
import java.util.Random;
import java.util.Set;

/**
 * Flow rules for one water block. No water is ever created or destroyed, and every move either lowers water or evens it
 * out, so a body of water always comes to rest.
 */
public final class WaterFlow {

    private static final int[][] SIDES = { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } };

    private WaterFlow() {}

    /** Returns true if any water moved. */
    public static boolean update(WaterGrid grid, int x, int y, int z, int max, int searchRadius, Random random) {
        int amount = grid.amount(x, y, z);
        if (amount <= 0) return false;

        int before = amount;
        amount = fall(grid, x, y, z, amount, max);
        if (amount <= 0) return true;

        boolean fell = amount != before;

        if (shareWithNeighbours(grid, x, y, z, amount, random)) return true;
        if (amount == 1) return drainToDrop(grid, x, y, z, max, searchRadius, random) || fell;
        return levelAtDistance(grid, x, y, z, amount, searchRadius, random) || fell;
    }

    private static int fall(WaterGrid grid, int x, int y, int z, int amount, int max) {
        int below = grid.amount(x, y - 1, z);
        if (below < 0 || below >= max) return amount;

        int moved = Math.min(amount, max - below);
        if (below == 0 && moved < grid.minimumEntry(x, y - 1, z)) return amount;
        grid.setAmount(x, y - 1, z, below + moved);
        grid.setAmount(x, y, z, amount - moved);
        return amount - moved;
    }

    /** Evens out with every side neighbour holding at least two units less. */
    private static boolean shareWithNeighbours(WaterGrid grid, int x, int y, int z, int amount, Random random) {
        int[][] targets = new int[4][];
        int count = 0;
        int total = amount;
        int offset = random.nextInt(4);

        for (int i = 0; i < 4; i++) {
            int[] side = SIDES[(i + offset) % 4];
            int other = grid.amount(x + side[0], y, z + side[1]);
            if (other >= 0 && other <= amount - 2) {
                targets[count++] = side;
                total += other;
            }
        }
        if (count == 0) return false;

        // Leave out any fragile spot whose share would be too shallow to wash it away.
        for (int i = count - 1; i >= 0; i--) {
            int tx = x + targets[i][0];
            int tz = z + targets[i][1];
            int other = grid.amount(tx, y, tz);
            if (other == 0 && total / (count + 1) < grid.minimumEntry(tx, y, tz)) {
                count--;
                System.arraycopy(targets, i + 1, targets, i, count - i);
            }
        }
        if (count == 0) return false;

        int each = total / (count + 1);
        int remainder = total % (count + 1);

        // The source keeps the first spare unit, the neighbours get the rest.
        grid.setAmount(x, y, z, each + (remainder > 0 ? 1 : 0));
        for (int i = 0; i < count; i++) {
            grid.setAmount(x + targets[i][0], y, z + targets[i][1], each + (i + 1 < remainder ? 1 : 0));
        }
        return true;
    }

    /**
     * A single unit is too shallow to share. It searches across open ground and other films for somewhere it can fall,
     * and moves there. Every such move ends lower, so it cannot wander forever.
     */
    private static boolean drainToDrop(WaterGrid grid, int x, int y, int z, int max, int radius, Random random) {
        Queue<int[]> open = new ArrayDeque<int[]>();
        Set<Long> seen = new HashSet<Long>();
        open.add(new int[] { x, z, 0 });
        seen.add(key(x, z));
        int offset = random.nextInt(4);

        while (!open.isEmpty()) {
            int[] cell = open.remove();
            for (int i = 0; i < 4; i++) {
                int[] side = SIDES[(i + offset) % 4];
                int nx = cell[0] + side[0];
                int nz = cell[1] + side[1];
                if (!seen.add(key(nx, nz))) continue;

                int other = grid.amount(nx, y, nz);
                if (other < 0 || other > 1) continue;
                if (other == 0 && grid.minimumEntry(nx, y, nz) > 1) continue;
                if (other == 0) {
                    int below = grid.amount(nx, y - 1, nz);
                    if (below >= 0 && below < max) {
                        grid.setAmount(nx, y, nz, 1);
                        grid.setAmount(x, y, z, 0);
                        return true;
                    }
                }
                if (cell[2] + 1 < radius) open.add(new int[] { nx, nz, cell[2] + 1 });
            }
        }
        return false;
    }

    /** How many of the given units fit in this block and the open blocks above it. */
    public static int room(WaterGrid grid, int x, int y, int z, int units, int max) {
        int room = 0;
        while (room < units) {
            int current = grid.amount(x, y++, z);
            if (current < 0) break;
            room += max - current;
        }
        return Math.min(room, units);
    }

    /** Fills this block, then those above it. Returns the units placed. */
    public static int pour(WaterGrid grid, int x, int y, int z, int units, int max) {
        int added = 0;
        while (added < units) {
            int current = grid.amount(x, y, z);
            if (current < 0) break;
            int moved = Math.min(units - added, max - current);
            if (current == 0 && moved < grid.minimumEntry(x, y, z)) break;
            if (moved > 0) {
                grid.setAmount(x, y, z, current + moved);
                added += moved;
            }
            y++;
        }
        return added;
    }

    /**
     * Neighbours that differ by one unit would otherwise leave long slopes. Searches through the connected water for a
     * spot at least two units lower and sends one unit there.
     */
    private static boolean levelAtDistance(WaterGrid grid, int x, int y, int z, int amount, int radius, Random random) {
        if (amount < 2) return false;

        Queue<int[]> open = new ArrayDeque<int[]>();
        Set<Long> seen = new HashSet<Long>();
        open.add(new int[] { x, z, 0 });
        seen.add(key(x, z));
        int offset = random.nextInt(4);

        while (!open.isEmpty()) {
            int[] cell = open.remove();
            for (int i = 0; i < 4; i++) {
                int[] side = SIDES[(i + offset) % 4];
                int nx = cell[0] + side[0];
                int nz = cell[1] + side[1];
                if (!seen.add(key(nx, nz))) continue;

                int other = grid.amount(nx, y, nz);
                if (other < 0 || other == 0 && grid.minimumEntry(nx, y, nz) > 1) continue;
                if (other <= amount - 2) {
                    grid.setAmount(nx, y, nz, other + 1);
                    grid.setAmount(x, y, z, amount - 1);
                    return true;
                }
                if (cell[2] + 1 < radius) open.add(new int[] { nx, nz, cell[2] + 1 });
            }
        }
        return false;
    }

    private static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }
}
