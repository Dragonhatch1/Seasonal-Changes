package com.seasonalchanges.water;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.BiomeDictionary;
import net.minecraftforge.event.terraingen.ChunkProviderEvent;
import net.minecraftforge.event.world.ChunkDataEvent;
import net.minecraftforge.event.world.WorldEvent;

import com.seasonalchanges.Config;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * One sea level for the whole overworld, in water units above normal. Rain raises it wherever players are.
 * <p>
 * Ocean water from the normal surface up is not simulated block by block: {@link VanillaWaterGrid} holds it at this
 * level, so it fills the land beside it and takes in water that runs into it. Loaded oceans are brought to a changed
 * level within a time budget, nearest players first, and each chunk remembers the level it was last brought to, so
 * oceans far from where it rained still match when they load. New overworld chunks are generated with their oceans
 * already at the current level, which costs nothing, where catching up later would cost a block change and a light
 * update for every layer.
 */
public class SeaLevel {

    private static final int UNITS = VanillaWater.MAX_UNITS;
    private static final String DATA_NAME = "seasonalchangesSea";
    private static final String CHUNK_TAG = "seasonalchangesSea";
    private static final String SPILL_TAG = "seasonalchangesSpill";
    /** Columns of a trapped-lake window: the chunk and one chunk all round it. */
    private static final int WINDOW = 48;
    private static final int TICKS_PER_SECOND = 20;
    private static final int SWEEP_TICKS = 600;
    private static final int COLUMNS = 256;

    /** The level and rain progress, saved with the world. */
    public static final class Data extends WorldSavedData {

        int level;
        /** Fraction of a unit of rain collected towards the next one. */
        double rainProgress;

        public Data(String name) {
            super(name);
        }

        @Override
        public void readFromNBT(NBTTagCompound tag) {
            level = tag.getInteger("level");
            rainProgress = tag.getDouble("rainProgress");
        }

        @Override
        public void writeToNBT(NBTTagCompound tag) {
            tag.setInteger("level", level);
            tag.setDouble("rainProgress", rainProgress);
        }
    }

    private static final class State {

        Data data;
        /** The level each chunk was last brought to; missing means normal. Chunk loads may fill it off thread. */
        final Map<Long, Integer> stamps = new ConcurrentHashMap<Long, Integer>();
        /**
         * Per chunk, the level each column holds before spilling over a rim (see {@link SpillHeights}), as unsigned
         * bytes indexed z * 16 + x. Worked out the first time the sea drops in that chunk, then saved with it.
         */
        final Map<Long, byte[]> spills = new ConcurrentHashMap<Long, byte[]>();
        int lakeChecks;
        long lakeNanos;

        /** Multiplies how fast rain raises the sea. Not saved: for testing. */
        double speed = 1;

        /** A gradual change started by command. */
        boolean changing;
        int target;
        double unitsPerTick;
        double moved;

        /** Where catching up stopped in a chunk that ran out of time. */
        long resumeChunk = Long.MIN_VALUE;
        int resumeColumn;

        int dueChunks;
        int loadedChunks;
        long ticks;
    }

    private static final ConcurrentHashMap<World, State> STATES = new ConcurrentHashMap<World, State>();

    /** Whether each biome id is an ocean, filled as biomes are met. Server thread only. */
    private static boolean[] oceanBiomes = new boolean[256];
    private static boolean[] knownBiomes = new boolean[256];

    // ---- Units and heights -------------------------------------------------------------------------------------

    /** Height of the sea surface in water units counted from y = 0. */
    static int surfaceUnits(int surfaceY, int level) {
        return (surfaceY + 1) * UNITS + level;
    }

    /** Water the sea holds in block y. */
    static int amountAt(int surfaceUnits, int y) {
        return Math.max(0, Math.min(UNITS, surfaceUnits - y * UNITS));
    }

    /** The highest block that belongs to the sea: the one holding its surface, or the empty one on top of it. */
    static int topY(int surfaceUnits) {
        return surfaceUnits / UNITS;
    }

