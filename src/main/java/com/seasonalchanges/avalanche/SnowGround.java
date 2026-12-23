package com.seasonalchanges.avalanche;

/** What avalanches need to know about the world, column by column. Depths are in snow layers, 8 to a block. */
interface SnowGround {

    /** The ground of a column that snow can neither read nor cross: higher than any real ground. */
    int WALL = Integer.MAX_VALUE;

    /** Height of solid ground in blocks (Y of the first space above it), or {@link #WALL} if unloaded. */
    int ground(int x, int z);

    /** Layers of snow lying on it. */
    int snow(int x, int z);

    /** Whether snow can rest here. False on glass, ice, water, torches, crops... */
    boolean holds(int x, int z);

    /** Whether snow that comes to rest here is swallowed: water and ice. */
    boolean swallows(int x, int z);

    /** How many columns within this many blocks hold a tree trunk. */
    int trunksNear(int x, int z, int radius);

    /** Takes up to this many layers. Returns how many were really taken. */
    int take(int x, int z, int layers);

    /** Lays up to this many layers. Returns how many were really laid. */
    int give(int x, int z, int layers);
}
