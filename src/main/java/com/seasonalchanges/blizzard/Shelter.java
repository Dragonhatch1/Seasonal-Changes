package com.seasonalchanges.blizzard;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

/** How protected a spot is from the blizzard: by a roof overhead, and by something solid upwind. */
public final class Shelter {

    /** How far upwind a wall still breaks the wind, in blocks. */
    private static final int WINDBREAK_BLOCKS = 4;

    /** How far upwind high ground, such as a mountain, still keeps the wind off, in blocks. */
    private static final int LEE_BLOCKS = 64;
    /** Further off than a wall, high ground has to stand one block higher for each of this many blocks of distance. */
    private static final int LEE_SLOPE = 4;

    private Shelter() {}

    /** What stands where, for {@link #outOfWind}. */
    interface Terrain {

        boolean solid(int x, int y, int z);
    }

    /**
     * Whether a wall or a mountain upwind keeps the wind from shoving anything with its head here. This stops the whole
     * push, roof or no roof, while {@link #at} still counts a wall as only half the shelter from the cold.
     */
    public static boolean outOfWind(final World world, double x, double headY, double z, double windAngle) {
        Terrain terrain = new Terrain() {

            @Override
            public boolean solid(int blockX, int blockY, int blockZ) {
                return Shelter.solid(world, blockX, blockY, blockZ);
            }
        };
        return blocked(terrain, x, MathHelper.floor_double(headY), z, -Math.cos(windAngle), -Math.sin(windAngle));
    }

    /** Looks upwind, towards dx, dz: level for a wall close by, then ever higher for a mountain further off. */
    static boolean blocked(Terrain terrain, double x, int headY, double z, double dx, double dz) {
        for (int step = 1; step <= LEE_BLOCKS; step++) {
            int y = step <= WINDBREAK_BLOCKS ? headY : headY + step / LEE_SLOPE;
            if (terrain.solid(MathHelper.floor_double(x + dx * step), y, MathHelper.floor_double(z + dz * step)))
                return true;
        }
        return false;
    }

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

    /** Whether this block stops the wind. Never loads a chunk: what is not loaded counts as open. */
    private static boolean solid(World world, int x, int y, int z) {
        if (!world.blockExists(x, y, z)) return false;
        Block block = world.getBlock(x, y, z);
        // Vanilla does not count snow layers as solid, however deep.
        return block.getMaterial()
            .blocksMovement()
            || block == Blocks.snow_layer && SnowDepth.stopsWind((world.getBlockMetadata(x, y, z) & 7) + 1);
    }

    /** The world at this height. Never loads a chunk: what is not loaded counts as open. */
    private static Room.Plan plan(final World world, final int y) {
        return new Room.Plan() {

            @Override
            public boolean solid(int x, int z) {
                return Shelter.solid(world, x, y, z);
            }

            @Override
            public boolean roofed(int x, int z) {
                return world.blockExists(x, y, z) && world.getPrecipitationHeight(x, z) > y;
            }
        };
    }
}
