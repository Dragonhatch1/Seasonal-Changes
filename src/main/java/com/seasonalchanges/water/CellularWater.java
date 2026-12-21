package com.seasonalchanges.water;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import net.minecraft.world.World;
import net.minecraftforge.common.ForgeModContainer;
import net.minecraftforge.event.world.ChunkDataEvent;
import net.minecraftforge.event.world.WorldEvent;

import com.seasonalchanges.Config;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * The cellular water engine. Each world keeps a list of water that might still move and works through it within a time
 * budget every tick, in place of one scheduled block update per water block.
 */
public class CellularWater {

    private static final String TAG = "seasonalchangesWater";
    private static final int STATS_TICKS = 20;

    /** One world's waiting water and recent cost. */
    private static final class Simulation {

        final ActiveCells cells = new ActiveCells();
        int ticksSinceStep;

        /** Totals for the second being measured, and those of the last full one. */
        int ticks;
        long nanos;
        int updates;
        int changes;
        int bursts;
        int lightChecksSkipped;
        int deferrals;
        final int[] flips = new int[WaterGrid.Cause.values().length];
        final int[] depths = new int[WaterGrid.Cause.values().length];
        String report = "no measurements yet";

        void record(long tickNanos, int tickUpdates, int tickDeferrals, VanillaWaterGrid grid) {
            nanos += tickNanos;
            updates += tickUpdates;
            changes += grid.changes();
            bursts += grid.bursts();
            lightChecksSkipped += grid.lightChecksSkipped();
            deferrals += tickDeferrals;
            for (WaterGrid.Cause cause : WaterGrid.Cause.values()) {
                flips[cause.ordinal()] += grid.flips(cause);
                depths[cause.ordinal()] += grid.depths(cause);
            }
            if (++ticks < STATS_TICKS) return;

            StringBuilder split = new StringBuilder();
            int flipTotal = 0;
            for (WaterGrid.Cause cause : WaterGrid.Cause.values()) {
                int i = cause.ordinal();
                flipTotal += flips[i];
                if (flips[i] + depths[i] == 0) continue;
                split.append(
                    String.format(
                        "\n  %s: %.1f water/air, %.1f depth",
                        cause.name()
                            .toLowerCase(),
                        (double) flips[i] / ticks,
                        (double) depths[i] / ticks));
            }
            report = String.format(
                "%.2f ms, %d updates, %d block changes (%.1f water/air) per tick",
                nanos / 1e6 / ticks,
                updates / ticks,
                changes / ticks,
                (double) flipTotal / ticks)
                + String.format(
                    "\n  %.1f light checks skipped, %.2f chunk resends (over clumpingThreshold), %.1f chunks deferred",
                    (double) lightChecksSkipped / ticks,
                    (double) bursts / ticks,
                    (double) deferrals / ticks)
                + split;
            ticks = 0;
            bursts = 0;
            lightChecksSkipped = 0;
            deferrals = 0;
            nanos = 0;
            updates = 0;
            changes = 0;
            Arrays.fill(flips, 0);
            Arrays.fill(depths, 0);
        }
    }

    /** Cells read from a saved chunk, held until the server thread takes them. */
    private static final class Loaded {

        final World world;
        final int chunkX;
        final int chunkZ;
        final int[] cells;

        Loaded(World world, int chunkX, int chunkZ, int[] cells) {
            this.world = world;
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
            this.cells = cells;
        }
    }

    private static final Map<World, Simulation> SIMULATIONS = new HashMap<World, Simulation>();
    /** Chunks may be read off the server thread. */
    private static final Queue<Loaded> LOADED = new ConcurrentLinkedQueue<Loaded>();

    private static Simulation simulation(World world) {
        Simulation simulation = SIMULATIONS.get(world);
        if (simulation == null) {
            simulation = new Simulation();
            SIMULATIONS.put(world, simulation);
        }
        return simulation;
    }

    /** The cells waiting in this world, or null for a client world. Lets a caller wake many cells with one lookup. */
    static ActiveCells cellsFor(World world) {
        return world.isRemote ? null : simulation(world).cells;
    }

    /** Has the water at this position looked at in the next step. */
    public static void wake(World world, int x, int y, int z) {
        if (world.isRemote || y < 0 || y >= world.getHeight()) return;
        simulation(world).cells.add(x, y, z);
    }

    static String stats(World world) {
        Simulation simulation = simulation(world);
        return simulation.cells.size() + " cells waiting; " + simulation.report;
    }

    private static void takeLoaded() {
        Loaded loaded;
        while ((loaded = LOADED.poll()) != null) {
            simulation(loaded.world).cells.load(loaded.chunkX, loaded.chunkZ, loaded.cells);
        }
    }

    @SubscribeEvent
    public void onWorldTick(TickEvent.WorldTickEvent event) {
        World world = event.world;
        if (event.phase != TickEvent.Phase.END || world.isRemote || !Config.cellularWater) return;

        takeLoaded();
        Simulation simulation = simulation(world);
        ActiveCells cells = simulation.cells;

        long start = System.nanoTime();
        long deadline = start + Config.waterBudgetMillis * 1000000L;
        VanillaWaterGrid grid = new VanillaWaterGrid(world);
        int updates = 0;

        cells.resumeDeferred();
        simulation.ticksSinceStep++;
        if (cells.passDone() && simulation.ticksSinceStep >= Config.waterTicksPerStep && cells.beginPass()) {
            simulation.ticksSinceStep = 0;
        }

        // One step writes up to about five blocks, so stop a chunk short of the threshold.
        int chunkCap = Math.max(1, Math.min(Config.waterMaxChangesPerChunk, ForgeModContainer.clumpingThreshold - 8));
        int deferrals = 0;
        int[] position = new int[3];
        while (grid.changes() < Config.waterMaxChangesPerTick && cells.poll(position)) {
            int x = position[0];
            int y = position[1];
            int z = position[2];
            // An unloaded chunk was saved with its waiting cells, which come back when it loads.
            if (!world.getChunkProvider()
                .chunkExists(x >> 4, z >> 4)) {
                cells.dropChunk(x >> 4, z >> 4);
                continue;
            }
            if (grid.chunkChanges(x >> 4, z >> 4) >= chunkCap) {
                cells.deferChunk();
                deferrals++;
                continue;
            }
            if (grid.isSea(x, y, z)) grid.seaStep(x, y, z);
            else VanillaWater.step(world, grid, x, y, z, world.rand);
            if ((++updates & 15) == 0 && System.nanoTime() >= deadline) break;
        }

        simulation.record(System.nanoTime() - start, updates, deferrals, grid);
    }

    @SubscribeEvent
    public void onChunkLoad(ChunkDataEvent.Load event) {
        if (event.world.isRemote || !event.getData()
            .hasKey(TAG)) return;

        LOADED.add(
            new Loaded(
                event.world,
                event.getChunk().xPosition,
                event.getChunk().zPosition,
                event.getData()
                    .getIntArray(TAG)));
    }

    @SubscribeEvent
    public void onChunkSave(ChunkDataEvent.Save event) {
        if (event.world.isRemote) return;

        takeLoaded();
        Simulation simulation = SIMULATIONS.get(event.world);
        if (simulation == null) return;

        int[] cells = simulation.cells.save(event.getChunk().xPosition, event.getChunk().zPosition);
        if (cells != null) event.getData()
            .setIntArray(TAG, cells);
    }

    @SubscribeEvent
    public void onWorldUnload(WorldEvent.Unload event) {
        takeLoaded();
        SIMULATIONS.remove(event.world);
    }
}
