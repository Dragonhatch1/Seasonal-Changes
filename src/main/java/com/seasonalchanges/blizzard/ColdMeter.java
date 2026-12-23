package com.seasonalchanges.blizzard;

/**
 * The sums behind how cold a player gets, on a meter from 0 to 100, one step a second. Plain Java, so it can be tested
 * on its own.
 */
public final class ColdMeter {

    public static final float MAX = 100;
    /** Slowness and frost at the edges of the screen. */
    public static final float CHILLED = 40;
    /** Stronger slowness, and Mining Fatigue. */
    public static final float FREEZING = 70;

    /** What each piece of leather armour takes off the gain. A full set leaves a fifth. */
    private static final float LEATHER = 0.2F;
    /** Lost each second out of the cold, beside a fire, and beside a fire while the storm still reaches the player. */
    private static final float WARMING = 2;
    private static final float WARMING_BY_HEAT = 10;
    private static final float WARMING_BY_HEAT_IN_STORM = 1.5F;
    /** Sky light from which a spot feels the whole storm. */
    private static final float OPEN_SKY_LIGHT = 8;

    private ColdMeter() {}

    /**
     * How much of the storm reaches a spot, from 0 to 1, for this much shelter and this much sky light (0 to 15). None
     * without sky light, so caves are safe.
     */
    public static float exposure(float shelter, int skyLight) {
        return (1 - shelter) * Math.min(1, skyLight / OPEN_SKY_LIGHT);
    }

    /** What a second in the storm adds. */
    static float gain(float intensity, float exposure, int leatherPieces, boolean wet, int secondsToFreeze) {
        float armour = Math.max(0, 1 - LEATHER * leatherPieces);
        return MAX / secondsToFreeze * intensity * exposure * armour * (wet ? 2 : 1);
    }

    /**
     * The meter a second later: up by the gain, or falling when there is none. In the storm, heat is weighed against
     * the
     * gain, so a big enough gain still freezes a player beside a fire.
     */
    static float next(float meter, float gain, boolean nearHeat) {
        float change;
        if (gain > 0) change = nearHeat ? gain - WARMING_BY_HEAT_IN_STORM : gain;
        else change = -(nearHeat ? WARMING_BY_HEAT : WARMING);
        return Math.max(0, Math.min(MAX, meter + change));
    }
}
