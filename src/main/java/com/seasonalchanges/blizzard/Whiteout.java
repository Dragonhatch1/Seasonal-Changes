package com.seasonalchanges.blizzard;

/** The sums behind how much a player sees of a blizzard. Plain Java, so it can be tested on its own. */
public final class Whiteout {

    /** Where fog starts in a full blizzard, as a share of where it ends. */
    private static final float FULL_START = 0.125F;
    /** Wind heard by someone fully sheltered who can still see daylight. */
    private static final float INDOORS = 0.15F;
    /** Fog left to them: enough to white out the distance outside, while a room stays clear. */
    private static final float INDOOR_FOG = 0.6F;
    /** Sky light from which a spot sees the whole storm. */
    private static final float OPEN_SKY_LIGHT = 8;

    private Whiteout() {}

    /**
     * How much of the storm reaches a player, from 0 to 1, for this much shelter and this much sky light (0 to 15).
     * Nothing without sky light, so caves stay quiet.
     */
    public static float open(float shelter, int skyLight) {
        return Math.max(INDOORS, 1 - shelter) * Math.min(1, skyLight / OPEN_SKY_LIGHT);
    }

    /** As {@link #open}, but for the fog, which shelter thins far less, as the storm is still seen outside. */
    public static float fog(float shelter, int skyLight) {
        return Math.max(INDOOR_FOG, 1 - shelter) * Math.min(1, skyLight / OPEN_SKY_LIGHT);
    }

    /**
     * Where fog ends at this strength, never farther than vanilla had it. Shrinks by the same factor for each step of
     * strength, so the fade looks even to the eye.
     */
    public static float fogEnd(float vanillaEnd, float fullEnd, float strength) {
        if (vanillaEnd <= fullEnd) return vanillaEnd;
        return (float) (vanillaEnd * Math.pow(fullEnd / vanillaEnd, strength));
    }

    /** Where fog starts to go with {@link #fogEnd}, never farther than vanilla had it. */
    public static float fogStart(float vanillaStart, float vanillaEnd, float newEnd, float strength) {
        if (vanillaEnd <= 0) return vanillaStart;
        float share = vanillaStart / vanillaEnd;
        share += (Math.min(share, FULL_START) - share) * strength;
        return Math.min(vanillaStart, newEnd * share);
    }

    /** Moves value towards target by at most step. */
    public static float approach(float value, float target, float step) {
        return value < target ? Math.min(target, value + step) : Math.max(target, value - step);
    }
}
