package com.seasonalchanges.water;

/**
 * Map keys for chunk coordinates. Packing x and z into a long as is makes a poor HashMap key: Long.hashCode is then
 * x ^ z, so the chunks around a player share a handful of buckets. These keys are the packed coordinates run through
 * a reversible mix (MurmurHash3's finalizer), which spreads them evenly and can still be turned back into coordinates.
 */
final class ChunkKeys {

    private ChunkKeys() {}

    static long key(int chunkX, int chunkZ) {
        long key = (long) chunkX << 32 | chunkZ & 0xFFFFFFFFL;
        key ^= key >>> 33;
        key *= 0xff51afd7ed558ccdL;
        key ^= key >>> 33;
        key *= 0xc4ceb9fe1a85ec53L;
        key ^= key >>> 33;
        return key;
    }

    static int chunkX(long key) {
        return (int) (unmix(key) >> 32);
    }

    static int chunkZ(long key) {
        return (int) unmix(key);
    }

    /** Undoes the mix: a shift of 33 or more undoes itself, and each multiplier has an inverse modulo 2^64. */
    private static long unmix(long key) {
        key ^= key >>> 33;
        key *= 0x9cb4b2f8129337dbL;
        key ^= key >>> 33;
        key *= 0x4f74430c22a54005L;
        key ^= key >>> 33;
        return key;
    }
}
