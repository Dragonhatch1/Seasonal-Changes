package com.seasonalchanges.avalanche;

import net.minecraft.init.Blocks;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

/**
 * How deep someone is in snow, however it got there. Used on both sides, so no client classes.
 */
public final class Burial {

    /** A player's eyes above their feet. Not getEyeHeight, which means something else on their own computer. */
    public static final double PLAYER_EYES = 1.62;
    /** Layers in one cell from which snow around the legs slows. */
    private static final int WADING_LAYERS = 5;

    private Burial() {}

    /** Whether eyes here are under the snow. */
    public static boolean buried(World world, double x, double eyeY, double z) {
        return layersOver(world, x, eyeY, z) > 0;
    }

    /** Whether feet here are in snow of five or more layers. */
    public static boolean wading(World world, double x, double feetY, double z) {
        return layersOver(world, x, feetY, z) >= WADING_LAYERS;
    }

    /** The layers of the snow in this point's cell, if they reach above the point, or else 0. */
    private static int layersOver(World world, double x, double y, double z) {
        int blockX = MathHelper.floor_double(x);
        int blockY = MathHelper.floor_double(y);
        int blockZ = MathHelper.floor_double(z);
        if (blockY < 0 || blockY >= world.getHeight()
            || !world.blockExists(blockX, blockY, blockZ)
            || world.getBlock(blockX, blockY, blockZ) != Blocks.snow_layer) return 0;
        int layers = (world.getBlockMetadata(blockX, blockY, blockZ) & 7) + 1;
        return y < blockY + layers / 8.0 ? layers : 0;
    }
}
