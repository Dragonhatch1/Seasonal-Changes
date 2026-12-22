package com.seasonalchanges.water;

import java.util.Arrays;
import java.util.Random;

/**
 * Flow rules for one water block. No water is ever created or destroyed, and every move either lowers water or evens it
 * out, so a body of water always comes to rest.
 */
public final class WaterFlow {

    private static final int[][] SIDES = { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } };
    private static final ThreadLocal<Search> SEARCH = ThreadLocal.withInitial(Search::new);
    /** Water this shallow falls straight to where it lands. */
    private static final int DRIP_UNITS = 2;
    /** Water this deep pours over an edge beside it. Shallower water spreads across the edge as elsewhere. */
    private static final int POUR_UNITS = 3;

    private WaterFlow() {}

    /** Returns true if any water moved. */
    public static boolean update(WaterGrid grid, int x, int y, int z, int max, int searchRadius, Random random) {
        int amount = grid.amount(x, y, z);
        if (amount <= 0) return false;

        int before = amount;
        amount = fall(grid, x, y, z, amount, max);
        if (amount <= 0) return true;

        boolean fell = amount != before;

        if (amount >= POUR_UNITS && pourOver(grid, x, y, z, amount, max, random)) return true;
        if (shareWithNeighbours(grid, x, y, z, amount, random)) return true;
        if (amount == 1) return drainToDrop(grid, x, y, z, max, searchRadius, random) || fell;
        return levelAtDistance(grid, x, y, z, amount, searchRadius, random) || fell;
    }

    private static int fall(WaterGrid grid, int x, int y, int z, int amount, int max) {
        int below = grid.amount(x, y - 1, z);
        if (below < 0 || below >= max) return amount;

        int moved = Math.min(amount, max - below);
        if (below == 0 && moved < grid.minimumEntry(x, y - 1, z)) return amount;
        grid.cause(WaterGrid.Cause.FALL);

        // A thin drip lands in one move rather than one block per step: every block it passed through would otherwise
        // turn to water and back, and each of those makes the client relight the column.
        if (below == 0 && amount <= DRIP_UNITS && grid.minimumEntry(x, y - 1, z) <= 1) {
            land(grid, x, y - 1, z, amount, max);
            grid.setAmount(x, y, z, 0);
            return 0;
        }
        grid.setAmount(x, y - 1, z, below + moved);
        grid.setAmount(x, y, z, amount - moved);
        return amount - moved;
    }

    /**
     * Places a drip entering the open block at y where it comes to rest: down through any air below, then into water
     * beneath that if it has room. Stops above anything it would have to wash away, which the normal fall handles.
     */
    private static void land(WaterGrid grid, int x, int y, int z, int units, int max) {
        int from = y;
        while (grid.amount(x, y - 1, z) == 0 && grid.minimumEntry(x, y - 1, z) <= 1) y--;
        if (from - y > 1) grid.jumped(x, from, z, x, y, z);

        int below = grid.amount(x, y - 1, z);
        if (below > 0 && below < max) {
            int moved = Math.min(units, max - below);
            grid.setAmount(x, y - 1, z, below + moved);
            units -= moved;
        }
        if (units > 0) grid.setAmount(x, y, z, units);
    }

    /**
     * Pours water beside an edge straight into the block below that edge, all but one unit. Sharing with the open block
     * over the edge would send only half at a time, each part taking several block changes to get down. The unit left
     * behind keeps a cascade from blinking to air and back while more water follows; it drains once none does.
     */
    private static boolean pourOver(WaterGrid grid, int x, int y, int z, int amount, int max, Random random) {
        int offset = random.nextInt(4);
        int bestX = 0;
        int bestZ = 0;
        int most = 0;
        for (int i = 0; i < 4; i++) {
            int[] side = SIDES[(i + offset) % 4];
            int nx = x + side[0];
            int nz = z + side[1];
            if (grid.amount(nx, y, nz) != 0 || grid.minimumEntry(nx, y, nz) > 1) continue;
            int below = grid.amount(nx, y - 1, nz);
            if (below < 0) continue;
            int moved = Math.min(amount - 1, max - below);
            if (moved <= most || below == 0 && moved < grid.minimumEntry(nx, y - 1, nz)) continue;
            most = moved;
            bestX = nx;
            bestZ = nz;
        }
        if (most == 0) return false;

        grid.cause(WaterGrid.Cause.FALL);
        grid.setAmount(bestX, y - 1, bestZ, grid.amount(bestX, y - 1, bestZ) + most);
        grid.setAmount(x, y, z, amount - most);
        return true;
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
        grid.cause(WaterGrid.Cause.SHARE);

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
        Search search = SEARCH.get();
        search.begin(radius);
        int offset = random.nextInt(4);

        while (search.hasNext()) {
            int cell = search.next();
            int depth = search.depth[cell];
            for (int i = 0; i < 4; i++) {
                int[] side = SIDES[(i + offset) % 4];
                int dx = search.dx(cell) + side[0];
                int dz = search.dz(cell) + side[1];
                int next = search.index(dx, dz);
                if (!search.visit(next)) continue;

                int nx = x + dx;
                int nz = z + dz;
                int other = grid.amount(nx, y, nz);
                if (other < 0 || other > 1) continue;
                if (other == 0 && grid.minimumEntry(nx, y, nz) > 1) continue;
                if (other == 0) {
                    int below = grid.amount(nx, y - 1, nz);
                    // Room below that one unit cannot get into is no drop: moving there would go on for ever.
                    if (below >= 0 && below < max && (below > 0 || grid.minimumEntry(nx, y - 1, nz) <= 1)) {
                        grid.cause(WaterGrid.Cause.DRAIN);
                        if (depth > 0) grid.jumped(x, y, z, nx, y, nz);
                        land(grid, nx, y, nz, 1, max);
                        grid.setAmount(x, y, z, 0);
                        return true;
                    }
                }
                if (depth + 1 < radius) search.add(next, depth + 1);
            }
        }
        return false;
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
     * Places units in this block, then in the open blocks level with it that connect to it, nearest first. Only what
     * that level cannot hold goes a block up. Returns the units placed, or with apply false, the units that would be.
     */
    public static int fill(WaterGrid grid, int x, int y, int z, int units, int max, int radius, boolean apply) {
        int placed = 0;
        while (placed < units && grid.amount(x, y, z) >= 0) {
            placed += fillLevel(grid, x, y, z, units - placed, max, radius, apply);
            y++;
        }
        return placed;
    }

    /** The part of {@link #fill} within one level. */
    private static int fillLevel(WaterGrid grid, int x, int y, int z, int units, int max, int radius, boolean apply) {
        Search search = SEARCH.get();
        search.begin(radius);
        int placed = 0;

        while (placed < units && search.hasNext()) {
            int cell = search.next();
            int nx = x + search.dx(cell);
            int nz = z + search.dz(cell);
            int current = grid.amount(nx, y, nz);
            if (current < 0) continue;
            int moved = Math.min(units - placed, max - current);
            // Too little to wash away what is here, so no water gets past this spot either.
            if (current == 0 && moved < grid.minimumEntry(nx, y, nz)) continue;
            if (moved > 0) {
                if (apply) grid.setAmount(nx, y, nz, current + moved);
                placed += moved;
            }
            if (search.depth[cell] >= radius) continue;
            for (int[] side : SIDES) {
                int next = search.index(search.dx(cell) + side[0], search.dz(cell) + side[1]);
                if (search.visit(next)) search.add(next, search.depth[cell] + 1);
            }
        }
        return placed;
    }

    /**
     * Neighbours that differ by one unit would otherwise leave long slopes. Searches through the connected water for a
     * spot at least two units lower and sends one unit there.
     */
    private static boolean levelAtDistance(WaterGrid grid, int x, int y, int z, int amount, int radius, Random random) {
        if (amount < 2) return false;

        // Only the top of a slope searches: a block with a side neighbour one unit lower. Every slope has one, so
        // slopes still level out, while water at rest, which is most of it, skips the search entirely.
        if (!hasSideNeighbour(grid, x, y, z, amount - 1)) return false;

        Search search = SEARCH.get();
        search.begin(radius);
        int offset = random.nextInt(4);

        while (search.hasNext()) {
            int cell = search.next();
            int depth = search.depth[cell];
            for (int i = 0; i < 4; i++) {
                int[] side = SIDES[(i + offset) % 4];
                int dx = search.dx(cell) + side[0];
                int dz = search.dz(cell) + side[1];
                int next = search.index(dx, dz);
                if (!search.visit(next)) continue;

                int nx = x + dx;
                int nz = z + dz;
                int other = grid.amount(nx, y, nz);
                if (other < 0 || other == 0 && grid.minimumEntry(nx, y, nz) > 1) continue;
                if (other <= amount - 2) {
                    grid.cause(WaterGrid.Cause.LEVEL);
                    grid.setAmount(nx, y, nz, other + 1);
                    grid.setAmount(x, y, z, amount - 1);
                    return true;
                }
                if (depth + 1 < radius) search.add(next, depth + 1);
            }
        }
        return false;
    }

    private static boolean hasSideNeighbour(WaterGrid grid, int x, int y, int z, int amount) {
        for (int[] side : SIDES) {
            if (grid.amount(x + side[0], y, z + side[1]) == amount) return true;
        }
        return false;
    }

    /**
     * Breadth-first search state over the square of columns around the searching block, reused between searches so
     * they allocate nothing. Cells are numbered by their offset from the start. One per thread.
     */
    private static final class Search {

        private int extent = -1;
        private int width;
        private int[] queue;
        private int[] depth;
        private int[] seen;
        private int stamp;
        private int head;
        private int tail;

        /** Starts a new search from offset (0, 0), sized for the given radius. */
        void begin(int radius) {
            // A search looks one step past its last queued cell, so the square needs at least one cell of margin.
            int needed = Math.max(radius, 1);
            if (needed != extent) {
                extent = needed;
                width = 2 * extent + 1;
                int cells = width * width;
                queue = new int[cells];
                depth = new int[cells];
                seen = new int[cells];
                stamp = 0;
            }
            // Bumping the stamp forgets every earlier visit without clearing the array.
            if (++stamp == 0) {
                Arrays.fill(seen, 0);
                stamp = 1;
            }
            head = 0;
            tail = 0;
            int start = index(0, 0);
            visit(start);
            add(start, 0);
        }

        int index(int dx, int dz) {
            return (dx + extent) * width + dz + extent;
        }

        int dx(int cell) {
            return cell / width - extent;
        }

        int dz(int cell) {
            return cell % width - extent;
        }

        /** Marks a cell seen. Returns false if it already was. */
        boolean visit(int cell) {
            if (seen[cell] == stamp) return false;
            seen[cell] = stamp;
            return true;
        }

        void add(int cell, int cellDepth) {
            depth[cell] = cellDepth;
            queue[tail++] = cell;
        }

        boolean hasNext() {
            return head < tail;
        }

        int next() {
            return queue[head++];
        }
    }
}
