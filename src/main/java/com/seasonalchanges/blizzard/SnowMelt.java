package com.seasonalchanges.blizzard;

import java.util.List;

import net.minecraft.init.Blocks;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;

import com.seasonalchanges.Config;
import com.seasonalchanges.water.CellularWater;
import com.seasonalchanges.water.RainHandler;
import com.seasonalchanges.water.RainSchedule;
import com.seasonalchanges.water.VanillaWaterGrid;

/**
 * Turns deep snow near players into water, from the top down. A snow layer and a unit of water are both an eighth of a
 * block, so a cell of snow becomes as much water as it was tall. Snow only one layer deep is never touched: cold biomes
 * are covered in it naturally.
 */
class SnowMelt {

    private static final int LAYERS = 8;

    /** Where the last tick ran out of time, so the next one starts there. */
    private int resume;

    void tick(WorldServer world) {
        List<?> chunks = world.theChunkProviderServer.loadedChunks;
        int count = chunks.size();
        if (count == 0 || world.playerEntities.isEmpty()) return;
        // Every melted cell is more water to move, so wait while the water has plenty to do.
        if (CellularWater.waiting(world) > Config.blizzardMeltMaxWaitingCells) return;

        long started = System.nanoTime();
        long budget = Config.blizzardSnowBudgetMillis * 1000000L;
        VanillaWaterGrid grid = new VanillaWaterGrid(world);
        int[] players = RainHandler.playerChunks(world);
        int first = resume % count;
        resume = 0;
        for (int i = 0; i < count; i++) {
            int index = (first + i) % count;
            Chunk chunk = (Chunk) chunks.get(index);
            if (!RainHandler.nearPlayer(players, chunk, Config.blizzardSnowRadiusChunks)) continue;
            if (System.nanoTime() - started >= budget) {
                resume = index;
                break;
            }
            meltChunk(world, grid, chunk);
        }
    }

    private void meltChunk(WorldServer world, VanillaWaterGrid grid, Chunk chunk) {
        int interval = Config.blizzardMeltIntervalTicks;
        int offset = (chunk.xPosition * 7919 + chunk.zPosition * 104729) & 0x7FFFFFFF;
        long phase = (world.getTotalWorldTime() + offset) % interval;
        int pick = RainSchedule.start(phase, interval);
        int end = RainSchedule.end(phase, interval);
        // Water placed at the edge of loaded terrain would pull in more chunks.
        if (pick >= end || !SnowFall.neighboursLoaded(world, chunk.xPosition, chunk.zPosition)) return;

        for (; pick < end; pick++) {
            int column = RainSchedule.column(pick);
            meltColumn(world, grid, (chunk.xPosition << 4) + (column & 15), (chunk.zPosition << 4) + (column >> 4));
        }
    }

    private void meltColumn(WorldServer world, VanillaWaterGrid grid, int x, int z) {
        int ground = world.getPrecipitationHeight(x, z);
        if (ground <= 0) return;
        // Walks up to the topmost cell of the snow lying here.
        int y = ground;
        while (y < world.getHeight() && world.getBlock(x, y, z) == Blocks.snow_layer
            && (world.getBlockMetadata(x, y, z) & 7) == LAYERS - 1) y++;
        if (world.getBlock(x, y, z) != Blocks.snow_layer) y--;
        if (y < ground) return;

        int layers = (world.getBlockMetadata(x, y, z) & 7) + 1;
        if ((y - ground) * LAYERS + layers < 2) return;

        // Water on leaves would pour from every tree, so their snow just goes.
        int units = world.getBlock(x, ground - 1, z)
            .isLeaves(world, x, ground - 1, z) ? 0 : SnowDepth.waterUnits(layers, Config.blizzardMeltWaterPercent);
        // The sea takes its snow back without a trace.
        if (units == 0 || grid.isSea(x, y, z)) world.setBlock(x, y, z, Blocks.air, 0, 3);
        else grid.setAmount(x, y, z, units);
    }
}
