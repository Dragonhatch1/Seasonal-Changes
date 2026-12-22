package com.seasonalchanges.water;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The positions whose water might still move, grouped by chunk. Work is done in passes: cells woken during a pass wait
 * for the next one, so water advances one step per pass however many ticks a pass takes.
 * <p>
 * Chunks near a player and the rest have passes of their own, so a large backlog far away does not hold back the next
 * step of water close by.
 */
final class ActiveCells {

    /** Says which chunks are near a player. */
    interface Nearness {

        boolean isNear(int chunkX, int chunkZ);
    }

    /** One group's current pass. */
    private static final class Lane {

        final ArrayDeque<ChunkCells> pass = new ArrayDeque<ChunkCells>();
        /** Chunks of the current pass set aside until the next tick, in the order they were set aside. */
        final ArrayDeque<ChunkCells> deferred = new ArrayDeque<ChunkCells>();
    }

    private static final class ChunkCells {

        final int chunkX;
        final int chunkZ;

        /** Cells left in the current pass. */
        int[] current = new int[16];
        int currentSize;
        int currentRead;

        /** Cells waiting for the next pass, without duplicates. */
        int[] next = new int[16];
        int nextSize;
        final BitSet queued = new BitSet();
        /** Cells at the edge of an unloaded chunk, which stood as a wall when they were last looked at. */
        final BitSet parked = new BitSet();

        /** Which group this chunk is in, and whether it is part of that group's current pass. */
        boolean near;
        boolean inPass;

        ChunkCells(int chunkX, int chunkZ) {
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
        }

        void add(int cell) {
            if (queued.get(cell)) return;
            queued.set(cell);
            if (nextSize == next.length) next = Arrays.copyOf(next, nextSize * 2);
            next[nextSize++] = cell;
        }

        void startPass() {
            int[] spare = current;
            current = next;
            currentSize = nextSize;
            currentRead = 0;
            next = spare;
            nextSize = 0;
            queued.clear();
        }
    }

    private final Map<Long, ChunkCells> chunks = new LinkedHashMap<Long, ChunkCells>();
    private final Lane nearLane = new Lane();
    private final Lane farLane = new Lane();

    private Lane lane(boolean near) {
        return near ? nearLane : farLane;
    }

    /** The chunk last looked up. Water wakes its neighbours, so lookups mostly repeat a chunk. */
    private ChunkCells lastCells;

    private static Long key(int chunkX, int chunkZ) {
        return ChunkKeys.key(chunkX, chunkZ);
    }

    private ChunkCells chunk(int chunkX, int chunkZ) {
        ChunkCells cells = lastCells;
        if (cells != null && cells.chunkX == chunkX && cells.chunkZ == chunkZ) return cells;

        Long key = key(chunkX, chunkZ);
        cells = chunks.get(key);
        if (cells == null) {
            cells = new ChunkCells(chunkX, chunkZ);
            chunks.put(key, cells);
        }
        lastCells = cells;
        return cells;
    }

    /** Queues a position for the next pass. y must be 0 to 255. */
    void add(int x, int y, int z) {
        chunk(x >> 4, z >> 4).add(y << 8 | (z & 15) << 4 | x & 15);
    }

    /** Notes water beside an unloaded chunk, to be looked at again when a chunk beside it loads. */
    void park(int x, int y, int z) {
        chunk(x >> 4, z >> 4).parked.set(y << 8 | (z & 15) << 4 | x & 15);
    }

    /** Queues a chunk's parked positions for the next pass. */
    void unpark(int chunkX, int chunkZ) {
        ChunkCells cells = chunks.get(key(chunkX, chunkZ));
        if (cells == null) return;
        BitSet parked = cells.parked;
        for (int cell = parked.nextSetBit(0); cell >= 0; cell = parked.nextSetBit(cell + 1)) cells.add(cell);
        parked.clear();
    }

    boolean passDone(boolean near) {
        Lane lane = lane(near);
        return lane.pass.isEmpty() && lane.deferred.isEmpty();
    }

    /**
     * Moves chunks between the groups, taking what is left of their current pass with them. Call after
     * {@link #resumeDeferred}.
     */
    void assign(Nearness nearness) {
        for (ChunkCells cells : chunks.values()) {
            boolean near = nearness.isNear(cells.chunkX, cells.chunkZ);
            if (near == cells.near) continue;
            if (cells.inPass) {
                lane(cells.near).pass.remove(cells);
                lane(near).pass.add(cells);
            }
            cells.near = near;
        }
    }