    /** Units as blocks, such as "3", "2 5/8" or "-1/8". */
    static String describe(int units) {
        String sign = units < 0 ? "-" : "";
        int abs = Math.abs(units);
        int whole = abs / UNITS;
        int part = abs % UNITS;
        if (part == 0) return sign + whole;
        return sign + (whole > 0 ? whole + " " : "") + part + "/" + UNITS;
    }

    static int maxLevel() {
        return Config.seaMaxRiseBlocks * UNITS;
    }

    /** The lowest level, below normal and so negative, or 0. */
    static int minLevel() {
        return -Config.seaMaxDropBlocks * UNITS;
    }

    /** The lowest block the sea can hold at this level: the normal surface, or its own top when lower. */
    static int bottomY(int surfaceY, int level) {
        return Math.min(surfaceY, topY(surfaceUnits(surfaceY, level)));
    }

    // ---- State -------------------------------------------------------------------------------------------------

    /** Whether this world has a shared sea level. */
    public static boolean active(World world) {
        return Config.seaEnabled && Config.cellularWater
            && world != null
            && !world.isRemote
            && world.provider.dimensionId == 0;
    }

    /** Units above normal (negative below), or 0 where there is no shared sea level. Server thread only. */
    public static int level(World world) {
        return active(world) ? data(world).level : 0;
    }

    static void setLevel(World world, int units) {
        Data data = data(world);
        int clamped = Math.max(minLevel(), Math.min(maxLevel(), units));
        if (clamped == data.level) return;
        data.level = clamped;
        data.markDirty();
    }

    /** Moves the sea by this many units over this many seconds, or at once for 0 seconds. Returns the target. */
    static int change(World world, int units, double seconds) {
        State state = state(world);
        int level = level(world);
        int target = Math.max(minLevel(), Math.min(maxLevel(), level + units));
        if (seconds <= 0) {
            state.changing = false;
            setLevel(world, target);
        } else {
            state.changing = target != level;
            state.target = target;
            state.unitsPerTick = Math.abs(target - level) / (seconds * TICKS_PER_SECOND);
            state.moved = 0;
        }
        return target;
    }

    static void setSpeed(World world, double speed) {
        state(world).speed = speed;
    }

    static double speed(World world) {
        return state(world).speed;
    }

    /** Seconds left in a gradual change, or -1 if none is running. */
    static double secondsLeft(World world) {
        State state = state(world);
        if (!state.changing || state.unitsPerTick <= 0) return -1;
        return Math.abs(state.target - level(world)) / state.unitsPerTick / TICKS_PER_SECOND;
    }

    static int changeTarget(World world) {
        return state(world).target;
    }

    /** Loaded chunks not yet at the current level, as of the last tick. */
    static int dueChunks(World world) {
        return state(world).dueChunks;
    }

    static int loadedChunks(World world) {
        return state(world).loadedChunks;
    }

    /** Whether this chunk's ocean has been brought to the current level. */
    static boolean caughtUp(World world, int chunkX, int chunkZ) {
        return stamp(state(world), chunkX, chunkZ) == level(world);
    }

    static boolean isOcean(BiomeGenBase biome) {
        if (biome == null) return false;
        int id = biome.biomeID;
        if (id < 0) return BiomeDictionary.isBiomeOfType(biome, BiomeDictionary.Type.OCEAN);
        if (id >= knownBiomes.length) {
            int size = Math.max(id + 1, knownBiomes.length * 2);
            oceanBiomes = Arrays.copyOf(oceanBiomes, size);
            knownBiomes = Arrays.copyOf(knownBiomes, size);
        }
        if (!knownBiomes[id]) {
            oceanBiomes[id] = BiomeDictionary.isBiomeOfType(biome, BiomeDictionary.Type.OCEAN);
            knownBiomes[id] = true;
        }
        return oceanBiomes[id];
    }

    private static State state(World world) {
        State state = STATES.get(world);
        if (state == null) {
            state = new State();
            State earlier = STATES.putIfAbsent(world, state);
            if (earlier != null) state = earlier;
        }
        return state;
    }

