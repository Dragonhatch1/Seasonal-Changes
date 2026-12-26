package com.seasonalchanges.avalanche;

/** How much noise a player has been making, from 0 to {@link #MAX}, and which slope above them it can reach. */
final class Noise {

    static final float MAX = 100;
    /** Below this, nothing above is disturbed. */
    static final float LOUD = 60;
    /** Lost between two looks at a player, half a second apart. */
    static final float FADE = 5;
    /** Made by moving from one look to the next. Walking is under {@link #FADE}, so on its own it never builds. */
    static final float WALKING = 4;
    static final float SPRINTING = 8;
    static final float JUMPING = 6;
    static final float SNEAK_JUMPING = 4;
    static final float RIDING = 10;
    static final float HORSE_JUMPING = 8;
    static final float DIGGING = 6;
    /** For each block fallen beyond the first and a half, which an ordinary jump stays under. */
    private static final float LANDING = 5;
    private static final float SOFT_FALL = 1.5F;

    /** How far uphill slopes are looked for, and the spacing of the columns sampled along each way. */
    private static final int NEAREST = 8;
    private static final int FARTHEST = 32;
    private static final int SPACING = 4;
    /** How much higher than the player's feet a slope has to be. */
    private static final int ABOVE = 4;
    /** How closely a slope has to face the player: the cosine of the angle between downhill and the way to them. */
    private static final double FACING = 0.7;
    /** Layers that count as snow lying nearby. */
    private static final int SNOWY = 4;
    /** How many of the 24 spots looked at around a player need it: half. */
    private static final int SNOWY_SPOTS = 12;
    private static final int[][] WAYS = { { 1, 0 }, { 1, 1 }, { 0, 1 }, { -1, 1 }, { -1, 0 }, { -1, -1 }, { 0, -1 },
        { 1, -1 } };

    private Noise() {}

    static float add(float noise, float more) {
        return Math.max(0, Math.min(MAX, noise + more));
    }

    static float landing(float fallen) {
        return Math.max(0, fallen - SOFT_FALL) * LANDING;
    }

    /** How near the loudest a noise is: 0 up to {@link #LOUD}, 1 at {@link #MAX}. */
    static float loudness(float noise) {
        return Math.max(0, (noise - LOUD) / (MAX - LOUD));
    }

    /** Whether enough snow lies around for noise to be worth showing and acting on. */
    static boolean snowAbout(SnowGround ground, int x, int z) {
        int snowy = 0;
        for (int[] way : WAYS) {
            for (int away = NEAREST; away <= NEAREST * 3; away += NEAREST) {
                if (ground.snow(x + way[0] * away, z + way[1] * away) >= SNOWY) snowy++;
            }
        }
        return snowy >= SNOWY_SPOTS;
    }

    /** The most unstable slope higher than these feet that would come down towards them, or null. */
    static Avalanches.Best above(SnowGround ground, int x, int z, double feet) {
        Avalanches.Best best = null;
        for (int[] way : WAYS) {
            double step = Math.sqrt(way[0] * way[0] + way[1] * way[1]);
            for (int away = NEAREST; away <= FARTHEST; away += SPACING) {
                int atX = x + (int) Math.round(way[0] * away / step);
                int atZ = z + (int) Math.round(way[1] * away / step);
                int height = ground.ground(atX, atZ);
                if (height == SnowGround.WALL || height - feet < ABOVE) continue;

                SlopeRisk.Risk risk = SlopeRisk.assess(ground, atX, atZ);
                if (risk.score < Avalanches.UNSTABLE || (best != null && risk.score <= best.score)) continue;
                double downhill = Math.sqrt(risk.directionX * risk.directionX + risk.directionZ * risk.directionZ);
                double toPlayer = Math.sqrt((double) (x - atX) * (x - atX) + (double) (z - atZ) * (z - atZ));
                double facing = (risk.directionX * (x - atX) + risk.directionZ * (z - atZ)) / (downhill * toPlayer);
                if (facing >= FACING) best = new Avalanches.Best(atX, atZ, risk.score);
            }
        }
        return best;
    }
}