    /**
     * Puts back the position last polled and sets its chunk aside for the rest of the tick, so the pass goes on with
     * other chunks. Call only right after a successful {@link #poll}.
     */
    void deferChunk(boolean near) {
        Lane lane = lane(near);
        ChunkCells cells = lane.pass.poll();
        cells.currentRead--;
        lane.deferred.add(cells);
    }

    /**
     * Returns chunks set aside to the front of the pass, ahead of those not yet reached. Call at the start of a tick.
     */
    void resumeDeferred() {
        for (boolean near : new boolean[] { true, false }) {
            Lane lane = lane(near);
            while (!lane.deferred.isEmpty()) lane.pass.addFirst(lane.deferred.pollLast());
        }
    }

    /**
     * Starts a pass over everything queued in one group. Call only when its last one is done. False if nothing is
     * waiting.
     */
    boolean beginPass(boolean near) {
        Lane lane = lane(near);
        lastCells = null;
        for (Iterator<ChunkCells> it = chunks.values()
            .iterator(); it.hasNext();) {
            ChunkCells cells = it.next();
            if (cells.near != near) continue;
            if (cells.nextSize == 0) {
                if (cells.parked.isEmpty()) it.remove();
                continue;
            }
            cells.startPass();
            cells.inPass = true;
            lane.pass.add(cells);
        }
        return !lane.pass.isEmpty();
    }

    /** Takes the next position of a group's current pass into {x, y, z}. False once the pass is done. */
    boolean poll(boolean near, int[] position) {
        ArrayDeque<ChunkCells> pass = lane(near).pass;
        while (!pass.isEmpty()) {
            ChunkCells cells = pass.peek();
            if (cells.currentRead >= cells.currentSize) {
                pass.poll().inPass = false;
                continue;
            }
            int cell = cells.current[cells.currentRead++];
            position[0] = (cells.chunkX << 4) + (cell & 15);
            position[1] = cell >> 8;
            position[2] = (cells.chunkZ << 4) + (cell >> 4 & 15);
            return true;
        }
        return false;
    }

    void dropChunk(int chunkX, int chunkZ) {
        ChunkCells cells = chunks.remove(key(chunkX, chunkZ));
        if (cells == lastCells) lastCells = null;
        if (cells != null) {
            Lane lane = lane(cells.near);
            lane.pass.remove(cells);
            lane.deferred.remove(cells);
        }
    }

    /** A chunk's waiting positions in the form {@link #load} takes, or null if there are none. */
    int[] save(int chunkX, int chunkZ) {
        ChunkCells cells = chunks.get(key(chunkX, chunkZ));
        if (cells == null) return null;

        BitSet all = (BitSet) cells.queued.clone();
        all.or(cells.parked);
        for (int i = cells.currentRead; i < cells.currentSize; i++) all.set(cells.current[i]);
        if (all.isEmpty()) return null;

        int[] saved = new int[all.cardinality()];
        int count = 0;
        for (int cell = all.nextSetBit(0); cell >= 0; cell = all.nextSetBit(cell + 1)) saved[count++] = cell;
        return saved;
    }

    void load(int chunkX, int chunkZ, int[] saved) {
        ChunkCells cells = chunk(chunkX, chunkZ);
        for (int cell : saved) cells.add(cell & 0xFFFF);
    }

    /** Positions waiting, counting one twice if it is in both this pass and the next. */
    int size() {
        int size = 0;
        for (ChunkCells cells : chunks.values()) size += waiting(cells);
        return size;
    }

    /** As {@link #size}, for these chunks only. */
    int size(Nearness nearness) {
        int size = 0;
        for (ChunkCells cells : chunks.values()) {
            int waiting = waiting(cells);
            if (waiting > 0 && nearness.isNear(cells.chunkX, cells.chunkZ)) size += waiting;
        }
        return size;
    }

    /** As {@link #size}, for chunks near a player only. */
    int nearSize() {
        int size = 0;
        for (ChunkCells cells : chunks.values()) if (cells.near) size += waiting(cells);
        return size;
    }

    private static int waiting(ChunkCells cells) {
        return cells.currentSize - cells.currentRead + cells.nextSize;
    }
}
