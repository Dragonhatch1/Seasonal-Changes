package com.seasonalchanges.water;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.ForgeModContainer;

import com.seasonalchanges.Config;

/** The world as seen by vanilla water. */
public class VanillaWaterGrid implements WaterGrid {

    private static final int[][] NEIGHBOURS = { { 1, 0, 0 }, { -1, 0, 0 }, { 0, 1, 0 }, { 0, -1, 0 }, { 0, 0, 1 },
        { 0, 0, -1 } };

    /** Most jumps shown each tick, and how near a player must be: the game sends particles no farther. */
    private static final int MAX_DROPLETS = 16;
    private static final int DROPLET_RANGE = 16;
    private static final double DROPLET_SPEED = 0.2;

    private final World world;
    private int droplets;
    private int changes;

    /** Changes that turned water to air or back, which make the client relight, and those that only set depth. */
    private final int[] flips = new int[Cause.values().length];
    private final int[] depths = new int[Cause.values().length];
    private Cause cause = Cause.OTHER;

    /**
     * Changes per chunk, keyed like {@link ActiveCells}. Forge sends a chunk's changed blocks one by one, but past its
     * clumpingThreshold in a tick resends the whole changed sections instead, which the client redraws in full.
     */
    private final Map<Long, int[]> chunkChanges = new HashMap<Long, int[]>();
    private long lastCountKey;
    private int[] lastCount;
    /** Chunks that reached the clumping threshold, and light checks skipped as unable to change anything. */
    private int bursts;
    private int lightChecksSkipped;

    /** Set while quiet writes are batched for clients, see {@link #batchClientSync}. */
    private SectionSync sync;

    /** The cells to wake, looked up once: null on a client world. */
    private ActiveCells wakeCells;
    private boolean wakeCellsResolved;

    /** The last chunk read. Flow searches stay close together, so this saves most chunk lookups. */
    private Chunk lastChunk;

    /** Whether this world has a shared sea level, and its surface in water units, as of this grid's creation. */
    private final boolean sea;
    private final int seaSurface;
    private final int seaTop;
    private final int seaBottom;

    public VanillaWaterGrid(World world) {
        this.world = world;
        sea = SeaLevel.active(world);
        int level = SeaLevel.level(world);
        seaSurface = SeaLevel.surfaceUnits(Config.seaSurfaceY, level);
        seaTop = SeaLevel.topY(seaSurface);
        seaBottom = SeaLevel.bottomY(Config.seaSurfaceY, level);
    }

    @Override
    public int amount(int x, int y, int z) {
        if (y < 0 || y >= world.getHeight()) return -1;

        // Unloaded chunks act as walls so that flowing water never loads or generates terrain.
        Chunk chunk = loadedChunk(x >> 4, z >> 4);
        if (chunk == null) return -1;

        int real = realAmount(chunk, x, y, z);
        if (real >= 0 && isSea(chunk, x, y, z)) return SeaLevel.amountAt(seaSurface, y);
        // Deep snow is a wall to water on land. If water soaked it up instead, the meltwater would reach the next
        // block of snow, and on across the whole snowfield.
        return isDeepSnow(chunk, x, y, z) ? -1 : real;
    }

    /** Whether this is snow two or more layers deep. */
    private static boolean isDeepSnow(Chunk chunk, int x, int y, int z) {
        return chunk.getBlock(x & 15, y, z & 15) == Blocks.snow_layer
            && (chunk.getBlockMetadata(x & 15, y, z & 15) & 7) >= 1;
    }

    /** The water actually in the world here, ignoring the sea level. */
    private static int realAmount(Chunk chunk, int x, int y, int z) {
        Block block = chunk.getBlock(x & 15, y, z & 15);
        if (isVanillaWater(block)) return VanillaWater.unitsFromMeta(chunk.getBlockMetadata(x & 15, y, z & 15));
        return canWashAway(block) ? 0 : -1;
    }

    private int realAmount(int x, int y, int z) {
        if (y < 0 || y >= world.getHeight()) return -1;
        Chunk chunk = loadedChunk(x >> 4, z >> 4);
        return chunk == null ? -1 : realAmount(chunk, x, y, z);
    }

