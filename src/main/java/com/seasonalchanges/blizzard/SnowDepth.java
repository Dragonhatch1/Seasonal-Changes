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
        /** Against or behind something higher, where snow piles up. */
        DRIFT,
        /** Higher than the ground on both sides, where the wind scours it. */
        EXPOSED,
        /** On leaves, which hold only a dusting. */
        LEAVES
    }

    /** Most a column may stand above its shallowest neighbour, so that no spikes form. */
    static final int MAX_STEP = 3;
    /** Share of picks that add to, and that take from, an exposed column. */
    private static final float SCOUR_ADD = 0.25F;
    private static final float SCOUR_REMOVE = 0.1F;

    private SnowDepth() {}

    /** Whether snow may melt now, outside winter and blizzards. */
    static boolean mayMelt(boolean enabled, boolean raining, boolean daytime) {
        return enabled && !raining && daytime;
    }

    /** Units of water from a cell of snow this many layers deep, keeping this percentage of it. */
    static int waterUnits(int layers, int percent) {
        return Math.round(layers * percent / 100F);
    }

    /**
     * The kind of column, from its ground height and the highest ground a few blocks upwind and downwind of it.
     */
    public static Kind kind(int ground, int upwindHighest, int downwindHighest, boolean onLeaves) {
        if (onLeaves) return Kind.LEAVES;
        if (upwindHighest > ground || downwindHighest > ground) return Kind.DRIFT;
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
