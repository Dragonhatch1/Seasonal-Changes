package com.seasonalchanges.avalanche;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * What the server last told this client about avalanches. Written on the network thread and read on the client thread.
 * No client classes, so the packet handler is safe to load on a dedicated server.
 */
public final class AvalancheView {

    /** Speed a carried player is brought towards at full force, and how much of it they can gain in a tick. */
    private static final double CARRY_SPEED = 0.5;
    private static final double CARRY_GAIN = 0.15;

    /** One push. A new object for each message, so that a new one can be told from an old one. */
    public static final class Carried {

        final float directionX;
        final float directionZ;
        final float force;

        Carried(float directionX, float directionZ, float force) {
            this.directionX = directionX;
            this.directionZ = directionZ;
            this.force = force;
        }

        /**
         * The motion a tick later, as x and z. Only the part along the snow's way is raised, so running across it still
         * works, and nobody already going faster is slowed.
         */
        public double[] push(double motionX, double motionZ) {
            double along = motionX * directionX + motionZ * directionZ;
            double gain = Math.max(0, Math.min(CARRY_GAIN, CARRY_SPEED * force - along));
            return new double[] { motionX + directionX * gain, motionZ + directionZ * gain };
        }
    }

    /** A noise level sent. A new object for each message, so that the client can tell how old it is. */
    public static final class Heard {

        public final float noise;

        Heard(float noise) {
            this.noise = noise;
        }
    }

    /** The last noise level sent, or null. */
    public static volatile Heard noise;

    /** The last push sent, or null. */
    public static volatile Carried carried;

    /** News of avalanches, waiting for the client thread. */
    public static final Queue<AvalancheMessage> news = new ConcurrentLinkedQueue<AvalancheMessage>();

    private AvalancheView() {}

    public static void reset() {
        carried = null;
        noise = null;
        news.clear();
    }
}