    // ---- The sea -----------------------------------------------------------------------------------------------

    /**
     * Whether water could be here and it belongs to the sea: an ocean or beach column, from the normal surface (or the
     * sea's
     * own top, when it is below normal) up to the sea level, with nothing but water above. The sea is not simulated: it
     * keeps its level, so water flowing into it is
     * taken in and water it gives to the land is replaced.
     * <p>
     * When the surface lies exactly between two blocks, the empty block on top belongs to the sea only over water,
     * where
     * it takes in what flows onto it. Over a beach it is open air, where a bucket can be emptied.
     */
    public boolean isSea(int x, int y, int z) {
        if (!sea || y < seaBottom || y > seaTop || y >= world.getHeight()) return false;
        Chunk chunk = loadedChunk(x >> 4, z >> 4);
        return chunk != null && realAmount(chunk, x, y, z) >= 0 && isSea(chunk, x, y, z);
    }

    /**
     * As {@link #isSea}, or the empty block level with the sea's surface on open shore. Rain and melted snow there go
     * to
     * the sea rather than leaving puddles all along the beach.
     */
    public boolean drainsToSea(int x, int y, int z) {
        if (isSea(x, y, z)) return true;
        if (!sea || y != seaTop || y >= world.getHeight() || SeaLevel.amountAt(seaSurface, y) > 0) return false;
        Chunk chunk = loadedChunk(x >> 4, z >> 4);
        return chunk != null && realAmount(chunk, x, y, z) >= 0
            && isSeaColumn(chunk, x, z)
            && !SeaLevel.walledOff(world, chunk.xPosition, chunk.zPosition, (z & 15) << 4 | (x & 15), seaSurface)
            && isOpenAbove(chunk, x, y, z);
    }

    private boolean isSea(Chunk chunk, int x, int y, int z) {
        return sea && y >= seaBottom
            && y <= seaTop
            && (SeaLevel.amountAt(seaSurface, y) > 0 || y > 0 && isVanillaWater(chunk.getBlock(x & 15, y - 1, z & 15)))
            && isSeaColumn(chunk, x, z)
            && !SeaLevel.holdsLake(world, chunk.xPosition, chunk.zPosition, (z & 15) << 4 | (x & 15), seaSurface)
            && isOpenAbove(chunk, x, y, z);
    }

    /**
     * Whether rain landing on top of this block would land on the sea, even an ocean not yet brought to the current
     * level: an ocean column whose top water lies between the lowest and highest the sea can be.
     */
    public boolean isSeaSurface(int x, int y, int z) {
        if (!sea || y < Config.seaSurfaceY - Config.seaMaxDropBlocks
            || y > Config.seaSurfaceY + Config.seaMaxRiseBlocks + 1
            || y >= world.getHeight()) return false;
        Chunk chunk = loadedChunk(x >> 4, z >> 4);
        return chunk != null && isVanillaWater(chunk.getBlock(x & 15, y, z & 15)) && isSeaColumn(chunk, x, z);
    }

    private boolean isSeaColumn(Chunk chunk, int x, int z) {
        if (SeaLevel.isSeaBiome(biome(chunk, x, z))) return true;
        byte[] joined = SeaLevel.joinedColumns(world, chunk.xPosition, chunk.zPosition);
        return joined != null && joined[(z & 15) << 4 | (x & 15)] != 0;
    }

    private BiomeGenBase biome(Chunk chunk, int x, int z) {
        return chunk.getBiomeGenForWorldCoords(x & 15, z & 15, world.getWorldChunkManager());
    }

    /** The biome of this column, or null in an unloaded chunk. */
    BiomeGenBase biomeAt(int x, int z) {
        Chunk chunk = loadedChunk(x >> 4, z >> 4);
        return chunk == null ? null : biome(chunk, x, z);
    }

    /** Whether only water lies between this position and the sky. Roofs and overhangs keep the sea out. */
    private static boolean isOpenAbove(Chunk chunk, int x, int y, int z) {
        int top = chunk.getPrecipitationHeight(x & 15, z & 15);
        for (int above = y + 1; above < top; above++) {
            if (!isVanillaWater(chunk.getBlock(x & 15, above, z & 15))) return false;
        }
        return true;
    }

