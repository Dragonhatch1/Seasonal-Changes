package com.seasonalcycle.water;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

/** The world as seen by vanilla water. */
public class VanillaWaterGrid implements WaterGrid {

    private final World world;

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
            if (water) world.setBlock(x, y, z, Blocks.air, 0, 3);
            return;
        }
        // Washes away crops, torches and the like, dropping them as items.
        if (!water && block.getMaterial() != Material.air) {
            block.dropBlockAsItem(world, x, y, z, world.getBlockMetadata(x, y, z), 0);
        }
        int meta = VanillaWater.metaFromUnits(amount);
        if (water && world.getBlockMetadata(x, y, z) == meta) return;

        // Always still water: it flows through its own scheduled ticks, so it never needs swapping to flowing and
        // back, which would cost the client a redraw each time. Neighbouring still water only schedules a tick.
        world.setBlock(x, y, z, Blocks.water, meta, 3);
        world.scheduleBlockUpdate(x, y, z, Blocks.water, Blocks.water.tickRate(world));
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
