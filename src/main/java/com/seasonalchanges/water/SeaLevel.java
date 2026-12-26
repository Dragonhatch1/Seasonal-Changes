package com.seasonalchanges.water;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.event.world.ChunkDataEvent;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.event.world.WorldEvent;

import com.seasonalchanges.Config;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * One sea level for the whole overworld, in water units above normal. Rain raises it wherever players are, unless
 * rain.enabled is off, which also stops runoff from raising it.
 * <p>
 * Ocean and beach water from the normal surface up is not simulated block by block: {@link VanillaWaterGrid} holds it
 * at this
 * level, so it fills the land beside it and takes in water that runs into it. Loaded oceans are brought to a changed
 * level within a time budget, nearest players first, and each chunk remembers the level it was last brought to, so
 * oceans far from where it rained still match when they load. New overworld chunks are generated with their oceans
 * already at the current level, which costs nothing, where catching up later would cost a block change and a light
 * update for every layer.
 * <p>
 * Low ground joined to an ocean or beach (see {@link SeaReach}) belongs to the sea too, whatever its biome, except
 * rivers beyond their mouths. Which columns those are is worked out from the loaded terrain the first time a chunk
 * needs it.
 * <p>
 * Ground behind a rim or wall higher than the sea stays out of it (see {@link SpillHeights}), whether that holds water
 * in or keeps it out. Building or digging nearby has the rims looked at again.
 */
public class SeaLevel {

    private static final int UNITS = VanillaWater.MAX_UNITS;
    private static final String DATA_NAME = "seasonalchangesSea";
    private static final String CHUNK_TAG = "seasonalchangesSea";
    private static final String SPILL_TAG = "seasonalchangesSpill";
    private static final String JOINED_TAG = "seasonalchangesJoinedMouths";
    private static final String PENDING_TAG = "seasonalchangesPending";
    private static final String PARTIAL_TAG = "seasonalchangesPartial";
    /** Set on chunks whose spill levels were up to date when saved. */
    private static final String RIMS_TAG = "seasonalchangesRimsChecked";
    /** Ticks without building nearby before rims are looked at again, and between tries at the edge of loaded land. */
    private static final int RIM_TICKS = 40;
    /** Columns of a trapped-lake window: the chunk and one chunk all round it. */
    private static final int WINDOW = 48;
    private static final int TICKS_PER_SECOND = 20;
    private static final int SWEEP_TICKS = 600;
    /** Fewest ticks between looks through all loaded chunks for work. */
    private static final int SCAN_TICKS = 10;
    private static final int COLUMNS = 256;

    /** The level and rain progress, saved with the world. */
    public static final class Data extends WorldSavedData {

        int level;
        /** Fraction of a unit of rain collected towards the next one. */
        double rainProgress;
        /** Water taken in towards the next unit of a lowered sea. Negative when the sea has given out more. */
        int runoff;
        /** Ticks since runoff last raised the sea, counted no further than the wait between rises. */
        int ticksSinceRunoff;

        public Data(String name) {
            super(name);
        }

        @Override
        public void readFromNBT(NBTTagCompound tag) {
            level = tag.getInteger("level");
            rainProgress = tag.getDouble("rainProgress");
            runoff = tag.getInteger("runoff");
            ticksSinceRunoff = tag.getInteger("ticksSinceRunoff");
        }

        @Override
        public void writeToNBT(NBTTagCompound tag) {
            tag.setInteger("level", level);
            tag.setDouble("rainProgress", rainProgress);
            tag.setInteger("runoff", runoff);
            tag.setInteger("ticksSinceRunoff", ticksSinceRunoff);
        }
    }

    private static final class State {