    /**
     * Moves the sea at a position of it: corrects its own water if it differs, fills any room below, and fills each
     * side neighbour that is
     * not sea and is two or more units lower up to the sea's level. The filled land then spreads further by the normal
     * rules, which wake this block again whenever it drops.
     */
    void seaStep(int x, int y, int z) {
        int level = SeaLevel.amountAt(seaSurface, y);
        cause(Cause.SEA);
        correct(x, y, z, level);

        // The sea rests on nothing but full water: over a cave mouth or a hole it pours down.
        if (gapBelow(x, y, z)) {
            SeaLevel.takeIn(world, realAmount(x, y - 1, z) - VanillaWater.MAX_UNITS);
            write(x, y - 1, z, VanillaWater.MAX_UNITS, false);
        }

        for (int[] side : NEIGHBOURS) {
            if (side[1] != 0) continue;
            int nx = x + side[0];
            int nz = z + side[2];
            if (isSea(nx, y, nz)) {
                // Fills holes such as a bucket taken out, but leaves oceans that have yet to catch up to that.
                if (SeaLevel.caughtUp(world, nx >> 4, nz >> 4)) correct(nx, y, nz, level);
                continue;
            }
            int other = realAmount(nx, y, nz);
            if (other < 0 || other > level - 2) continue;
            if (other == 0 && level < minimumEntry(nx, y, nz)) continue;
            SeaLevel.takeIn(world, other - level);
            write(nx, y, nz, level, false);
        }
    }

    /** Sets sea water to the sea's level without waking anything. */
    private void correct(int x, int y, int z, int level) {
        int real = realAmount(x, y, z);
        if (real >= 0 && real != level) write(x, y, z, level, true);
    }

    /**
     * Brings one column of a changed sea to the current level, from scanBottom up to scanTop, and wakes the
     * land beside any change. Columns that are not ocean or beach are left alone. Water below keepBelow stays as a lake
     * if the sea lies lower than that.
     */
    void catchUpColumn(Chunk chunk, int x, int z, int scanBottom, int scanTop, int keepBelow) {
        if (!sea || !isSeaColumn(chunk, x, z)) return;
        cause(Cause.SEA);

        boolean lake = SeaLevel.keepsOut(keepBelow, seaSurface);
        int top = Math.min(scanTop, world.getHeight() - 1);
        for (int y = Math.max(0, scanBottom); y <= top; y++) {
            // Behind a rim or wall the sea changes nothing. Water there stays as a lake down to its bed: ordinary
            // water,
            // which rain can fill. Dry ground stays dry.
            if (lake && y < keepBelow) continue;
            if (!isOpenAbove(chunk, x, y, z)) continue;
            int real = realAmount(chunk, x, y, z);
            if (real < 0) continue;
            // Above the sea is water a higher sea left behind.
            int target = y <= seaTop ? SeaLevel.amountAt(seaSurface, y) : 0;
            if (real == target) continue;

            write(x, y, z, target, true);
            // A lily pad would be left hanging in the air, since quiet writes tell no neighbour.
            if (target == 0 && y + 1 < world.getHeight() && world.getBlock(x, y + 1, z) == Blocks.waterlily) {
                world.setBlock(x, y + 1, z, Blocks.air, 0, quietFlags(x, y + 1, z));
            }
            wakeShore(x, y, z);
        }
    }

    /**
     * The lowest y water could stand at in this column: just above its ground, beneath any water. 0 in an unloaded
     * chunk or an empty column, which then counts as draining.
     */
    int floorAt(int x, int z) {
        Chunk chunk = loadedChunk(x >> 4, z >> 4);
        if (chunk == null) return 0;
        // Vanilla gives -1 for a column with nothing in it, as in a void world.
        int y = Math.max(0, chunk.getPrecipitationHeight(x & 15, z & 15));
        while (y > 0) {
            Block block = chunk.getBlock(x & 15, y - 1, z & 15);
            if (!isVanillaWater(block) && block.getMaterial() != Material.air) break;
            y--;
        }
        return y;
    }

