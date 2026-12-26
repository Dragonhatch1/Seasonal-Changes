package com.seasonalchanges.blizzard;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.WorldServer;

import com.seasonalchanges.Config;
import com.seasonalchanges.water.CellularWater;
import com.seasonalchanges.water.RainSchedule;
import com.seasonalchanges.water.VanillaWaterGrid;

/**
 * Melts snow near players from the top down, to no less than {@link SnowDepth#floor}. In winter a column just loses a
 * layer. The rest of the year it turns to water: a snow layer and a unit of water are both an eighth of a block, so a
 * cell of snow becomes as much water as it was tall.
 */
class SnowMelt {

    private final SnowPicks picks = new SnowPicks();

    /**
     * @param meltTicks ticks of melting weather so far. World time would not do: at an interval of one day, each column
     *                  would come due at the same hour every day, and those due at night would never melt
     * @param buildup   how far winter's snow has built up, from 0 to 1
     */
    void tick(WorldServer world, long meltTicks, boolean winter, double buildup) {
        long started = System.nanoTime();
        long budget = Config.blizzardSnowBudgetMillis * 1000000L;
        int interval = winter ? Config.blizzardMeltWinterIntervalTicks
            : buildup > 0 ? Config.blizzardMeltIntervalTicks : Config.blizzardMeltSummerIntervalTicks;
        SnowFall.queueNearPlayers(world, picks, meltTicks, interval);
        if (picks.isEmpty()) return;
        // Every melted cell is more water to move, so wait while the water here has plenty to do.
        if (!winter && CellularWater.waitingNearPlayers(world, Config.blizzardSnowRadiusChunks)
            > Config.blizzardMeltMaxWaitingCells) return;

        VanillaWaterGrid grid = new VanillaWaterGrid(world);
        while (!picks.isEmpty() && System.nanoTime() - started < budget) {
            meltBatch(world, grid, picks.next(), winter, buildup);
        }
    }

    private void meltBatch(WorldServer world, VanillaWaterGrid grid, SnowPicks.Batch batch, boolean winter,
        double buildup) {
        // Water placed at the edge of loaded terrain would pull in more chunks.
        if (!SnowFall.neighboursLoaded(world, batch.chunkX, batch.chunkZ)) return;

        for (int pick = batch.start; pick < batch.end; pick++) {
            int column = RainSchedule.column(pick);
            meltColumn(
                world,
                grid,
                (batch.chunkX << 4) + (column & 15),
                (batch.chunkZ << 4) + (column >> 4),
                winter,
                buildup);
        }
    }

    private void meltColumn(final WorldServer world, final VanillaWaterGrid grid, final int x, final int z,
        boolean winter, double buildup) {
        SnowDepth.Column column = new SnowDepth.Column() {

            @Override
            public int layers(int y) {
                return world.getBlock(x, y, z) == Blocks.snow_layer ? (world.getBlockMetadata(x, y, z) & 7) + 1 : 0;
            }

            @Override
            public boolean meltwater(int y) {
                Block block = world.getBlock(x, y, z);
                return block == Blocks.ice || VanillaWaterGrid.isVanillaWater(block) && !grid.isSea(x, y, z);
            }
        };
        int y = SnowDepth.meltingCell(column, world.getPrecipitationHeight(x, z));
        if (y < 0) return;

        int cell = column.layers(y);
        int depth = cell;
        int bottom = y;
        while (bottom > 0 && column.layers(bottom - 1) > 0) depth += column.layers(--bottom);

        boolean snowy = world.getBiomeGenForCoords(x, z)
            .getFloatTemperature(x, y, z) < SnowDepth.SNOW_TEMPERATURE;
        int removable = Math.min(cell, depth - SnowDepth.floor(snowy, buildup));
        if (removable <= 0) return;

        if (winter) {
            // Shrinking snow under spring's leftover water would leave the water floating.
            if (!column.meltwater(y + 1)) setLayers(world, x, y, z, cell - 1);
            return;
        }
        // Water needs a whole cell to leave from, so it goes all at once, rarely enough to average a layer a pick.
        if (world.rand.nextInt(removable) != 0) return;
        if (removable < cell) {
            // Water cannot sink into two or more layers, so it would float here too. Into one it can, but ice never.
            int left = cell - removable;
            boolean sinks = left == 1 && world.getBlock(x, y + 1, z) != Blocks.ice;
            if (sinks || !column.meltwater(y + 1)) setLayers(world, x, y, z, left);
            return;
        }
        // Water on leaves would pour from every tree, so their snow just goes.
        int units = world.getBlock(x, bottom - 1, z)
            .isLeaves(world, x, bottom - 1, z) ? 0 : SnowDepth.waterUnits(cell, Config.blizzardMeltWaterPercent);
        // The sea takes its snow back without a trace.
        if (units == 0 || grid.drainsToSea(x, y, z)) world.setBlock(x, y, z, Blocks.air, 0, 3);
        else grid.setAmount(x, y, z, units);
    }

    private static void setLayers(WorldServer world, int x, int y, int z, int layers) {
        if (layers <= 0) world.setBlock(x, y, z, Blocks.air, 0, 3);
        else world.setBlockMetadataWithNotify(x, y, z, layers - 1, 3);
    }
}
