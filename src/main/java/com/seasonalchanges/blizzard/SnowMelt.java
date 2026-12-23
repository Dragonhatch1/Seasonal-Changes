package com.seasonalchanges.blizzard;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.WorldServer;

import com.seasonalchanges.Config;
import com.seasonalchanges.water.CellularWater;
import com.seasonalchanges.water.RainSchedule;
import com.seasonalchanges.water.VanillaWaterGrid;

/**
 * Turns deep snow near players into water, from the top down. A snow layer and a unit of water are both an eighth of a
 * block, so a cell of snow becomes as much water as it was tall. Snow only one layer deep is never touched: cold biomes
 * are covered in it naturally.
 */
class SnowMelt {

    private final SnowPicks picks = new SnowPicks();

    /**
     * @param meltTicks ticks of melting weather so far. World time would not do: at an interval of one day, each column
     *                  would come due at the same hour every day, and those due at night would never melt
     */
    void tick(WorldServer world, long meltTicks) {
        long started = System.nanoTime();
        long budget = Config.blizzardSnowBudgetMillis * 1000000L;
        SnowFall.queueNearPlayers(world, picks, meltTicks, Config.blizzardMeltIntervalTicks);
        if (picks.isEmpty()) return;
        // Every melted cell is more water to move, so wait while the water here has plenty to do.
        if (CellularWater.waitingNearPlayers(world, Config.blizzardSnowRadiusChunks)
            > Config.blizzardMeltMaxWaitingCells) return;

        VanillaWaterGrid grid = new VanillaWaterGrid(world);
        while (!picks.isEmpty() && System.nanoTime() - started < budget) meltBatch(world, grid, picks.next());
    }

    private void meltBatch(WorldServer world, VanillaWaterGrid grid, SnowPicks.Batch batch) {
        // Water placed at the edge of loaded terrain would pull in more chunks.
        if (!SnowFall.neighboursLoaded(world, batch.chunkX, batch.chunkZ)) return;

        for (int pick = batch.start; pick < batch.end; pick++) {
            int column = RainSchedule.column(pick);
            meltColumn(world, grid, (batch.chunkX << 4) + (column & 15), (batch.chunkZ << 4) + (column >> 4));
        }
    }

    private void meltColumn(final WorldServer world, final VanillaWaterGrid grid, final int x, final int z) {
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

        int floor = y;
        while (floor > 0 && column.layers(floor - 1) > 0) floor--;
        // Water on leaves would pour from every tree, so their snow just goes.
        int units = world.getBlock(x, floor - 1, z)
            .isLeaves(world, x, floor - 1, z) ? 0
                : SnowDepth.waterUnits(column.layers(y), Config.blizzardMeltWaterPercent);
        // The sea takes its snow back without a trace.
        if (units == 0 || grid.drainsToSea(x, y, z)) world.setBlock(x, y, z, Blocks.air, 0, 3);
        else grid.setAmount(x, y, z, units);
    }
}