    /** After a quiet change to the sea, wakes the land water beside it, and the sea itself if it borders land. */
    private void wakeShore(int x, int y, int z) {
        boolean bordersLand = false;
        for (int[] side : NEIGHBOURS) {
            int nx = x + side[0];
            int ny = y + side[1];
            int nz = z + side[2];
            if (isSea(nx, ny, nz)) continue;
            Block block = loadedBlock(nx, ny, nz);
            if (block == null) continue;
            if (isVanillaWater(block)) wake(nx, ny, nz);
            if (side[1] == 0 && realAmount(nx, ny, nz) >= 0) bordersLand = true;
        }
        if ((bordersLand || gapBelow(x, y, z)) && isVanillaWater(world.getBlock(x, y, z))) wake(x, y, z);
    }

    /** Whether the block under this one is not sea and has room for more water. */
    private boolean gapBelow(int x, int y, int z) {
        int below = realAmount(x, y - 1, z);
        return below >= 0 && below < VanillaWater.MAX_UNITS && !isSea(x, y - 1, z);
    }

    /** The chunk at these chunk coordinates, or null if it is not loaded. Never loads one. */
    private Chunk loadedChunk(int chunkX, int chunkZ) {
        Chunk chunk = lastChunk;
        if (chunk != null && chunk.xPosition == chunkX && chunk.zPosition == chunkZ) return chunk;

        if (!world.getChunkProvider()
            .chunkExists(chunkX, chunkZ)) return null;
        lastChunk = world.getChunkFromChunkCoords(chunkX, chunkZ);
        return lastChunk;
    }

    @Override
    public void setAmount(int x, int y, int z, int amount) {
        // The sea keeps its level: water flowing into it is taken in, water it gives away is replaced.
        if (isSea(x, y, z)) {
            SeaLevel.takeIn(world, amount - SeaLevel.amountAt(seaSurface, y));
            return;
        }
        write(x, y, z, amount, false);
    }

    /**
     * Writes water to the world. A quiet write is for the sea: it tells no neighbour and wakes no water, since whole
     * oceans change at once and only their shores need waking.
     */
    private void write(int x, int y, int z, int amount, boolean quiet) {
        Block block = world.getBlock(x, y, z);
        boolean water = isVanillaWater(block);

        if (amount <= 0) {
            if (water) {
                changes++;
                flips[cause.ordinal()]++;
                countChunkChange(x, z);
                place(x, y, z, block, Blocks.air, 0, quiet ? quietFlags(x, y, z) : 3);
                if (!quiet) wakeAround(x, y, z);
            }
            return;
        }
        // Washes away crops, torches and the like, dropping them as items. Snow just goes: a washed snowfield would
        // otherwise leave piles of snowballs.
        if (!water && block.getMaterial() != Material.air && block != Blocks.snow_layer) {
            block.dropBlockAsItem(world, x, y, z, world.getBlockMetadata(x, y, z), 0);
        }
        int meta = VanillaWater.metaFromUnits(amount);
        if (water && world.getBlockMetadata(x, y, z) == meta) return;
        changes++;
        (water ? depths : flips)[cause.ordinal()]++;
        countChunkChange(x, z);

        // Always still water: it never needs swapping to flowing and back, which would cost the client a redraw each
        // time. Neighbouring still water only gets woken.
        if (block == Blocks.water
            && VanillaWater.isClear(world.getBlockMetadata(x, y, z)) == VanillaWater.isClear(meta)) {
            // Only the depth changed and light passes as before: skip setBlock, which always recalculates it.
            world.setBlockMetadataWithNotify(x, y, z, meta, quiet ? quietFlags(x, y, z) : 2);
        } else {
            // Neighbours (cables, buses, crops, redstone) are told only when water appears, not when its depth or
            // clarity changes: nothing beside water reacts to how deep it is. Water neighbours are woken below.
            place(x, y, z, block, Blocks.water, meta, quiet ? quietFlags(x, y, z) : water ? 2 : 3);
        }
        if (!quiet) wakeAround(x, y, z);
    }

