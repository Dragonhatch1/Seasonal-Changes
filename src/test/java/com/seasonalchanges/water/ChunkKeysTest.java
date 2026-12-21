package com.seasonalchanges.water;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

public class ChunkKeysTest {

    @Test
    public void keysTurnBackIntoTheirCoordinates() {
        int[] values = { 0, 1, -1, 15, -16, 1875000, -1875000, Integer.MAX_VALUE, Integer.MIN_VALUE };
        for (int x : values) {
            for (int z : values) {
                long key = ChunkKeys.key(x, z);
                assertEquals(x, ChunkKeys.chunkX(key));
                assertEquals(z, ChunkKeys.chunkZ(key));
            }
        }
    }

    @Test
    public void nearbyChunksSpreadAcrossHashBuckets() {
        // The chunks around a player, sorted into as many buckets as a HashMap holding them would have.
        int buckets = 8192;
        int[] counts = new int[buckets];
        Set<Long> keys = new HashSet<Long>();
        for (int x = -32; x <= 32; x++) {
            for (int z = -32; z <= 32; z++) {
                Long key = ChunkKeys.key(x, z);
                keys.add(key);
                int hash = key.hashCode();
                counts[(hash ^ hash >>> 16) & buckets - 1]++;
            }
        }
        assertEquals(65 * 65, keys.size());
        int largest = 0;
        for (int count : counts) largest = Math.max(largest, count);
        // A HashMap turns a bucket into a tree at 8 entries; packed keys put dozens of these chunks in one.
        assertTrue("largest bucket " + largest, largest < 8);
    }
}
