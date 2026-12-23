package com.seasonalchanges.avalanche;

/** Scores how ready a column is to slide, from 0 to 1: steep ground, deep snow and few trees. */
final class SlopeRisk {

    /** How far out the trees that hold a slope are looked for, in blocks. */
    static final int TREE_RADIUS = 4;

    private static final int[][] DIRECTIONS = { { 1, 0 }, { 1, 1 }, { 0, 1 }, { -1, 1 }, { -1, 0 }, { -1, -1 },
        { 0, -1 }, { 1, -1 } };
    /** Readings down each direction, and the blocks between them. */
    private static final int READINGS = 4;
    private static final int SPACING = 2;
    /** Diagonals cover more ground, so their fall counts for less. */
    private static final float DIAGONAL = 1.4F;
    /** The fall over the readings, in blocks, where a slope starts to count and how many more make it full. */
    private static final float MIN_DROP = 3;
    private static final float DROP_RANGE = 5;
    /** The same for the average snow depth, in layers. */
    private static final float MIN_SNOW = 4;
    private static final float SNOW_RANGE = 10;
    /** How much of the hold on a slope each trunk gives. */
    private static final float PER_TRUNK = 0.25F;

    /** A column's score and what went into it. */
    static final class Risk {

        /** Fall over 8 blocks in the steepest direction that only goes down, and that direction. 0 if none does. */
        final float drop;
        final int directionX;
        final int directionZ;
        final float steep;
        /** Average snow depth of the column and its readings downhill, in layers. */
        final float snow;
        final float load;
        /** 1 with no trees. Left at 1 when the score is 0 without them, as they are then not looked for. */
        final float anchor;
        final float score;

        private Risk(float drop, int[] direction, float snow, float steep, float load, float anchor) {
            this.drop = drop;
            directionX = direction == null ? 0 : direction[0];
            directionZ = direction == null ? 0 : direction[1];
            this.snow = snow;
            this.steep = steep;
            this.load = load;
            this.anchor = anchor;
            score = steep * load * anchor;
        }
    }

    private SlopeRisk() {}

    static float score(SnowGround ground, int x, int z) {
        return assess(ground, x, z).score;
    }

    static Risk assess(SnowGround ground, int x, int z) {
        int height = ground.ground(x, z);
        if (height == SnowGround.WALL) return new Risk(0, null, 0, 0, 0, 1);

        float drop = 0;
        int[] steepest = null;
        for (int[] direction : DIRECTIONS) {
            float fall = fall(ground, x, z, height, direction);
            if (fall > drop) {
                drop = fall;
                steepest = direction;
            }
        }

        // With no way down only the column's own snow is read.
        int layers = ground.snow(x, z);
        int columns = 1;
        if (steepest != null) {
            for (int reading = 1; reading <= READINGS; reading++) {
                int away = reading * SPACING;
                layers += ground.snow(x + steepest[0] * away, z + steepest[1] * away);
                columns++;
            }
        }
        float snow = layers / (float) columns;

        float steep = clamp((drop - MIN_DROP) / DROP_RANGE);
        float load = clamp((snow - MIN_SNOW) / SNOW_RANGE);
        // The tree search is the costliest part, so it comes last.
        float anchor = steep * load > 0 ? anchor(ground.trunksNear(x, z, TREE_RADIUS)) : 1;
        return new Risk(drop, steepest, snow, steep, load, anchor);
    }

    static float anchor(int trunks) {
        return Math.max(0, 1 - PER_TRUNK * trunks);
    }

    /**
     * The fall in this direction over all the readings, or 0 if the ground rises anywhere along it. Minecraft slopes
     * are
     * steps, so single blocks would mostly read level.
     */
    private static float fall(SnowGround ground, int x, int z, int height, int[] direction) {
        int before = height;
        for (int reading = 1; reading <= READINGS; reading++) {
            int away = reading * SPACING;
            int here = ground.ground(x + direction[0] * away, z + direction[1] * away);
            if (here > before) return 0;
            before = here;
        }
        float fall = height - before;
        return direction[0] != 0 && direction[1] != 0 ? fall / DIAGONAL : fall;
    }

    private static float clamp(float value) {
        return Math.max(0, Math.min(1, value));
    }
}
