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

    /** How hard this storm's wind pushes, as rolled by the server. */
    public static volatile float windSpeed;

    /** How cold this player is, from 0 to 100. */
    public static volatile float cold;

    private BlizzardView() {}

    public static void reset() {
        intensity = 0;
        windAngle = 0;
        windSpeed = 0;
        cold = 0;
    }
}