    /**
     * From now on, quiet writes tell clients nothing until {@link #flushClientSync}, which sends each chunk's changes
     * at once. For sea catch-up, which rewrites whole chunks.
     */
    void batchClientSync() {
        if (sync == null) sync = new SectionSync(world);
    }

    /** Tells clients about the quiet writes batched so far. */
    void flushClientSync() {
        if (sync != null) sync.flush();
    }

    /** Block flags for a quiet write: clients only, or nothing yet while batching. */
    private int quietFlags(int x, int y, int z) {
        if (sync == null) return 2;
        sync.changed(x, y, z);
        return 0;
    }

    /**
     * Sets a block as World.setBlock does, but when air and water swap and the light let through stays the same,
     * skips the light check: neither gives off light, so it cannot change anything. Writing the chunk still resets
     * its precipitation height and column skylight, and markAndNotifyBlock syncs clients and tells neighbours as the
     * flags say. Anything else, a washed-away torch for one, goes through World.setBlock.
     */
    private void place(int x, int y, int z, Block old, Block block, int meta, int flags) {
        // While Forge captures a player's placement it tells neighbours itself, later.
        if (world.captureBlockSnapshots) {
            world.setBlock(x, y, z, block, meta, flags);
            return;
        }
        if (!Config.waterSkipLightCheck || (old != Blocks.air && !isVanillaWater(old))) {
            if (world.setBlock(x, y, z, block, meta, flags & ~1) && (flags & 1) != 0) {
                notifyNeighbours(x, y, z, old);
            }
            return;
        }
        int opacityBefore = old.getLightOpacity(world, x, y, z);
        Chunk chunk = world.getChunkFromChunkCoords(x >> 4, z >> 4);
        if (!chunk.func_150807_a(x & 15, y, z & 15, block, meta)) return;

        // Read after the write: water's opacity depends on its depth.
        if (block.getLightOpacity(world, x, y, z) != opacityBefore) world.func_147451_t(x, y, z);
        else lightChecksSkipped++;
        // Neighbours are told here rather than by markAndNotifyBlock, which would also call the water beside this
        // block. Those are already woken by wakeAround, and vanilla's call to them only does the same.
        world.markAndNotifyBlock(x, y, z, chunk, old, block, flags & ~1);
        if ((flags & 1) != 0 && !world.isRemote) {
            notifyNeighbours(x, y, z, old);
            if (block.hasComparatorInputOverride()) world.func_147453_f(x, y, z, block);
        }
    }

    /**
     * World.notifyBlocksOfNeighborChange, except that water neighbours are left to wakeAround, and neighbours in
     * unloaded chunks are skipped: telling them would load the chunk, and water could then flow on into it and load the
     * next, without end.
     */
    private void notifyNeighbours(int x, int y, int z, Block old) {
        for (int[] side : NEIGHBOURS) {
            int nx = x + side[0];
            int ny = y + side[1];
            int nz = z + side[2];
            Block neighbour = loadedBlock(nx, ny, nz);
            if (neighbour == null || isVanillaWater(neighbour)) continue;
            world.notifyBlockOfNeighborChange(nx, ny, nz, old);
        }
    }

    private void countChunkChange(int x, int z) {
        int[] count = chunkCount(x >> 4, z >> 4, true);
        if (++count[0] == ForgeModContainer.clumpingThreshold) bursts++;
    }

    private int[] chunkCount(int chunkX, int chunkZ, boolean create) {
        long key = ChunkKeys.key(chunkX, chunkZ);
        if (lastCount != null && lastCountKey == key) return lastCount;

        int[] count = chunkChanges.get(key);
        if (count == null) {
            if (!create) return null;
            count = new int[1];
            chunkChanges.put(key, count);
        }
        lastCountKey = key;
        lastCount = count;
        return count;
    }

    /** Blocks written so far in this chunk, by chunk coordinates. */
    int chunkChanges(int chunkX, int chunkZ) {
        int[] count = chunkCount(chunkX, chunkZ, false);
        return count == null ? 0 : count[0];
    }

