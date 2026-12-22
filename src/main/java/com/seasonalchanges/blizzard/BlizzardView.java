package com.seasonalchanges.blizzard;

/**
 * What the server last told this client about the blizzard. Written on the network thread and read on the client
 * thread,
 * so the fields are volatile. No client classes, so the packet handler is safe to load on a dedicated server.
 */
public final class BlizzardView {

    /** Strength to ease towards, from 0 to 1. */
    public static volatile float intensity;
    /** Direction the wind blows towards, in radians: 0 is east (+x), a quarter turn is south (+z). */
    public static volatile float windAngle;

    /** The server's setting for how hard the wind pushes, so that players cannot turn it off for themselves. */
    public static volatile float windStrength;

    /** How cold this player is, from 0 to 100. */
    public static volatile float cold;

    private BlizzardView() {}

    public static void reset() {
        intensity = 0;
        windAngle = 0;
        windStrength = 0;
        cold = 0;
    }
}