    private static Data data(World world) {
        State state = state(world);
        if (state.data == null) {
            Data data = (Data) world.perWorldStorage.loadData(Data.class, DATA_NAME);
            if (data == null) {
                data = new Data(DATA_NAME);
                world.perWorldStorage.setData(DATA_NAME, data);
            }
            state.data = data;
        }
        return state.data;
    }

    private static long key(int chunkX, int chunkZ) {
        return ChunkKeys.key(chunkX, chunkZ);
    }

    private static int stamp(State state, int chunkX, int chunkZ) {
        Integer stamp = state.stamps.get(key(chunkX, chunkZ));
        return stamp == null ? 0 : stamp;
    }

    // ---- Events ------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public void onWorldTick(TickEvent.WorldTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.world instanceof WorldServer) || !active(event.world)) return;

        WorldServer world = (WorldServer) event.world;
        State state = state(world);
        Data data = data(world);

        if (world.isRaining()) {
            data.rainProgress += state.speed / ((double) Config.seaSecondsPerLevel * TICKS_PER_SECOND);
            if (data.rainProgress >= 1) {
                int whole = (int) data.rainProgress;
                data.rainProgress -= whole;
                setLevel(world, data.level + whole);
            }
            data.markDirty();
        }

        if (state.changing) {
            state.moved += state.unitsPerTick;
            int whole = (int) state.moved;
            if (whole > 0) {
                state.moved -= whole;
                int remaining = state.target - data.level;
                setLevel(world, data.level + Integer.signum(remaining) * Math.min(whole, Math.abs(remaining)));
            }
            if (data.level == state.target) state.changing = false;
        }

