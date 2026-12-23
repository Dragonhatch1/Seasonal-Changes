package com.seasonalchanges.blizzard;

import net.minecraft.block.Block;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.init.Blocks;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;

import com.seasonalchanges.Config;
import com.seasonalchanges.water.RainHandler;
import com.seasonalchanges.water.RainSchedule;
import com.seasonalchanges.water.VanillaWaterGrid;

/**
 * Lays snow while a blizzard blows: layer by layer on the columns near players, deeper where the wind drops it. Snow is
 * written so that only clients are told, which leaves cables, redstone and other neighbours alone.
 */
class SnowFall {

    /** Layers in a full block of snow. */
    private static final int LAYERS = 8;
    /** Block light at which snow will not settle, as in vanilla, so torches keep paths clear. */
    private static final int MELTING_LIGHT = 10;
    /** How far along the wind the ground is looked at, in blocks. */
    private static final int LOOK = 3;
    /** Flag for block writes: tell clients only. */
    private static final int CLIENTS = 2;
    private static final int[][] SIDES = { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } };
    /** Ticks the figures for /blizzard status cover. */
    private static final int STAT_TICKS = 100;

    private final int[] changedByTick = new int[STAT_TICKS];
    private final long[] nanosByTick = new long[STAT_TICKS];
    private int statTick;
    private final SnowPicks picks = new SnowPicks();

    private VanillaWaterGrid grid;

    void tick(WorldServer world, float intensity, double windAngle, int interval) {
        long started = System.nanoTime();
        long budget = Config.blizzardSnowBudgetMillis * 1000000L;
        int changed = 0;

        queueNearPlayers(world, picks, world.getTotalWorldTime(), interval);
        if (intensity > 0 && !picks.isEmpty()) {
            grid = new VanillaWaterGrid(world);
            while (!picks.isEmpty() && System.nanoTime() - started < budget) {
                changed += snowOnBatch(world, picks.next(), intensity, windAngle);
            }
            grid = null;
        }

        changedByTick[statTick] = changed;
        nanosByTick[statTick] = System.nanoTime() - started;
        statTick = (statTick + 1) % STAT_TICKS;
    }

    /** What snowfall has cost over the last few seconds, for /blizzard status. */
    String stats() {
        int changed = 0;
        long nanos = 0;
        long worst = 0;
        for (int i = 0; i < STAT_TICKS; i++) {
            changed += changedByTick[i];
            nanos += nanosByTick[i];
            worst = Math.max(worst, nanosByTick[i]);
        }
        return String.format(
            "Snowfall over the last %d ticks: %.2f columns changed a tick, %.3f ms a tick, worst %.3f ms.",
            STAT_TICKS,
            changed / (double) STAT_TICKS,
            nanos / 1e6 / STAT_TICKS,
            worst / 1e6);
    }

    /**
     * Queues the columns due at this time in the chunks near players, or in every loaded chunk if the radius is 0. The
     * time goes up by one a tick, on whatever clock the caller keeps.
     */
    static void queueNearPlayers(WorldServer world, SnowPicks picks, long time, int interval) {
        picks.begin(time);
        int radius = Config.blizzardSnowRadiusChunks;
        int[] players = radius > 0 ? RainHandler.playerChunks(world) : null;
        int near = 0;
        for (Object loaded : world.theChunkProviderServer.loadedChunks) {
            Chunk chunk = (Chunk) loaded;
            if (players != null && !RainHandler.nearPlayer(players, chunk, radius)) continue;
            near++;
            picks.add(chunk.xPosition, chunk.zPosition, time, interval);
        }
        picks.trim(near);
    }

    private int snowOnBatch(WorldServer world, SnowPicks.Batch batch, float intensity, double windAngle) {
        // Drift checks read the neighbouring chunks, and must never load them.
        if (!neighboursLoaded(world, batch.chunkX, batch.chunkZ)) return 0;

        int changed = 0;
        for (int pick = batch.start; pick < batch.end; pick++) {
            // Picks are thinned at random: changing the interval instead would make the schedule jump.
            if (world.rand.nextFloat() >= intensity) continue;
            int column = RainSchedule.column(pick);
            int x = (batch.chunkX << 4) + (column & 15);
            int z = (batch.chunkZ << 4) + (column >> 4);
            if (snowOnColumn(world, x, z, windAngle)) changed++;
        }
        return changed;
    }

    static boolean neighboursLoaded(WorldServer world, int chunkX, int chunkZ) {
        for (int x = chunkX - 1; x <= chunkX + 1; x++) {
            for (int z = chunkZ - 1; z <= chunkZ + 1; z++) {
                if (!world.getChunkProvider()
                    .chunkExists(x, z)) return false;
            }
        }
        return true;
    }

    /** Snows on one column. Returns whether anything changed. */
    private boolean snowOnColumn(WorldServer world, int x, int z, double windAngle) {
        int ground = world.getPrecipitationHeight(x, z);
        if (ground <= 0) return false;
        int y = ground;
        while (y < world.getHeight() - 1 && isFullSnow(world, x, y, z)) y++;

        if (!world.func_147478_e(x, y, z, false)) return false;
        if (world.getSavedLightValue(EnumSkyBlock.Block, x, y, z) >= MELTING_LIGHT) return false;

        Block block = world.getBlock(x, y, z);
        boolean snow = block == Blocks.snow_layer;
        if (!snow && !block.isAir(world, x, y, z) && block != Blocks.tallgrass && block != Blocks.deadbush) {
            return false;
        }
        int depth = (y - ground) * LAYERS + (snow ? layers(world, x, y, z) : 0);
        if (depth == 0 && refreeze(world, x, y - 1, z)) return true;

        int change = change(world, x, ground, z, depth, windAngle);
        if (change < 0) return removeLayer(world, x, y, z);
        boolean added = false;
        for (int i = 0; i < change; i++) {
            if (isFullSnow(world, x, y, z)) y++;
            if (!addLayer(world, x, y, z)) break;
            added = true;
        }
        return added;
    }

    /** What the drift rules say for this column. */
    private int change(WorldServer world, int x, int ground, int z, int depth, double windAngle) {
        double windX = Math.cos(windAngle);
        double windZ = Math.sin(windAngle);
        int upwind = 0;
        int downwind = 0;
        int wall = ground;
        int beside = ground;
        for (int step = 1; step <= LOOK; step++) {
            int dx = (int) Math.round(windX * step);
            int dz = (int) Math.round(windZ * step);
            int up = world.getPrecipitationHeight(x - dx, z - dz);
            int down = world.getPrecipitationHeight(x + dx, z + dz);
            if (step == 1) {
                wall = Math.max(ground, Math.max(up, down));
                beside = down;
            }
            upwind = Math.max(upwind, up);
            downwind = Math.max(downwind, down);
        }
        Block below = world.getBlock(x, ground - 1, z);
        SnowDepth.Kind kind = SnowDepth.kind(ground, upwind, downwind, beside, below.isLeaves(world, x, ground - 1, z));

        int shallowest = Integer.MAX_VALUE;
        for (int[] side : SIDES) {
            shallowest = Math.min(shallowest, depthAt(world, x + side[0], z + side[1]));
        }
        return SnowDepth.change(
            kind,
            depth,
            shallowest,
            (wall - ground) * LAYERS,
            Config.blizzardMaxLayers,
            Config.blizzardMaxDriftLayers,
            world.rand.nextFloat());
    }

    /** Layers of snow lying on the ground of this column. */
    private static int depthAt(WorldServer world, int x, int z) {
        int y = world.getPrecipitationHeight(x, z);
        int depth = 0;
        while (y < world.getHeight() && world.getBlock(x, y, z) == Blocks.snow_layer) {
            int layers = layers(world, x, y, z);
            depth += layers;
            if (layers < LAYERS) break;
            y++;
        }
        return depth;
    }

    private static int layers(WorldServer world, int x, int y, int z) {
        return (world.getBlockMetadata(x, y, z) & 7) + 1;
    }

    private static boolean isFullSnow(WorldServer world, int x, int y, int z) {
        return world.getBlock(x, y, z) == Blocks.snow_layer && layers(world, x, y, z) == LAYERS;
    }

    /** Puts one more layer at y: on the snow there, or as new snow in air or over grass. Nothing drops. */
    private boolean addLayer(WorldServer world, int x, int y, int z) {
        if (y >= world.getHeight() || occupied(world, x, y, z)) return false;
        Block block = world.getBlock(x, y, z);
        if (block == Blocks.snow_layer) {
            int layers = layers(world, x, y, z);
            return layers < LAYERS && world.setBlockMetadataWithNotify(x, y, z, layers, CLIENTS);
        }
        boolean room = block.isAir(world, x, y, z) || block == Blocks.tallgrass || block == Blocks.deadbush;
        return room && Blocks.snow_layer.canPlaceBlockAt(world, x, y, z)
            && world.setBlock(x, y, z, Blocks.snow_layer, 0, CLIENTS);
    }

    /** Takes off the top layer. y is the cell the next layer would go in. */
    private boolean removeLayer(WorldServer world, int x, int y, int z) {
        // The top cell is full, so the next layer would start the cell above it.
        if (world.getBlock(x, y, z) != Blocks.snow_layer) y--;
        if (world.getBlock(x, y, z) != Blocks.snow_layer) return false;
        int layers = layers(world, x, y, z);
        return layers > 1 ? world.setBlockMetadataWithNotify(x, y, z, layers - 2, CLIENTS)
            : world.setBlock(x, y, z, Blocks.air, 0, CLIENTS);
    }

    /** Whether something living stands where the snow would rise, and could sink into it. */
    private static boolean occupied(WorldServer world, int x, int y, int z) {
        AxisAlignedBB cell = AxisAlignedBB.getBoundingBox(x, y, z, x + 1, y + 1, z + 1);
        return !world.getEntitiesWithinAABB(EntityLivingBase.class, cell)
            .isEmpty();
    }

    /**
     * Turns a film of water into as many layers of snow, on solid ground or on the snow already under it. Meltwater
     * leaves such films: no snow could settle there otherwise, and one lying on deep snow would hang above it.
     */
    private boolean refreeze(WorldServer world, int x, int y, int z) {
        if (!VanillaWaterGrid.isVanillaWater(world.getBlock(x, y, z)) || grid.isSea(x, y, z)) return false;
        int units = grid.amount(x, y, z);
        if (units < 1 || units > 2 || occupied(world, x, y, z)) return false;

        if (world.getBlock(x, y - 1, z) == Blocks.snow_layer && !isFullSnow(world, x, y - 1, z)) {
            int total = layers(world, x, y - 1, z) + units;
            world.setBlockMetadataWithNotify(x, y - 1, z, Math.min(total, LAYERS) - 1, CLIENTS);
            // What the cell below cannot hold stays up here.
            return total > LAYERS ? world.setBlock(x, y, z, Blocks.snow_layer, total - LAYERS - 1, CLIENTS)
                : world.setBlock(x, y, z, Blocks.air, 0, CLIENTS);
        }
        return Blocks.snow_layer.canPlaceBlockAt(world, x, y, z)
            && world.setBlock(x, y, z, Blocks.snow_layer, units - 1, CLIENTS);
    }
}