        Data data;
        /** The level each chunk was last brought to; missing means normal. Chunk loads may fill it off thread. */
        final Map<Long, Integer> stamps = new ConcurrentHashMap<Long, Integer>();
        /**
         * Per chunk, the level each column holds before spilling over a rim (see {@link SpillHeights}), as unsigned
         * bytes indexed z * 16 + x. Worked out the first time the sea changes in that chunk, then saved with it. All 0
         * in a chunk without sea columns.
         */
        final Map<Long, byte[]> spills = new ConcurrentHashMap<Long, byte[]>();
        /** Chunks whose spill levels may be out of date, and the tick from which to work them out again. */
        final Map<Long, Long> staleRims = new ConcurrentHashMap<Long, Long>();
        int lakeChecks;
        long lakeNanos;
        /**
         * Per chunk, 1 for each column joined to the sea, indexed z * 16 + x. Saved with the chunk. Pending chunks
         * have had theirs worked out but not yet been brought to the level with it.
         */
        final Map<Long, byte[]> joined = new ConcurrentHashMap<Long, byte[]>();
        final Set<Long> pending = Collections.newSetFromMap(new ConcurrentHashMap<Long, Boolean>());
        /**
         * Per chunk only partly brought to a level, the lowest and highest level tried since it was last finished. Some
         * of its columns may hold water at any of them. Saved with the chunk.
         */
        final Map<Long, int[]> partial = new ConcurrentHashMap<Long, int[]>();
        int joinChecks;
        long joinNanos;

        /** Water the sea has taken in, less what it gave out, since the last tick. */
        int intake;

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
        /** The level it was being brought to. At another one the chunk starts over. */
        int resumeLevel;

        /** Loaded chunks to bring to the level, nearest players first, as of the last scan. */
        final ArrayDeque<Chunk> due = new ArrayDeque<Chunk>();
        /** Set when a chunk loads: it may need work, or be the neighbour one was waiting for. */
        boolean chunksLoaded = true;
        int scannedLevel;
        long lastScan = -SCAN_TICKS;
        long ticks;
    }

    private static final ConcurrentHashMap<World, State> STATES = new ConcurrentHashMap<World, State>();

