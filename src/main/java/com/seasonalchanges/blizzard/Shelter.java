package com.seasonalchanges.blizzard;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

/** How protected a spot is from the blizzard: by a roof overhead, and by something solid upwind. */
public final class Shelter {

    /** How far upwind a wall still breaks the wind, in blocks. */
    private static final int WINDBREAK_BLOCKS = 6;

    private Shelter() {}

    /**
     * From 0 (exposed) to 1 (sheltered) for a head at this point: 0.5 for either a roof or a windbreak, 1 for both. A
     * glass roof counts, as it stops the snow. Indoors (see {@link Room}) is fully sheltered too, even in line with a
     * doorway that faces the wind.
     */
    public static float at(World world, double x, double headY, double z, double windAngle) {
        int blockX = MathHelper.floor_double(x);
        int blockY = MathHelper.floor_double(headY);
        int blockZ = MathHelper.floor_double(z);

        boolean roof = world.getPrecipitationHeight(blockX, blockZ) > blockY;
        boolean windbreak = wallWithin(
            world,
            x,
            blockY,
            z,
            -Math.cos(windAngle),
            -Math.sin(windAngle),
            WINDBREAK_BLOCKS);
        if (roof && !windbreak) windbreak = Room.indoors(plan(world, blockY), blockX, blockZ, windAngle);
        return (roof ? 0.5F : 0) + (windbreak ? 0.5F : 0);
    }

    /** Whether something solid stands this close in the direction dx, dz. */
    private static boolean wallWithin(World world, double x, int blockY, double z, double dx, double dz, int blocks) {
        Room.Plan plan = plan(world, blockY);
        for (int step = 1; step <= blocks; step++) {
            if (plan.solid(MathHelper.floor_double(x + dx * step), MathHelper.floor_double(z + dz * step))) return true;
        }
        return false;
    }

    /** The world at this height. Never loads a chunk: what is not loaded counts as open. */
    private static Room.Plan plan(final World world, final int y) {
        return new Room.Plan() {

            @Override
            public boolean solid(int x, int z) {
                if (!world.blockExists(x, y, z)) return false;
                Block block = world.getBlock(x, y, z);
                // Vanilla does not count snow layers as solid, however deep.
                return block.getMaterial()
                    .blocksMovement()
                    || block == Blocks.snow_layer && SnowDepth.stopsWind((world.getBlockMetadata(x, y, z) & 7) + 1);
            }

            @Override
            public boolean roofed(int x, int z) {
                return world.blockExists(x, y, z) && world.getPrecipitationHeight(x, z) > y;
            }
        };
    }
}