    /** Chunks whose changes so far reached Forge's clumpingThreshold, each costing a section resend. */
    int bursts() {
        return bursts;
    }

    /** Light checks skipped so far. */
    int lightChecksSkipped() {
        return lightChecksSkipped;
    }

    /** Blocks written so far. */
    int changes() {
        return changes;
    }

    @Override
    public void cause(Cause cause) {
        this.cause = cause;
    }

    /** Water-to-air and air-to-water changes so far, by cause. */
    int flips(Cause cause) {
        return flips[cause.ordinal()];
    }

    /** Depth-only changes so far, by cause. */
    int depths(Cause cause) {
        return depths[cause.ordinal()];
    }

    /**
     * Shows thin water's jump as a few droplets, in place of placing water in every block on the way. Particles change
     * no block and redraw no chunk. Only for players close enough to be sent them, and only a few each tick.
     */
    @Override
    public void jumped(int fromX, int fromY, int fromZ, int toX, int toY, int toZ) {
        if (!Config.waterDroplets || droplets >= MAX_DROPLETS || !(world instanceof WorldServer)) return;
        double x = fromX + 0.5;
        double z = fromZ + 0.5;
        if (world.getClosestPlayer(x, fromY + 0.5, z, DROPLET_RANGE) == null) return;

        droplets++;
        WorldServer server = (WorldServer) world;
        if (toY < fromY) {
            server.func_147487_a("splash", x, fromY + 0.8, z, 3, 0.2, 0.05, 0.2, 0);
            return;
        }
        // A count of 0 sends one droplet with this exact motion: towards where the water went.
        double dx = toX - fromX;
        double dz = toZ - fromZ;
        double speed = DROPLET_SPEED / Math.sqrt(dx * dx + dz * dz);
        server.func_147487_a("splash", x, fromY + 0.3, z, 0, dx, 0, dz, speed);
    }

    /** Wakes the water at and beside a changed position. */
    private void wakeAround(int x, int y, int z) {
        wakeIfWater(x, y, z);
        for (int[] side : NEIGHBOURS) wakeIfWater(x + side[0], y + side[1], z + side[2]);
    }

    private void wakeIfWater(int x, int y, int z) {
        Block block = loadedBlock(x, y, z);
        if (block != null && isVanillaWater(block)) wake(x, y, z);
    }

    /** Wakes a position, as {@link CellularWater#wake} does, without looking the world's cells up each time. */
    private void wake(int x, int y, int z) {
        if (!wakeCellsResolved) {
            wakeCells = CellularWater.cellsFor(world);
            wakeCellsResolved = true;
        }
        if (wakeCells != null && y >= 0 && y < 256) wakeCells.add(x, y, z);
    }

    /** The block here, or null if outside the world or in an unloaded chunk. */
    private Block loadedBlock(int x, int y, int z) {
        if (y < 0 || y >= world.getHeight()) return null;
        Chunk chunk = loadedChunk(x >> 4, z >> 4);
        return chunk == null ? null : chunk.getBlock(x & 15, y, z & 15);
    }

    @Override
    public int minimumEntry(int x, int y, int z) {
        // Anything water can enter other than air gets washed away, which takes some depth. One layer of snow is as
        // shallow as one unit of water, so any water takes its place, rather than lying on top of it.
        Block block = world.getBlock(x, y, z);
        if (block == Blocks.snow_layer) return (world.getBlockMetadata(x, y, z) & 7) == 0 ? 1 : 2;
        return block.getMaterial() == Material.air ? 1 : 2;
    }

    public static boolean isVanillaWater(Block block) {
        return block == Blocks.water || block == Blocks.flowing_water;
    }

    /** The same blocks vanilla water can flow into, other than liquids. */
    private static boolean canWashAway(Block block) {
        if (block == Blocks.wooden_door || block == Blocks.iron_door
            || block == Blocks.standing_sign
            || block == Blocks.ladder
            || block == Blocks.reeds) {
            return false;
        }
        Material material = block.getMaterial();
        return material != Material.portal && !material.isLiquid() && !material.blocksMovement();
    }
}