        if (++state.ticks % SWEEP_TICKS == 0) forgetUnloaded(world, state);
        catchUp(world, state, data.level);
    }

    /** Brings loaded oceans to the current level, nearest players first, within the time budget. */
    private static void catchUp(final WorldServer world, State state, int level) {
        List<Chunk> due = new ArrayList<Chunk>();
        List<?> loaded = world.theChunkProviderServer.loadedChunks;
        for (Object object : loaded) {
            Chunk chunk = (Chunk) object;
            if (stamp(state, chunk.xPosition, chunk.zPosition) == level) continue;
            // Changing water beside an unloaded chunk would load it, so chunks at the edge wait for their neighbours.
            if (!world.doChunksNearChunkExist((chunk.xPosition << 4) + 8, 0, (chunk.zPosition << 4) + 8, 16)) continue;
            due.add(chunk);
        }
        state.loadedChunks = loaded.size();
        state.dueChunks = due.size();
        if (due.isEmpty()) return;

        if (!world.playerEntities.isEmpty()) {
            Collections.sort(due, new Comparator<Chunk>() {

                @Override
                public int compare(Chunk a, Chunk b) {
                    return Double.compare(nearestPlayer(world, a), nearestPlayer(world, b));
                }
            });
        }

        long deadline = System.nanoTime() + Config.seaCatchUpMillis * 1000000L;
        VanillaWaterGrid grid = new VanillaWaterGrid(world);
        grid.batchClientSync();
        try {
            catchUpChunks(state, level, due, grid, deadline);
        } finally {
            grid.flushClientSync();
        }
    }

    private static void catchUpChunks(State state, int level, List<Chunk> due, VanillaWaterGrid grid, long deadline) {
        for (Chunk chunk : due) {
            int originX = chunk.xPosition << 4;
            int originZ = chunk.zPosition << 4;

            long key = key(chunk.xPosition, chunk.zPosition);
            int from = stamp(state, chunk.xPosition, chunk.zPosition);
            // Covers the old surface too: water left above a lowered sea is taken away, and the hollow below a raised
            // one is filled.
            int scanBottom = bottomY(Config.seaSurfaceY, Math.min(from, level));
            int scanTop = topY(surfaceUnits(Config.seaSurfaceY, Math.max(from, level)));

            // Water a rim holds in above the new sea stays as a lake. Only needed where water is taken away.
            byte[] spills = Config.seaKeepTrappedLakes && scanTop > topY(surfaceUnits(Config.seaSurfaceY, level))
                ? spills(state, grid, chunk)
                : null;

            int column = key == state.resumeChunk ? state.resumeColumn : 0;
            for (; column < COLUMNS; column++) {
                if (System.nanoTime() >= deadline) {
                    state.resumeChunk = key;
                    state.resumeColumn = column;
                    return;
                }
                grid.catchUpColumn(
                    chunk,
                    originX + (column & 15),
                    originZ + (column >> 4),
                    scanBottom,
                    scanTop,
                    spills == null ? 0 : spills[column] & 255);
            }
            state.stamps.put(key, level);
            state.resumeChunk = Long.MIN_VALUE;
            state.dueChunks--;
        }
    }

    private static double nearestPlayer(World world, Chunk chunk) {
        double x = (chunk.xPosition << 4) + 8;
        double z = (chunk.zPosition << 4) + 8;
        double nearest = Double.MAX_VALUE;
        for (Object object : world.playerEntities) {
            EntityPlayer player = (EntityPlayer) object;
            double dx = player.posX - x;
            double dz = player.posZ - z;
            nearest = Math.min(nearest, dx * dx + dz * dz);
        }
        return nearest;
    }

    /**
     * Drops the levels of chunks no longer loaded. Not done on unload: a chunk is unloaded before it is saved, and its
     * level must still be there to save.
     */
    private static void forgetUnloaded(World world, State state) {
        for (Iterator<Long> it = state.stamps.keySet()
            .iterator(); it.hasNext();) {
            long key = it.next();
            if (!world.getChunkProvider()
                .chunkExists(ChunkKeys.chunkX(key), ChunkKeys.chunkZ(key))) it.remove();
        }
        for (Iterator<Long> it = state.spills.keySet()
            .iterator(); it.hasNext();) {
            long key = it.next();
            if (!world.getChunkProvider()
                .chunkExists(ChunkKeys.chunkX(key), ChunkKeys.chunkZ(key))) it.remove();
        }
    }

    /**
     * Shapes a new overworld chunk's oceans to the current level while it is still a plain block array: before biome
     * surfaces, caves and structures, and before its light is first worked out. Generators other than the vanilla one
     * may not send this; their chunks catch up like old ones.
     */
    @SubscribeEvent
    public void onGenerate(ChunkProviderEvent.ReplaceBiomeBlocks event) {
        World world = event.world;
        if (world == null || !active(world) || event.metaArray == null || event.biomeArray == null) return;

        int level = level(world);
        if (level == 0) return;

        Block[] blocks = event.blockArray;
        int height = blocks.length / COLUMNS;
        int surface = surfaceUnits(Config.seaSurfaceY, level);
        int low = bottomY(Config.seaSurfaceY, level);
        int high = Math.min(height - 1, Math.max(topY(surface), Config.seaSurfaceY));

        // The chunk reads its blocks from this array as (x * 16 + z) * height + y.
        int[] floors = new int[COLUMNS];
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) floors[z * 16 + x] = groundTop(blocks, (x * 16 + z) * height, height) + 1;
        }
        // A lower sea leaves water that a rim holds in. Neighbouring chunks may not exist yet, so only basins inside
        // this one are found; the rest catch up later like any other water.
        int[] keep = level < 0 && Config.seaKeepTrappedLakes ? SpillHeights.compute(floors, 16) : null;

        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                // The chunk takes its biomes from this array as x + z * 16.
                if (!isOcean(event.biomeArray[x + z * 16])) continue;
                int column = z * 16 + x;
                shapeColumn(
                    blocks,
                    event.metaArray,
                    (x * 16 + z) * height,
                    floors[column],
                    surface,
                    low,
                    high,
                    keep == null ? 0 : keep[column]);
            }
        }
        state(world).stamps.put(key(event.chunkX, event.chunkZ), level);
    }

    /**
     * Sets the open water of one generated ocean column, from low to high, to the sea at this surface, except water
     * above the sea and below keepBelow, which a rim holds in.
     */
    private static void shapeColumn(Block[] blocks, byte[] metas, int base, int floor, int surface, int low, int high,
        int keepBelow) {
        int seaTop = topY(surface);
        for (int y = Math.max(low, floor); y <= high; y++) {
            if (y > seaTop && y < keepBelow) continue;
            int units = amountAt(surface, y);
            blocks[base + y] = units > 0 ? Blocks.water : null;
            metas[base + y] = (byte) (units > 0 ? VanillaWater.metaFromUnits(units) : 0);
        }
    }

    /** Terrain here is still a height field of stone, water and air: everything above the highest stone is open. */
    private static int groundTop(Block[] blocks, int base, int height) {
        int ground = height - 1;
        while (ground >= 0 && isOpen(blocks[base + ground])) ground--;
        return ground;
    }

    private static boolean isOpen(Block block) {
        return block == null || block == Blocks.air || block == Blocks.water;
    }

    @SubscribeEvent
    public void onChunkLoad(ChunkDataEvent.Load event) {
        if (!active(event.world)) return;
        NBTTagCompound tag = event.getData();
        long key = key(event.getChunk().xPosition, event.getChunk().zPosition);

        if (tag.hasKey(CHUNK_TAG)) state(event.world).stamps.put(key, tag.getInteger(CHUNK_TAG));
        if (tag.hasKey(SPILL_TAG)) {
            byte[] spill = tag.getByteArray(SPILL_TAG);
            if (spill.length == COLUMNS) state(event.world).spills.put(key, spill);
        }
    }

    @SubscribeEvent
    public void onChunkSave(ChunkDataEvent.Save event) {
        State state = STATES.get(event.world);
        if (state == null) return;

        int stamp = stamp(state, event.getChunk().xPosition, event.getChunk().zPosition);
        if (stamp != 0) event.getData()
            .setInteger(CHUNK_TAG, stamp);

        byte[] spill = state.spills.get(key(event.getChunk().xPosition, event.getChunk().zPosition));
        if (spill != null) event.getData()
            .setByteArray(SPILL_TAG, spill);
    }

    /** A chunk's spill levels, worked out over the window around it the first time they are needed. */
    private static byte[] spills(State state, VanillaWaterGrid grid, Chunk chunk) {
        long key = key(chunk.xPosition, chunk.zPosition);
        byte[] cached = state.spills.get(key);
        if (cached != null) return cached;

        long start = System.nanoTime();
        int margin = (WINDOW - 16) / 2;
        int originX = (chunk.xPosition << 4) - margin;
        int originZ = (chunk.zPosition << 4) - margin;
        int[] floors = new int[WINDOW * WINDOW];
        for (int z = 0; z < WINDOW; z++) {
            for (int x = 0; x < WINDOW; x++) floors[z * WINDOW + x] = grid.floorAt(originX + x, originZ + z);
        }
        int[] levels = SpillHeights.compute(floors, WINDOW);

        byte[] spill = new byte[COLUMNS];
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                spill[z << 4 | x] = (byte) Math.min(255, levels[(z + margin) * WINDOW + x + margin]);
            }
        }
        state.spills.put(key, spill);
        state.lakeChecks++;
        state.lakeNanos += System.nanoTime() - start;
        return spill;
    }

    /** How many chunks have had their trapped lakes worked out, and the average time each took. */
    static String lakeReport(World world) {
        State state = state(world);
        if (!Config.seaKeepTrappedLakes) return "Trapped lakes: off (sea.keepTrappedLakes).";
        if (state.lakeChecks == 0) return "Trapped lakes: no chunks checked yet (only done when the sea drops).";
        return String.format(
            "Trapped lakes: %d chunks checked since start, %.2f ms each on average (once per chunk, then saved).",
            state.lakeChecks,
            state.lakeNanos / 1e6 / state.lakeChecks);
    }

    @SubscribeEvent
    public void onWorldUnload(WorldEvent.Unload event) {
        STATES.remove(event.world);
    }
}