    /** Whether each biome id belongs to the sea (ocean or beach), filled as biomes are met. Server thread only. */
    private static boolean[] seaBiomes = new boolean[256];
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
        // Stops with the surface at y = 0: the height sums do not hold below the world.
        return -Math.min(Config.seaMaxDropBlocks, Config.seaSurfaceY + 1) * UNITS;
    }

    /**
     * The lowest block that belongs to the sea at this level: the normal surface, or the block holding the sea's top
     * water when that is lower. Never the empty block on top, or nothing would keep the surface below it level.
     */
    static int bottomY(int surfaceY, int level) {
        return Math.min(surfaceY, topY(surfaceUnits(surfaceY, level) - 1));
    }

    /** Whether a column that holds water up to this height before spilling holds it above the sea, as a lake. */
    static boolean isLake(int spillHeight, int surfaceUnits) {
        return spillHeight * UNITS > surfaceUnits;
    }

    /**
     * Whether a column stays out of a sea at this surface, behind a rim at least that high. Unlike {@link #isLake} this
     * takes in a sea level with the top of the rim, which does not yet run over it.
     */
    static boolean keepsOut(int spillHeight, int surfaceUnits) {
        return spillHeight > 0 && spillHeight * UNITS >= surfaceUnits;
    }

    /** Most water given out that later intake has to make up first, in unit rises. */
    private static final int MAX_DEBT = 8;

    /**
     * The runoff banked after this much more intake. At most one rise is held ready, so the sea does not keep rising
     * long after the water stops, and the debt is capped so one large breach cannot block it for good.
     */
    static int bank(int banked, int intake, int perLevel) {
        long total = (long) banked + intake;
        return (int) Math.max(-(long) MAX_DEBT * perLevel, Math.min(perLevel, total));
    }

    // ---- State -------------------------------------------------------------------------------------------------

    /** Whether this world has a shared sea level. */
    public static boolean active(World world) {
        return Config.seaEnabled && world != null && !world.isRemote && world.provider.dimensionId == 0;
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

    /** Records water flowing into the sea, or out of it when negative. */
    static void takeIn(World world, int units) {
        state(world).intake += units;
    }

    /** Raises the sea by the water running into it, up to the runoff ceiling and no faster than the configured rate. */
    private static void runoff(World world, State state, Data data) {
        int intake = state.intake;
        state.intake = 0;
        int wait = Config.seaRunoffSecondsPerLevel * TICKS_PER_SECOND;
        if (data.ticksSinceRunoff < wait) {
            data.ticksSinceRunoff++;
            data.markDirty();
        }
        int perLevel = Config.seaRunoffUnitsPerLevel;
        if (!Config.rainEnabled || perLevel <= 0 || data.level >= runoffCeiling() || state.changing) {
            if (data.runoff != 0) {
                data.runoff = 0;
                data.markDirty();
            }
            return;
        }
        int banked = bank(data.runoff, intake, perLevel);
        if (banked >= perLevel && data.ticksSinceRunoff >= wait) {
            banked -= perLevel;
            data.ticksSinceRunoff = 0;
            setLevel(world, data.level + 1);
        }
        if (banked != data.runoff) {
            data.runoff = banked;
            data.markDirty();
        }
    }

    /** The level runoff stops at, in units: normal unless set higher, and never above the sea's highest. */
    static int runoffCeiling() {
        return Math.min(maxLevel(), Config.seaRunoffMaxBlocks * UNITS);
    }

    static int bankedRunoff(World world) {
        return data(world).runoff;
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

    /** Loaded chunks not yet at the current level, as of the last scan. */
    static int dueChunks(World world) {
        return state(world).due.size();
    }

    static int loadedChunks(World world) {
        return ((WorldServer) world).theChunkProviderServer.loadedChunks.size();
    }

    /** Whether this chunk's ocean has been brought to the current level. */
    static boolean caughtUp(World world, int chunkX, int chunkZ) {
        State state = state(world);
        return settled(state, chunkX, chunkZ, level(world));
    }

    private static boolean settled(State state, int chunkX, int chunkZ, int level) {
        long key = key(chunkX, chunkZ);
        if (stamp(state, chunkX, chunkZ) != level || state.pending.contains(key) || state.partial.containsKey(key)) {
            return false;
        }
        // Away from normal, a chunk also needs its joined columns and rims, even when its oceans were generated in
        // place.
        return level == 0
            || state.joined.containsKey(key) && (!Config.seaKeepTrappedLakes || state.spills.containsKey(key));
    }

    /** The chunk's columns joined to the sea, or null if not yet worked out. */
    static byte[] joinedColumns(World world, int chunkX, int chunkZ) {
        return state(world).joined.get(key(chunkX, chunkZ));
    }

    /**
     * Whether a rim or wall keeps this column (z * 16 + x) apart from a sea at this surface, which makes any water in
     * it
     * a lake. Only known once the sea has changed in the chunk; until then its columns all follow the sea.
     */
    static boolean holdsLake(World world, int chunkX, int chunkZ, int column, int surfaceUnits) {
        return keepsOut(spill(world, chunkX, chunkZ, column), surfaceUnits);
    }

    /** As {@link #holdsLake}, but only behind a rim higher than the sea, which a level beach is not. */
    static boolean walledOff(World world, int chunkX, int chunkZ, int column, int surfaceUnits) {
        return isLake(spill(world, chunkX, chunkZ, column), surfaceUnits);
    }

    private static int spill(World world, int chunkX, int chunkZ, int column) {
        if (!Config.seaKeepTrappedLakes) return 0;
        byte[] spills = state(world).spills.get(key(chunkX, chunkZ));
        return spills == null ? 0 : spills[column] & 255;
    }

    static boolean isSeaBiome(BiomeGenBase biome) {
        if (biome == null) return false;
        int id = biome.biomeID;
        if (id < 0) return isCoastOrOcean(biome);
        if (id >= knownBiomes.length) {
            int size = Math.max(id + 1, knownBiomes.length * 2);
            seaBiomes = Arrays.copyOf(seaBiomes, size);
            knownBiomes = Arrays.copyOf(knownBiomes, size);
        }
        if (!knownBiomes[id]) {
            seaBiomes[id] = isCoastOrOcean(biome);
            knownBiomes[id] = true;
        }
        return seaBiomes[id];
    }

    /** Beaches count, or their water would stay at the old height in a ring around the land. */
    private static boolean isCoastOrOcean(BiomeGenBase biome) {
        return BiomeDictionary.isBiomeOfType(biome, BiomeDictionary.Type.OCEAN)
            || BiomeDictionary.isBiomeOfType(biome, BiomeDictionary.Type.BEACH);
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

    /** The lowest and highest of these levels, given those so far, or null for none yet. */
    static int[] widen(int[] range, int level) {
        if (range == null) return new int[] { level, level };
        return new int[] { Math.min(range[0], level), Math.max(range[1], level) };
    }

    // ---- Events ------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public void onWorldTick(TickEvent.WorldTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.world instanceof WorldServer) || !active(event.world)) return;

        WorldServer world = (WorldServer) event.world;
        State state = state(world);
        Data data = data(world);

        if (Config.rainEnabled && world.isRaining()) {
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

        runoff(world, state, data);

        if (++state.ticks % SWEEP_TICKS == 0) forgetUnloaded(world, state);
        recheckRims(world, state, data.level);
        catchUp(world, state, data.level);
    }

    /** Works out the rims of one chunk again, a while after the last building or digging near it. */
    private static void recheckRims(WorldServer world, State state, int level) {
        if (state.staleRims.isEmpty() || !Config.seaKeepTrappedLakes) return;
        for (Map.Entry<Long, Long> entry : state.staleRims.entrySet()) {
            if (entry.getValue() > state.ticks) continue;
            long key = entry.getKey();
            int chunkX = ChunkKeys.chunkX(key);
            int chunkZ = ChunkKeys.chunkZ(key);
            Chunk chunk = world.getChunkProvider()
                .chunkExists(chunkX, chunkZ) ? world.getChunkFromChunkCoords(chunkX, chunkZ) : null;
            if (chunk == null || !neighboursLoaded(world, chunk)) {
                state.staleRims.put(key, state.ticks + RIM_TICKS);
                continue;
            }
            VanillaWaterGrid grid = new VanillaWaterGrid(world);
            byte[] before = state.spills.get(key);
            if (!state.joined.containsKey(key)) join(state, grid, chunk);
            byte[] after = spills(state, grid, chunk);
            chunk.setChunkModified();
            if (before != null && opened(before, after, surfaceUnits(Config.seaSurfaceY, level))) {
                // Has the chunk brought to the level again, now with these columns.
                state.partial.put(key, widen(state.partial.get(key), level));
                state.chunksLoaded = true;
            }
            return;
        }
    }

    /** Whether any column kept out of a sea at this surface before no longer is. */
    static boolean opened(byte[] before, byte[] after, int surfaceUnits) {
        for (int column = 0; column < before.length; column++) {
            if (keepsOut(before[column] & 255, surfaceUnits) && !keepsOut(after[column] & 255, surfaceUnits))
                return true;
        }
        return false;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onPlace(BlockEvent.PlaceEvent event) {
        rimsMayChange(event.world, event.x, event.y, event.z);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onBreak(BlockEvent.BreakEvent event) {
        rimsMayChange(event.world, event.x, event.y, event.z);
    }

    /** Notes that a block at the top of its column changed, for every chunk whose window takes that column in. */
    private static void rimsMayChange(World world, int x, int y, int z) {
        if (!Config.seaKeepTrappedLakes || !active(world)) return;
        State state = state(world);
        // Mining below the ground leaves its height as it was.
        if (y + 1 < new VanillaWaterGrid(world).floorAt(x, z)) return;
        for (int chunkX = (x >> 4) - 1; chunkX <= (x >> 4) + 1; chunkX++) {
            for (int chunkZ = (z >> 4) - 1; chunkZ <= (z >> 4) + 1; chunkZ++) {
                long key = key(chunkX, chunkZ);
                // Rims not worked out yet will be, before the sea next changes there.
                if (state.spills.containsKey(key)) state.staleRims.put(key, state.ticks + RIM_TICKS);
            }
        }
    }

    /** Brings loaded oceans to the current level, nearest players first, within the time budget. */
    private static void catchUp(WorldServer world, State state, int level) {
        // While work is left, looks again now and then, as players move. With none, only when something changed.
        if ((state.chunksLoaded || level != state.scannedLevel || !state.due.isEmpty())
            && state.ticks - state.lastScan >= SCAN_TICKS) scan(world, state, level);
        if (state.due.isEmpty()) return;

        long deadline = System.nanoTime() + Config.seaCatchUpMillis * 1000000L;
        VanillaWaterGrid grid = new VanillaWaterGrid(world);
        grid.batchClientSync();
        try {
            catchUpChunks(world, state, level, grid, deadline);
        } finally {
            grid.flushClientSync();
        }
    }

    /** Lists the loaded chunks that are not at this level, nearest players first. */
    private static void scan(final WorldServer world, State state, int level) {
        state.chunksLoaded = false;
        state.scannedLevel = level;
        state.lastScan = state.ticks;
        state.due.clear();

        List<Chunk> due = new ArrayList<Chunk>();
        List<?> loaded = world.theChunkProviderServer.loadedChunks;
        for (Object object : loaded) {
            Chunk chunk = (Chunk) object;
            if (settled(state, chunk.xPosition, chunk.zPosition, level)) continue;
            if (neighboursLoaded(world, chunk)) due.add(chunk);
        }

        if (!world.playerEntities.isEmpty()) {
            Collections.sort(due, new Comparator<Chunk>() {

                @Override
                public int compare(Chunk a, Chunk b) {
                    return Double.compare(nearestPlayer(world, a), nearestPlayer(world, b));
                }
            });
        }
        state.due.addAll(due);
    }

    /** Changing water beside an unloaded chunk would load it, so chunks at the edge wait for their neighbours. */
    private static boolean neighboursLoaded(World world, Chunk chunk) {
        return world.doChunksNearChunkExist((chunk.xPosition << 4) + 8, 0, (chunk.zPosition << 4) + 8, 16);
    }

    private static void catchUpChunks(World world, State state, int level, VanillaWaterGrid grid, long deadline) {
        while (!state.due.isEmpty()) {
            Chunk chunk = state.due.peek();
            // It or a neighbour may have unloaded since the scan. Loading again brings on another scan.
            if (!chunk.isChunkLoaded || !neighboursLoaded(world, chunk)) {
                state.due.poll();
                continue;
            }
            // Looking over a chunk's surroundings takes a while, so do not start on another with no time left.
            if (System.nanoTime() >= deadline) return;
            int originX = chunk.xPosition << 4;
            int originZ = chunk.zPosition << 4;

            long key = key(chunk.xPosition, chunk.zPosition);
            int from = stamp(state, chunk.xPosition, chunk.zPosition);
            if (!state.joined.containsKey(key)) join(state, grid, chunk);
            // Newly joined columns still hold water at the normal height, so that is covered too.
            int old = state.pending.contains(key) ? 0 : from;
            // As do columns brought to another level before the sea moved on, with the rest of the chunk not yet done.
            int[] tried = widen(state.partial.get(key), level);
            int lowest = Math.min(Math.min(from, old), tried[0]);
            int highest = Math.max(Math.max(from, old), tried[1]);
            // Covers the old surface too: water left above a lowered sea is taken away, and the hollow below a raised
            // one is filled.
            int scanBottom = bottomY(Config.seaSurfaceY, lowest);
            int scanTop = topY(surfaceUnits(Config.seaSurfaceY, highest));

            // Water a rim holds in above the new sea stays as a lake, and ground behind a wall higher than it stays
            // dry.
            byte[] spills = Config.seaKeepTrappedLakes ? spills(state, grid, chunk) : null;

            int column = key == state.resumeChunk && level == state.resumeLevel ? state.resumeColumn : 0;
            for (; column < COLUMNS; column++) {
                if (System.nanoTime() >= deadline) {
                    state.resumeChunk = key;
                    state.resumeColumn = column;
                    state.resumeLevel = level;
                    state.partial.put(key, tried);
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
            state.pending.remove(key);
            state.partial.remove(key);
            state.resumeChunk = Long.MIN_VALUE;
            state.due.poll();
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
        for (Iterator<Long> it = state.joined.keySet()
            .iterator(); it.hasNext();) {
            long key = it.next();
            if (!world.getChunkProvider()
                .chunkExists(ChunkKeys.chunkX(key), ChunkKeys.chunkZ(key))) {
                it.remove();
                state.pending.remove(key);
            }
        }
        for (Iterator<Long> it = state.partial.keySet()
            .iterator(); it.hasNext();) {
            long key = it.next();
            if (!world.getChunkProvider()
                .chunkExists(ChunkKeys.chunkX(key), ChunkKeys.chunkZ(key))) it.remove();
        }
        for (Iterator<Long> it = state.spills.keySet()
            .iterator(); it.hasNext();) {
            long key = it.next();
            if (!world.getChunkProvider()
                .chunkExists(ChunkKeys.chunkX(key), ChunkKeys.chunkZ(key))) {
                it.remove();
                state.staleRims.remove(key);
            }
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
                if (!isSeaBiome(event.biomeArray[x + z * 16])) continue;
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
     * below keepBelow where that is above the sea, which a rim holds in.
     */
    private static void shapeColumn(Block[] blocks, byte[] metas, int base, int floor, int surface, int low, int high,
        int keepBelow) {
        boolean lake = isLake(keepBelow, surface);
        for (int y = Math.max(low, floor); y <= high; y++) {
            if (lake && y < keepBelow) continue;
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

    /** Any chunk that loads, new or saved. */
    @SubscribeEvent
    public void onChunkReady(ChunkEvent.Load event) {
        if (event.world.isRemote) return;
        State state = STATES.get(event.world);
        if (state != null) state.chunksLoaded = true;
    }

    @SubscribeEvent
    public void onChunkLoad(ChunkDataEvent.Load event) {
        if (!active(event.world)) return;
        NBTTagCompound tag = event.getData();
        long key = key(event.getChunk().xPosition, event.getChunk().zPosition);

        if (tag.hasKey(CHUNK_TAG)) state(event.world).stamps.put(key, tag.getInteger(CHUNK_TAG));
        if (tag.hasKey(SPILL_TAG)) {
            byte[] spill = tag.getByteArray(SPILL_TAG);
            if (spill.length == COLUMNS) {
                State state = state(event.world);
                state.spills.put(key, spill);
                // Building nearby just before the save, or a save from before walls counted.
                if (!tag.getBoolean(RIMS_TAG)) state.staleRims.put(key, 0L);
            }
        }
        if (tag.hasKey(JOINED_TAG)) {
            byte[] joined = tag.getByteArray(JOINED_TAG);
            if (joined.length == COLUMNS) state(event.world).joined.put(key, joined);
            if (tag.getBoolean(PENDING_TAG)) state(event.world).pending.add(key);
        }
        int[] partial = tag.getIntArray(PARTIAL_TAG);
        if (partial.length == 2) state(event.world).partial.put(key, partial);
    }

    @SubscribeEvent
    public void onChunkSave(ChunkDataEvent.Save event) {
        State state = STATES.get(event.world);
        if (state == null) return;

        int stamp = stamp(state, event.getChunk().xPosition, event.getChunk().zPosition);
        if (stamp != 0) event.getData()
            .setInteger(CHUNK_TAG, stamp);

        long key = key(event.getChunk().xPosition, event.getChunk().zPosition);
        byte[] spill = state.spills.get(key);
        if (spill != null) {
            event.getData()
                .setByteArray(SPILL_TAG, spill);
            event.getData()
                .setBoolean(RIMS_TAG, !state.staleRims.containsKey(key));
        }
        byte[] joined = state.joined.get(key);
        if (joined != null) {
            event.getData()
                .setByteArray(JOINED_TAG, joined);
            if (state.pending.contains(key)) event.getData()
                .setBoolean(PENDING_TAG, true);
        }
        int[] partial = state.partial.get(key);
        if (partial != null) event.getData()
            .setIntArray(PARTIAL_TAG, partial);
    }

    /** Works out which of a chunk's columns are joined to the sea, over the window around it. */
    private static void join(State state, VanillaWaterGrid grid, Chunk chunk) {
        long start = System.nanoTime();
        int margin = (WINDOW - 16) / 2;
        int originX = (chunk.xPosition << 4) - margin;
        int originZ = (chunk.zPosition << 4) - margin;
        boolean[] sources = new boolean[WINDOW * WINDOW];
        boolean[] open = new boolean[WINDOW * WINDOW];
        boolean[] river = new boolean[WINDOW * WINDOW];
        for (int z = 0; z < WINDOW; z++) {
            for (int x = 0; x < WINDOW; x++) {
                // Only ground below the normal surface can hold the sea or pass it on.
                if (grid.floorAt(originX + x, originZ + z) > Config.seaSurfaceY) continue;
                BiomeGenBase biome = grid.biomeAt(originX + x, originZ + z);
                if (biome == null) continue;
                int cell = z * WINDOW + x;
                sources[cell] = isSeaBiome(biome);
                river[cell] = BiomeDictionary.isBiomeOfType(biome, BiomeDictionary.Type.RIVER);
                open[cell] = true;
            }
        }
        // Rivers join only near the coast, so those running inland are left alone.
        boolean[] mouths = SeaReach.near(sources, WINDOW, Math.min(margin, Config.seaRiverMouthBlocks));
        for (int cell = 0; cell < open.length; cell++) {
            if (river[cell] && !mouths[cell]) open[cell] = false;
        }
        boolean[] reached = SeaReach.compute(sources, open, WINDOW);

        byte[] joined = new byte[COLUMNS];
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                if (reached[(z + margin) * WINDOW + x + margin]) joined[z << 4 | x] = 1;
            }
        }
        long key = key(chunk.xPosition, chunk.zPosition);
        state.pending.add(key);
        state.joined.put(key, joined);
        state.joinChecks++;
        state.joinNanos += System.nanoTime() - start;
    }

    /**
     * A chunk's spill levels, worked out over the window around it the first time they are needed and after building
     * nearby. Its joined columns must be known.
     */
    private static byte[] spills(State state, VanillaWaterGrid grid, Chunk chunk) {
        long key = key(chunk.xPosition, chunk.zPosition);
        byte[] cached = state.spills.get(key);
        boolean stale = state.staleRims.remove(key) != null;
        if (cached != null && !stale) return cached;

        // Inland the sea never asks.
        if (!hasSea(state.joined.get(key), grid, chunk)) {
            byte[] none = new byte[COLUMNS];
            state.spills.put(key, none);
            return none;
        }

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

    /** Whether any column can belong to the sea: joined to it, or ocean or beach, which a raised sea also covers. */
    private static boolean hasSea(byte[] joined, VanillaWaterGrid grid, Chunk chunk) {
        int originX = chunk.xPosition << 4;
        int originZ = chunk.zPosition << 4;
        for (int column = 0; column < COLUMNS; column++) {
            if (joined[column] != 0 || isSeaBiome(grid.biomeAt(originX + (column & 15), originZ + (column >> 4)))) {
                return true;
            }
        }
        return false;
    }

    /** How many chunks have had their joined columns worked out, and the average time each took. */
    static String joinReport(World world) {
        State state = state(world);
        if (state.joinChecks == 0) return "Joined water: no chunks checked yet (only done when the sea changes).";
        return String.format(
            "Joined water: %d chunks checked since start, %.2f ms each on average (once per chunk, then saved).",
            state.joinChecks,
            state.joinNanos / 1e6 / state.joinChecks);
    }

    /** How many chunks have had their trapped lakes worked out, and the average time each took. */
    static String lakeReport(World world) {
        State state = state(world);
        if (!Config.seaKeepTrappedLakes) return "Trapped lakes and walls: off (sea.keepTrappedLakes).";
        if (state.lakeChecks == 0)
            return "Trapped lakes and walls: no chunks checked yet (only done when the sea changes).";
        return String.format(
            "Trapped lakes and walls: %d chunks checked since start, %.2f ms each on average (saved, and redone after building nearby).",
            state.lakeChecks,
            state.lakeNanos / 1e6 / state.lakeChecks);
    }

    @SubscribeEvent
    public void onWorldUnload(WorldEvent.Unload event) {
        STATES.remove(event.world);
    }
}
