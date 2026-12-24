package com.seasonalchanges.avalanche;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;

import com.seasonalchanges.Config;
import com.seasonalchanges.water.CellularWater;
import com.seasonalchanges.water.VanillaWaterGrid;

/**
 * {@link SnowGround} on a real world. It never loads a chunk, and writes snow so that only clients are told. Ground
 * heights are remembered for the life of the object, so use a new one for each look or slide.
 */
class WorldSnowGround implements SnowGround {

    /** Layers in a full block of snow. */
    private static final int LAYERS = 8;
    /** Flag for block writes: tell clients only. */
    private static final int CLIENTS = 2;
    private static final int[][] SIDES = { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } };

    private final World world;
    private final Map<Long, Integer> grounds = new HashMap<Long, Integer>();

    WorldSnowGround(World world) {
        this.world = world;
    }

    @Override
    public int ground(int x, int z) {
        // Asked every time: a chunk can unload while a slide runs, and reading it would load it again.
        if (!loaded(x, z)) return WALL;
        long key = (long) x << 32 | z & 0xFFFFFFFFL;
        Integer known = grounds.get(key);
        if (known != null) return known;
        int ground = findGround(x, z);
        grounds.put(key, ground);
        return ground;
    }

    /**
     * The top of the column, except that under leaves it is the first thing below them that blocks movement or is
     * liquid.
     * Nothing else is looked through, so a roof is the ground of its column.
     */
    private int findGround(int x, int z) {
        int y = world.getPrecipitationHeight(x, z);
        // A column with nothing in it, as in a void world.
        if (y <= 0) return WALL;
        if (!isLeaves(x, y - 1, z)) return y;
        while (y > 0) {
            Block below = world.getBlock(x, y - 1, z);
            Material material = below.getMaterial();
            if (!isLeaves(x, y - 1, z) && (material.blocksMovement() || material.isLiquid())) break;
            y--;
        }
        return y;
    }

    @Override
    public int snow(int x, int z) {
        int y = ground(x, z);
        if (y == WALL) return 0;
        int depth = 0;
        while (y < world.getHeight() && world.getBlock(x, y, z) == Blocks.snow_layer) {
            int layers = layers(x, y, z);
            depth += layers;
            if (layers < LAYERS) break;
            y++;
        }
        return depth;
    }

    @Override
    public boolean holds(int x, int z) {
        int y = ground(x, z);
        if (y == WALL || y >= world.getHeight()) return false;
        return world.getBlock(x, y, z) == Blocks.snow_layer || takesSnow(x, y, z);
    }

    @Override
    public boolean swallows(int x, int z) {
        int y = ground(x, z);
        if (y == WALL) return false;
        return world.getBlock(x, y - 1, z)
            .getMaterial() == Material.water;
    }

    /** Trunks are wood under leaves. Bare wood is not counted, so that log buildings do not hold a slope. */
    @Override
    public int trunksNear(int x, int z, int radius) {
        int trunks = 0;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz <= radius * radius && isTrunk(x + dx, z + dz)) trunks++;
            }
        }
        return trunks;
    }

    private boolean isTrunk(int x, int z) {
        int y = ground(x, z);
        if (y == WALL || !world.getBlock(x, y - 1, z)
            .isWood(world, x, y - 1, z)) return false;
        // The ground finder only goes below the top of the column through leaves.
        return world.getPrecipitationHeight(x, z) > y;
    }

    @Override
    public int take(int x, int z, int layers) {
        int ground = ground(x, z);
        if (ground == WALL) return 0;
        int y = ground;
        while (y < world.getHeight() - 1 && world.getBlock(x, y, z) == Blocks.snow_layer && layers(x, y, z) == LAYERS) {
            y++;
        }
        // The cell above the full ones is the top only if it has some snow.
        if (world.getBlock(x, y, z) != Blocks.snow_layer) y--;

        int taken = 0;
        while (taken < layers && y >= ground && world.getBlock(x, y, z) == Blocks.snow_layer) {
            int there = layers(x, y, z);
            int part = Math.min(there, layers - taken);
            boolean changed = part < there ? world.setBlockMetadataWithNotify(x, y, z, there - part - 1, CLIENTS)
                : world.setBlock(x, y, z, Blocks.air, 0, CLIENTS);
            if (!changed) break;
            taken += part;
            if (there >= 2 && there - part < 2) wakeWaterBeside(x, y, z);
            y--;
        }
        return taken;
    }

    @Override
    public int give(int x, int z, int layers) {
        int y = ground(x, z);
        if (y == WALL) return 0;
        int room = Math.min(layers, Config.avalancheMaxDebrisLayers - snow(x, z));

        int given = 0;
        while (given < room && y < world.getHeight()) {
            if (world.getBlock(x, y, z) == Blocks.snow_layer) {
                int there = layers(x, y, z);
                int part = Math.min(LAYERS - there, room - given);
                if (part > 0) {
                    if (!world.setBlockMetadataWithNotify(x, y, z, there + part - 1, CLIENTS)) break;
                    given += part;
                }
            } else {
                int part = Math.min(LAYERS, room - given);
                if (!takesSnow(x, y, z) || !world.setBlock(x, y, z, Blocks.snow_layer, part - 1, CLIENTS)) break;
                given += part;
            }
            y++;
        }
        return given;
    }

    /** Whether new snow can be put in this cell: nothing but air, grass and dead bushes is ever replaced. */
    private boolean takesSnow(int x, int y, int z) {
        Block block = world.getBlock(x, y, z);
        boolean room = block.isAir(world, x, y, z) || block == Blocks.tallgrass || block == Blocks.deadbush;
        if (!room) return false;
        // Vanilla refuses snow on ice. Avalanches cover it anyway, and MixinBlockSnow keeps it there.
        Block below = world.getBlock(x, y - 1, z);
        return below == Blocks.ice || below == Blocks.packed_ice || Blocks.snow_layer.canPlaceBlockAt(world, x, y, z);
    }

    /** Water held back by deep snow is woken once that snow is gone, since writing the snow told it nothing. */
    private void wakeWaterBeside(int x, int y, int z) {
        wakeIfWater(x, y + 1, z);
        for (int[] side : SIDES) wakeIfWater(x + side[0], y, z + side[1]);
    }

    private void wakeIfWater(int x, int y, int z) {
        if (y < world.getHeight() && loaded(x, z) && VanillaWaterGrid.isVanillaWater(world.getBlock(x, y, z))) {
            CellularWater.wake(world, x, y, z);
        }
    }

    private boolean loaded(int x, int z) {
        return world.getChunkProvider()
            .chunkExists(x >> 4, z >> 4);
    }

    private boolean isLeaves(int x, int y, int z) {
        return world.getBlock(x, y, z)
            .isLeaves(world, x, y, z);
    }

    private int layers(int x, int y, int z) {
        return (world.getBlockMetadata(x, y, z) & 7) + 1;
    }
}
