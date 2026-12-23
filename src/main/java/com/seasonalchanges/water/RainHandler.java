package com.seasonalchanges.water;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.material.Material;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.chunk.Chunk;

import com.seasonalchanges.Config;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Adds water to exposed blocks in loaded chunks while it rains. */
public class RainHandler {

    @SubscribeEvent
    public void onWorldTick(TickEvent.WorldTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.world instanceof WorldServer)) return;

        WorldServer world = (WorldServer) event.world;
        if (!Config.rainEnabled || world.provider.hasNoSky || !world.isRaining()) return;

        VanillaWaterGrid grid = new VanillaWaterGrid(world);

        // Copied because placing water may load further chunks.
        List<?> chunks = new ArrayList<Object>(world.theChunkProviderServer.loadedChunks);
        int interval = Config.rainLimitByLoadedChunks
            ? RainSchedule.interval(Config.rainRaindropIntervalTicks, chunks.size())
            : Config.rainRaindropIntervalTicks;
        int radius = Config.rainPlayerRadiusChunks;
        int[] players = radius > 0 ? playerChunks(world) : null;
        for (Object loaded : chunks) {
            Chunk chunk = (Chunk) loaded;
            if (players != null && !nearPlayer(players, chunk, radius)) continue;
            rainOnChunk(world, grid, chunk, interval);
        }
    }

    /** The chunk coordinates of every player, as x, z pairs. */
    public static int[] playerChunks(World world) {
        List<?> players = world.playerEntities;
        int[] coords = new int[players.size() * 2];
        int count = 0;
        for (Object player : players) {
            net.minecraft.entity.player.EntityPlayer p = (net.minecraft.entity.player.EntityPlayer) player;
            coords[count++] = net.minecraft.util.MathHelper.floor_double(p.posX) >> 4;
            coords[count++] = net.minecraft.util.MathHelper.floor_double(p.posZ) >> 4;
        }
        return java.util.Arrays.copyOf(coords, count);
    }

    public static boolean nearPlayer(int[] players, Chunk chunk, int radius) {
        for (int i = 0; i < players.length; i += 2) {
            if (Math.abs(chunk.xPosition - players[i]) <= radius
                && Math.abs(chunk.zPosition - players[i + 1]) <= radius) {
                return true;
            }
        }
        return false;
    }

    private void rainOnChunk(World world, VanillaWaterGrid grid, Chunk chunk, int interval) {
        int originX = chunk.xPosition << 4;
        int originZ = chunk.zPosition << 4;

        // Each chunk starts at a different point so they do not all update on the same tick.
        int offset = (chunk.xPosition * 7919 + chunk.zPosition * 104729) & 0x7FFFFFFF;
        long phase = (world.getTotalWorldTime() + offset) % interval;

        int end = RainSchedule.end(phase, interval);
        for (int pick = RainSchedule.start(phase, interval); pick < end; pick++) {
            int column = RainSchedule.column(pick);
            rainOnColumn(world, grid, originX + (column & 15), originZ + (column >> 4));
        }
    }

    private void rainOnColumn(World world, VanillaWaterGrid grid, int x, int z) {
        // Water placed at the edge of loaded terrain would pull in more chunks.
        if (!world.doChunksNearChunkExist(x, 0, z, 1)) return;

        // The space above the highest block that stops rain: solid ground or water.
        int y = world.getPrecipitationHeight(x, z);
        // Rain drips through leaves and lands on whatever is beneath the canopy.
        if (isLeaves(world, x, y - 1, z)) y = belowLeaves(world, x, y - 1, z);
        // Rain on the sea raises the shared sea level instead (see SeaLevel), the same everywhere.
        if (grid.isSea(x, y - 1, z) || grid.drainsToSea(x, y, z)) return;
        // An ocean not yet brought to the current level. Lakes a lowered sea left behind are not sea and do fill.
        if (grid.isSeaSurface(x, y - 1, z) && !SeaLevel.caughtUp(world, x >> 4, z >> 4)) return;
        BiomeGenBase biome = world.getBiomeGenForCoords(x, z);
        if (!biome.canSpawnLightningBolt() || biome.getFloatTemperature(x, y, z) < 0.15F) return;

        int surface = grid.amount(x, y - 1, z);
        if (surface > 0 && surface < VanillaWater.MAX_UNITS) y--;

        WaterFlow.pour(grid, x, y, z, 1, VanillaWater.MAX_UNITS);
    }

    /** The space above the highest ground or water under the leaf block at y. */
    private static int belowLeaves(World world, int x, int y, int z) {
        while (y > 0) {
            Material material = world.getBlock(x, y - 1, z)
                .getMaterial();
            boolean stops = material.blocksMovement() || material.isLiquid();
            if (stops && !isLeaves(world, x, y - 1, z)) break;
            y--;
        }
        return y;
    }

    private static boolean isLeaves(World world, int x, int y, int z) {
        return world.getBlock(x, y, z)
            .isLeaves(world, x, y, z);
    }
}
