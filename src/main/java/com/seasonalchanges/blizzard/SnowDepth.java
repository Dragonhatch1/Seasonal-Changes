package com.seasonalchanges.blizzard;

/**
 * Where blown snow gathers and how deep it gets, from the shape of the ground along the wind. Depths are in snow
 * layers,
 * eight to a block; ground heights are in blocks. Plain Java, so it can be tested on its own.
 */
public final class SnowDepth {

    /** How a column sits in the wind. */
    public enum Kind {
        /** Flat, open ground. */
        OPEN,
        /** Behind something higher, or against a wall, where snow piles up. */
        DRIFT,
        /** On a slope facing the wind, which gathers no more than open ground. */
        WINDWARD,
        /** Higher than the ground on both sides, where the wind scours it. */
        EXPOSED,
        /** On leaves, which hold only a dusting. */
        LEAVES
    }

    /** One column of the world, by height. */
    interface Column {

        /** Layers of snow in this block, or 0 if it is not snow. */
        int layers(int y);

        /** Whether this is water on land, or ice, which may have come from snow and may lie on more of it. */
        boolean meltwater(int y);
    }

    /** Layers in a full block of snow. */
    private static final int LAYERS = 8;
    static final long TICKS_PER_MINECRAFT_DAY = 24000;
    static final long TICKS_PER_REAL_DAY = 24 * 60 * 60 * 20;
    /** Fewest ticks between ordinary snow picks: a short winter or a high cap would otherwise snow without a pause. */
    static final int MIN_WINTER_LAYER_TICKS = 1200;
    /**
     * Least share of winter counted as played. Sleeping every night leaves a little more than this, so anything lower
     * comes from setting the time.
     */
    static final double MIN_PLAYED_SHARE = 0.5;
    /** Snow this deep stops the wind: more than half a block. */
    private static final int WINDBREAK_LAYERS = 5;

    /** A rise this high right downwind is a wall, not a slope. */
    private static final int WALL_RISE = 2;

    /** Most a column may stand above its shallowest neighbour, so that no spikes form. */
    static final int MAX_STEP = 3;
    /** Share of picks that add to, and that take from, an exposed column. */
    private static final float SCOUR_ADD = 0.25F;
    private static final float SCOUR_REMOVE = 0.1F;

    /** Below this biome temperature it snows rather than rains, as vanilla has it. */
    static final float SNOW_TEMPERATURE = 0.15F;
    /** Layers that snowy and other ground keeps out of winter, and at the end of a full one. */
    private static final int SNOWY_FLOOR = 1;
    private static final int SNOWY_WINTER_FLOOR = 6;
    private static final int FLOOR = 0;
    private static final int WINTER_FLOOR = 4;

    private SnowDepth() {}

    /**
     * The depth in layers that melting stops at.
     *
     * @param buildup how far winter's snow has built up, from 0 to 1
     */
    static int floor(boolean snowy, double buildup) {
        int low = snowy ? SNOWY_FLOOR : FLOOR;
        int high = snowy ? SNOWY_WINTER_FLOOR : WINTER_FLOOR;
        // The margin keeps a sum of many small steps from stopping just short of a whole layer.
        return low + (int) (buildup * (high - low) + 1.0E-6);
    }

    /**
     * Ticks between ordinary winter snow picks, so that a winter of any length adds about as much to any cap,
     * down to {@link #MIN_WINTER_LAYER_TICKS}.
     *
     * @param configured the interval for a winter of one real week and a cap of 8 layers
     */
    static int winterLayerInterval(int configured, long winterTicks, int maxLayers) {
        long interval = configured * winterTicks * LAYERS / (7 * TICKS_PER_REAL_DAY * maxLayers);
        return (int) Math.max(MIN_WINTER_LAYER_TICKS, Math.min(Integer.MAX_VALUE, interval));
    }

    /** The share of the time gone by that was really played, from {@link #MIN_PLAYED_SHARE} to 1. */
    static double playedShare(long played, long passed) {
        if (passed <= 0) return 1;
        return Math.max(MIN_PLAYED_SHARE, Math.min(1, played / (double) passed));
    }

    /** The build-up after this many more ticks: it rises through winter and falls during the thaw. */
    static double buildup(double buildup, boolean winter, long elapsed, double winterTicks, double thawTicks) {
        double next = winter ? buildup + elapsed / winterTicks : buildup - elapsed / thawTicks;
        return Math.max(0, Math.min(1, next));
    }

    /** Whether snow may melt now, between blizzards. */
    static boolean mayMelt(boolean enabled, boolean raining, boolean daytime) {
        return enabled && !raining && daytime;
    }

    static boolean stopsWind(int layers) {
        return layers >= WINDBREAK_LAYERS;
    }

    /**
     * The height of the snow cell to melt next, or -1 for none: the topmost, on the ground or under meltwater still
     * lying on it.
     *
     * @param ground the space above the highest solid or liquid block, which snow is not
     */
    static int meltingCell(Column column, int ground) {
        int y = ground;
        while (column.layers(y) == LAYERS) y++;
        if (column.layers(y) == 0) y--;
        // No snow on top, so there may be some beneath water it melted into.
        while (y >= 0 && column.meltwater(y)) y--;
        if (y < 0) return -1;
        return column.layers(y) > 0 ? y : -1;
    }

    /** Units of water from a cell of snow this many layers deep, keeping this percentage of it. */
    static int waterUnits(int layers, int percent) {
        return Math.round(layers * percent / 100F);
    }

    /**
     * The kind of column, from its ground height, the highest ground a few blocks upwind and downwind of it, and the
     * ground right beside it downwind. Slopes sheltered from the wind load deeper than those facing it.
     */
    public static Kind kind(int ground, int upwindHighest, int downwindHighest, int downwindBeside, boolean onLeaves) {
        if (onLeaves) return Kind.LEAVES;
        if (upwindHighest > ground) return Kind.DRIFT;
        // Snow still piles against a wall that faces the wind.
        if (downwindHighest > ground) return downwindBeside - ground >= WALL_RISE ? Kind.DRIFT : Kind.WINDWARD;
        if (upwindHighest < ground && downwindHighest < ground) return Kind.EXPOSED;
        return Kind.OPEN;
    }

    /** The deepest this kind of column gets. */
    static int limit(Kind kind, int maxLayers, int maxDriftLayers) {
        switch (kind) {
            case DRIFT:
                return maxDriftLayers;
            case EXPOSED:
                return Math.max(1, maxLayers / 2);
            case LEAVES:
                return 1;
            default:
                return maxLayers;
        }
    }

    /**
     * How many layers to add to a column picked for snow: 2, 1, 0, or -1 where the wind takes one away.
     *
     * @param depth      layers already there
     * @param shallowest layers on the shallowest of the four neighbouring columns
     * @param wallLayers how high the ground right beside it along the wind rises above it, in layers, or 0. A drift may
     *                   stand steeply up to this height
     * @param roll       a random number from 0 up to 1, used on exposed ground
     */
    public static int change(Kind kind, int depth, int shallowest, int wallLayers, int maxLayers, int maxDriftLayers,
        float roll) {
        int add = kind == Kind.DRIFT ? 2 : 1;
        if (kind == Kind.EXPOSED) {
            if (roll >= SCOUR_ADD) return roll < SCOUR_ADD + SCOUR_REMOVE && depth > 1 ? -1 : 0;
        }
        int steep = shallowest + MAX_STEP;
        if (kind == Kind.DRIFT) steep = Math.max(steep, wallLayers);
        int room = Math.min(limit(kind, maxLayers, maxDriftLayers), steep) - depth;
        return Math.max(0, Math.min(add, room));
    }
}
