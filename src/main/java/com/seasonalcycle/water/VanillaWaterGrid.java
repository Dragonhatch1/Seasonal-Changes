package com.seasonalcycle.water;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

import com.seasonalcycle.Config;

/** The world as seen by vanilla water. */
public class VanillaWaterGrid implements WaterGrid {

    private static final int[][] NEIGHBOURS = { { 1, 0, 0 }, { -1, 0, 0 }, { 0, 1, 0 }, { 0, -1, 0 }, { 0, 0, 1 },
        { 0, 0, -1 } };

    private final World world;
    private int changes;

    /** Changes that turned water to air or back, which make the client relight, and those that only set depth. */
    private final int[] flips = new int[Cause.values().length];
    private final int[] depths = new int[Cause.values().length];
    private Cause cause = Cause.OTHER;

    /** The last chunk read. Flow searches stay close together, so this saves most chunk lookups. */
    private Chunk lastChunk;

    public VanillaWaterGrid(World world) {
        this.world = world;
    }

    @Override
    public int amount(int x, int y, int z) {
        if (y < 0 || y >= world.getHeight()) return -1;

        // Unloaded chunks act as walls so that flowing water never loads or generates terrain.
        Chunk chunk = loadedChunk(x >> 4, z >> 4);
        if (chunk == null) return -1;

        Block block = chunk.getBlock(x & 15, y, z & 15);
        if (isVanillaWater(block)) return VanillaWater.unitsFromMeta(chunk.getBlockMetadata(x & 15, y, z & 15));
        return canWashAway(block) ? 0 : -1;
    }

    /** The chunk at these chunk coordinates, or null if it is not loaded. Never loads one. */
    private Chunk loadedChunk(int chunkX, int chunkZ) {
        Chunk chunk = lastChunk;
        if (chunk != null && chunk.xPosition == chunkX && chunk.zPosition == chunkZ) return chunk;

        if (!world.getChunkProvider()
            .chunkExists(chunkX, chunkZ)) return null;
        lastChunk = world.getChunkFromChunkCoords(chunkX, chunkZ);
        return lastChunk;
    }

    @Override
    public void setAmount(int x, int y, int z, int amount) {
        Block block = world.getBlock(x, y, z);
        boolean water = isVanillaWater(block);

        if (amount <= 0) {
            if (water) {
                changes++;
                flips[cause.ordinal()]++;
                world.setBlock(x, y, z, Blocks.air, 0, 3);
                if (Config.cellularWater) wakeAround(x, y, z);
            }
            return;
        }
        // Washes away crops, torches and the like, dropping them as items.
        if (!water && block.getMaterial() != Material.air) {
            block.dropBlockAsItem(world, x, y, z, world.getBlockMetadata(x, y, z), 0);
        }
        int meta = VanillaWater.metaFromUnits(amount);
        if (water && world.getBlockMetadata(x, y, z) == meta) return;
        changes++;
        (water ? depths : flips)[cause.ordinal()]++;

        // Always still water: it never needs swapping to flowing and back, which would cost the client a redraw each
        // time. Neighbouring still water only gets woken.
        if (!Config.cellularWater) {
            world.setBlock(x, y, z, Blocks.water, meta, 3);
            world.scheduleBlockUpdate(x, y, z, Blocks.water, Blocks.water.tickRate(world));
            return;
        }
        if (block == Blocks.water
            && VanillaWater.isClear(world.getBlockMetadata(x, y, z)) == VanillaWater.isClear(meta)) {
            // Only the depth changed and light passes as before: skip setBlock, which always recalculates it.
            world.setBlockMetadataWithNotify(x, y, z, meta, 2);
            notifyDryNeighbours(x, y, z);
        } else {
            world.setBlock(x, y, z, Blocks.water, meta, 3);
        }
        wakeAround(x, y, z);
    }

    /** Blocks written so far. */
    int changes() {
        return changes;
    }

    @Override
    public void cause(Cause cause) {
        this.cause = cause;
    }

    /** Water-to-air and air-to-water changes so far, by cause. */
    int flips(Cause cause) {
        return flips[cause.ordinal()];
    }

    /** Depth-only changes so far, by cause. */
    int depths(Cause cause) {
        return depths[cause.ordinal()];
    }

    /** Wakes the water at and beside a changed position. */
    private void wakeAround(int x, int y, int z) {
        wakeIfWater(x, y, z);
        for (int[] side : NEIGHBOURS) wakeIfWater(x + side[0], y + side[1], z + side[2]);
    }

    private void wakeIfWater(int x, int y, int z) {
        Block block = loadedBlock(x, y, z);
        if (block != null && isVanillaWater(block)) CellularWater.wake(world, x, y, z);
    }

    /** Tells torches, redstone, lava and the like that the water beside them changed. */
    private void notifyDryNeighbours(int x, int y, int z) {
        for (int[] side : NEIGHBOURS) {
            int nx = x + side[0];
            int ny = y + side[1];
            int nz = z + side[2];
            Block block = loadedBlock(nx, ny, nz);
            if (block != null && block != Blocks.air && !isVanillaWater(block)) {
                world.notifyBlockOfNeighborChange(nx, ny, nz, Blocks.water);
            }
        }
    }

    /** The block here, or null if outside the world or in an unloaded chunk. */
    private Block loadedBlock(int x, int y, int z) {
        if (y < 0 || y >= world.getHeight()) return null;
        Chunk chunk = loadedChunk(x >> 4, z >> 4);
        return chunk == null ? null : chunk.getBlock(x & 15, y, z & 15);
    }

    @Override
    public int minimumEntry(int x, int y, int z) {
        // Anything water can enter other than air gets washed away, which takes some depth.
        return world.getBlock(x, y, z)
            .getMaterial() == Material.air ? 1 : 2;
    }

    public static boolean isVanillaWater(Block block) {
        return block == Blocks.water || block == Blocks.flowing_water;
    }

    /** The same blocks vanilla water can flow into, other than liquids. */
    private static boolean canWashAway(Block block) {
        if (block == Blocks.wooden_door || block == Blocks.iron_door
            || block == Blocks.standing_sign
            || block == Blocks.ladder
            || block == Blocks.reeds) {
            return false;
        }
        Material material = block.getMaterial();
        return material != Material.portal && !material.isLiquid() && !material.blocksMovement();
    }
}
