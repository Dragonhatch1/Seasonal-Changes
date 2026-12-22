package com.seasonalchanges.blizzard;

import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

/** How protected a spot is from the blizzard: by a roof overhead, and by something solid upwind. */
public final class Shelter {

    /** How far upwind a wall still breaks the wind, in blocks. */
    private static final int WINDBREAK_BLOCKS = 6;

    private Shelter() {}

    /**
     * From 0 (exposed) to 1 (sheltered) for a head at this point: 0.5 for either a roof or a windbreak, 1 for both. A
     * glass roof counts, as it stops the snow.
     */
    public static float at(World world, double x, double headY, double z, double windAngle) {
        int blockX = MathHelper.floor_double(x);
        int blockY = MathHelper.floor_double(headY);
        int blockZ = MathHelper.floor_double(z);

        float shelter = world.getPrecipitationHeight(blockX, blockZ) > blockY ? 0.5F : 0;

        double dx = Math.cos(windAngle);
        double dz = Math.sin(windAngle);
        for (int step = 1; step <= WINDBREAK_BLOCKS; step++) {
            int upX = MathHelper.floor_double(x - dx * step);
            int upZ = MathHelper.floor_double(z - dz * step);
            // Never loads a chunk.
            if (!world.blockExists(upX, blockY, upZ)) break;
            if (world.getBlock(upX, blockY, upZ)
                .getMaterial()
                .blocksMovement()) return shelter + 0.5F;
        }
        return shelter;
    }
}
