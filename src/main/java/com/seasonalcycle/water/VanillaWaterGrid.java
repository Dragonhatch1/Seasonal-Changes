package com.seasonalcycle.water;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;

/** The world as seen by vanilla water. */
public class VanillaWaterGrid implements WaterGrid {

    private final World world;

    public VanillaWaterGrid(World world) {
        this.world = world;
    }

    @Override
    public int amount(int x, int y, int z) {
        // Unloaded chunks act as walls so that flowing water never loads or generates terrain.
        if (y < 0 || y >= world.getHeight() || !world.blockExists(x, y, z)) return -1;

        Block block = world.getBlock(x, y, z);
        if (isVanillaWater(block)) return VanillaWater.unitsFromMeta(world.getBlockMetadata(x, y, z));
        return canWashAway(block) ? 0 : -1;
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
