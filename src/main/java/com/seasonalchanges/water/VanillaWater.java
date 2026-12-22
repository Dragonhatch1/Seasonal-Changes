package com.seasonalchanges.water;

import java.util.Random;

import net.minecraft.init.Blocks;
import net.minecraft.world.World;

/** Finite behaviour for vanilla water. */
public final class VanillaWater {

    /** Units in a full block. */
    public static final int MAX_UNITS = 8;
    private static final int SEARCH_RADIUS = 8;

    private VanillaWater() {}

    public static void tick(World world, int x, int y, int z) {
        // World generation runs block updates immediately; water in terrain still being generated is left alone.
        if (world.scheduledUpdatesAreImmediate) return;

        // The cellular engine does its own scheduling; a block update only tells it where to look.
        CellularWater.wake(world, x, y, z);
    }

    /** Moves the water at one position by one step. */
    static void step(World world, WaterGrid grid, int x, int y, int z, Random random) {
        boolean moved = WaterFlow.update(grid, x, y, z, MAX_UNITS, SEARCH_RADIUS, random);

        // Flowing water from vanilla (buckets, world generation) becomes still once at rest, so a neighbour change can
        // wake it again. Water this mod places is already still.
        if (!moved && world.getBlock(x, y, z) == Blocks.flowing_water) {
            world.setBlock(x, y, z, Blocks.water, world.getBlockMetadata(x, y, z), 2);
        }
    }

    /**
     * Adds a bucket of water, filling out sideways before stacking upwards. Returns false, changing nothing, if it does
     * not all fit.
     */
    public static boolean pourBucket(World world, int x, int y, int z) {
        WaterGrid grid = new VanillaWaterGrid(world);
        if (WaterFlow.fill(grid, x, y, z, MAX_UNITS, MAX_UNITS, SEARCH_RADIUS, false) < MAX_UNITS) return false;

        if (!world.isRemote) WaterFlow.fill(grid, x, y, z, MAX_UNITS, MAX_UNITS, SEARCH_RADIUS, true);
        return true;
    }

    /** Vanilla metadata: 0 is full, 1-7 are progressively shallower, 8 and above is the same while falling. */
    static int unitsFromMeta(int meta) {
        return MAX_UNITS - (meta & 7);
    }

    static int metaFromUnits(int units) {
        return MAX_UNITS - units;
    }

    /** Water this shallow lets light through. */
    private static final int CLEAR_UNITS = 2;

    /** Whether water with this metadata lets light through. */
    public static boolean isClear(int meta) {
        return unitsFromMeta(meta) <= CLEAR_UNITS;
    }
}
