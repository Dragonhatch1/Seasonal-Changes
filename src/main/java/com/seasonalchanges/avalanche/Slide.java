package com.seasonalchanges.avalanche;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One moving avalanche. Snow that is moving is held here, column by column; snow at rest is only ever in the world, so
 * digging or snowfall during a slide cannot create or lose any. All amounts are snow layers.
 * <p>
 * Every layer picked up is moving, laid down, swallowed by water or ice, or destroyed for want of room.
 * <p>
 * A step moves each column once, highest first. It can be spread over several calls to {@link #advance}: columns still
 * to move are kept apart from the snow that has already arrived somewhere in this step.
 */
final class Slide {

    /** Energy a released column starts with. */
    static final float START_ENERGY = 4;
    /** Steps after which everything still moving comes to rest. */
    static final int MAX_STEPS = 400;

    private static final int LAYERS = 8;
    private static final int[][] DIRECTIONS = { { 1, 0 }, { 1, 1 }, { 0, 1 }, { -1, 1 }, { -1, 0 }, { -1, -1 },
        { 0, -1 }, { 1, -1 } };
    private static final float FRICTION = 0.45F;
    /** Friction once the slope has run out, so that snow in a valley stops instead of milling about. */
    private static final float FLAT_FRICTION = 1;
    private static final float MAX_ENERGY = 20;
    /** It is a slope where the ground falls this far over this many blocks ahead. Snow is picked up only there. */
    private static final int SLOPE_DROP = 2;
    private static final int SLOPE_LOOK = 8;
    /** How far above or below a column the ones beside it may be, in blocks, to be scoured with it. */
    private static final int SAME_SLOPE = 2;
    /** How far up energy carries snow straight ahead, in layers. */
    private static final int CLIMB = LAYERS;
    private static final int TARGETS = 3;
    /** Most columns snow is passed along when one cannot take it. */
    private static final int REST_CHAIN = 48;
    /** Resting snow standing this much above a neighbour slumps onto it. */
    private static final int SPIKE = 6;
    private static final int SLUMP_ROUNDS = 4;

    /** The snow moving on one column, and which way. Read only outside this class. */
    static final class Flow {

        final int x;
        final int z;
        int mass;
        float directionX;
        float directionZ;
        float energy;

        Flow(int x, int z) {
            this.x = x;
            this.z = z;
        }

        /** Joins more snow to this column, averaging direction and energy by mass. */
        void add(int more, float moreX, float moreZ, float moreEnergy) {
            float total = mass + more;
            directionX = (directionX * mass + moreX * more) / total;
            directionZ = (directionZ * mass + moreZ * more) / total;
            energy = (energy * mass + moreEnergy * more) / total;
            mass += more;
        }
    }

    private static final class Target {

        int x;
        int z;
        int ground;
        int direction;
        /** Whether the snow lying there is at least a block lower. */
        boolean falls;
        float weight;
    }

    private final SnowGround ground;
    private final int maxMass;
    /** Most layers this slide piles on one column, whatever snow was there before. */
    private final int maxDebris;
    /** Steps during which the slide picks snow up. After them it drops patches instead. */
    private final int gatherSteps;
    /** Chance that a column drops a patch in a step, and the most layers in one. */
    private final float patchChance;
    private final int patchLayers;
    /** Makes each slide's patches its own. */
    private final long seed;

    /** Columns holding moving snow: in a step, those that have not moved yet. */
    private final Map<Long, Flow> current = new LinkedHashMap<Long, Flow>();
    /** Snow that has moved in this step. */
    private Map<Long, Flow> next = new LinkedHashMap<Long, Flow>();
    private List<Flow> order;
    private int position;
    private int steps;

    /** Snow this slide has just laid in each column, which is what may slump from it. */
    private final Map<Long, int[]> laidNow = new LinkedHashMap<Long, int[]>();
    /**
     * Snow this slide has laid in each column less what it took, which is what the cap counts. Below 0 where dug out.
     */
    private final Map<Long, Integer> debris = new HashMap<Long, Integer>();
    /** Columns this slide has laid snow on. It never picks up from them again, or it would not come to rest. */
    private final Set<Long> settled = new HashSet<Long>();

    private int pickedUp;
    private int moving;
    private int laid;
    private int swallowed;
    private int destroyed;

    /** A slide that gathers for as long as it runs, and piles as high as the ground lets it. */
    Slide(SnowGround ground, int maxMass) {
        this(ground, maxMass, Integer.MAX_VALUE, MAX_STEPS, 0, 1, 0);
    }

    Slide(SnowGround ground, int maxMass, int maxDebris, int gatherSteps, float patchChance, int patchLayers,
        long seed) {
        this.ground = ground;
        this.maxMass = maxMass;
        this.maxDebris = maxDebris;
        this.gatherSteps = gatherSteps;
        this.patchChance = patchChance;
        this.patchLayers = patchLayers;
        this.seed = seed;
    }

    /** Takes up to this much resting snow from a column and sets it moving. Only before the first step. */
    int release(int x, int z, int layers, int directionX, int directionZ) {
        int taken = lift(x, z, Math.min(layers, maxMass - pickedUp));
        if (taken <= 0) return 0;
        pickedUp += taken;
        moving += taken;
        float length = (float) Math.sqrt(directionX * directionX + directionZ * directionZ);
        if (length == 0) length = 1;
        flowAt(current, x, z).add(taken, directionX / length, directionZ / length, START_ENERGY);
        return taken;
    }

    /** Moves up to this many columns. Returns whether that finished a step. */
    boolean advance(int columns) {
        if (order == null) begin();
        while (columns > 0 && position < order.size()) {
            Flow flow = order.get(position++);
            current.remove(key(flow.x, flow.z));
            move(flow);
            columns--;
        }
        if (position < order.size()) return false;
        end();
        return true;
    }

    /** Whether nothing is moving any more. */
    boolean done() {
        return moving == 0;
    }

    /** Brings all moving snow to rest where it is. */
    void settle() {
        List<Flow> all = new ArrayList<Flow>(current.values());
        all.addAll(next.values());
        current.clear();
        next.clear();
        order = null;
        for (Flow flow : all) rest(flow.x, flow.z, flow.mass);
        slump();
    }

    int pickedUp() {
        return pickedUp;
    }

    int moving() {
        return moving;
    }

    int laid() {
        return laid;
    }

    int swallowed() {
        return swallowed;
    }

    int destroyed() {
        return destroyed;
    }

    int steps() {
        return steps;
    }

    /** The columns holding moving snow. Between steps, that is all of it. */
    Collection<Flow> flows() {
        return current.values();
    }

    /** The moving snow on this column, or null. */
    Flow at(int x, int z) {
        return current.get(key(x, z));
    }

    /** The columns with the most moving snow, heaviest first, in the middle of a step too. */
    List<Flow> front(int most) {
        List<Flow> flows = new ArrayList<Flow>(current.values());
        flows.addAll(next.values());
        Collections.sort(flows, new Comparator<Flow>() {

            @Override
            public int compare(Flow a, Flow b) {
                return b.mass - a.mass;
            }
        });
        return flows.size() > most ? flows.subList(0, most) : flows;
    }

    /** The moving snow around a point: which way it is going, and how far ahead of its middle the point is. */
    static final class Heading {

        /** A unit vector. */
        final float directionX;
        final float directionZ;
        /** Blocks the point is ahead of the snow along that way. Below 0 when behind it. */
        final float lead;

        private Heading(float directionX, float directionZ, float lead) {
            this.directionX = directionX;
            this.directionZ = directionZ;
            this.lead = lead;
        }
    }

    /**
     * The heading of the moving snow within this many blocks of a point, weighted by mass, in the middle of a step too.
     * Null if there is none, or it cancels out.
     */
    Heading heading(double x, double z, double reach) {
        List<Flow> flows = new ArrayList<Flow>(current.values());
        flows.addAll(next.values());
        double mass = 0;
        double middleX = 0;
        double middleZ = 0;
        double directionX = 0;
        double directionZ = 0;
        for (Flow flow : flows) {
            double dx = flow.x + 0.5 - x;
            double dz = flow.z + 0.5 - z;
            if (dx * dx + dz * dz > reach * reach) continue;
            mass += flow.mass;
            middleX += dx * flow.mass;
            middleZ += dz * flow.mass;
            directionX += flow.directionX * flow.mass;
            directionZ += flow.directionZ * flow.mass;
        }
        double length = Math.sqrt(directionX * directionX + directionZ * directionZ);
        if (mass == 0 || length == 0) return null;
        directionX /= length;
        directionZ /= length;
        double lead = -(middleX * directionX + middleZ * directionZ) / mass;
        return new Heading((float) directionX, (float) directionZ, (float) lead);
    }

    /** Columns holding moving snow. */
    int columns() {
        return current.size() + next.size();
    }

    private void begin() {
        final Map<Flow, Long> heights = new java.util.IdentityHashMap<Flow, Long>();
        order = new ArrayList<Flow>(current.values());
        for (Flow flow : order) {
            int height = ground.ground(flow.x, flow.z);
            heights.put(
                flow,
                height == SnowGround.WALL ? Long.MIN_VALUE
                    : (long) height * LAYERS + ground.snow(flow.x, flow.z) + flow.mass);
        }
        // A stable sort, so columns level with each other keep the order they arrived in.
        Collections.sort(order, new Comparator<Flow>() {

            @Override
            public int compare(Flow a, Flow b) {
                return heights.get(b)
                    .compareTo(heights.get(a));
            }
        });
        position = 0;
    }

    private void end() {
        current.putAll(next);
        next = new LinkedHashMap<Long, Flow>();
        order = null;
        steps++;
        if (steps >= MAX_STEPS) settle();
    }

    private void move(Flow flow) {
        int here = ground.ground(flow.x, flow.z);
        // Its chunk unloaded under it.
        if (here == SnowGround.WALL) {
            moving -= flow.mass;
            destroyed += flow.mass;
            return;
        }
        int ahead = sector(flow.directionX, flow.directionZ);
        if (steps < gatherSteps) {
            pickUp(flow, here, ahead);
        } else {
            shed(flow);
            if (flow.mass == 0) return;
        }

        List<Target> targets = targets(flow, here, ahead);
        boolean falls = false;
        for (Target target : targets) falls |= target.falls;
        if (targets.isEmpty() || flow.energy <= 0 && !falls) {
            rest(flow.x, flow.z, flow.mass);
            // At once, not at the end of the step: that can be many ticks away, and the spikes would be seen until
            // then.
            slump();
            return;
        }

        // Judged over some distance, as a slope has level steps in it.
        float friction = descends(flow, here, ahead) ? FRICTION : FLAT_FRICTION;
        float total = 0;
        for (Target target : targets) total += target.weight;
        int[] shares = new int[targets.size()];
        int left = flow.mass;
        for (int i = 0; i < shares.length; i++) {
            shares[i] = (int) (flow.mass * targets.get(i).weight / total);
            shares[i] = Math.min(shares[i], left);
            left -= shares[i];
        }
        // The best target takes the remainder, so nothing is lost to rounding.
        shares[0] += left;

        for (int i = 0; i < shares.length; i++) {
            if (shares[i] == 0) continue;
            Target target = targets.get(i);
            int[] step = DIRECTIONS[target.direction];
            float length = (float) Math.sqrt(step[0] * step[0] + step[1] * step[1]);
            // Half the old heading and half the way just gone: momentum, but able to turn round a corner.
            float x = flow.directionX + step[0] / length;
            float z = flow.directionZ + step[1] / length;
            float size = (float) Math.sqrt(x * x + z * z);
            if (size < 0.001F) {
                x = step[0] / length;
                z = step[1] / length;
                size = 1;
            }
            float energy = Math.min(MAX_ENERGY, flow.energy + (here - target.ground) - friction);
            flowAt(next, target.x, target.z).add(shares[i], x / size, z / size, energy);
        }
    }

    /**
     * Now and then leaves some of the moving snow behind. Patches are not slumped, or a slope would pass them all
     * downhill.
     */
    private void shed(Flow flow) {
        // Worked out from the place and the step, so that how a step is split over ticks changes nothing.
        long roll = mix(seed + mix(key(flow.x, flow.z)) + steps);
        if ((roll >>> 40) >= patchChance * (1 << 24)) return;
        int wanted = Math.min(flow.mass, 1 + (int) ((roll & 0xFFFF) % patchLayers));
        int given = lay(flow.x, flow.z, wanted);
        flow.mass -= given;
        moving -= given;
        laid += given;
    }

    /** Scrambles a number, as SplittableRandom does. */
    private static long mix(long value) {
        value = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
        value = (value ^ (value >>> 27)) * 0x94D049BB133111EBL;
        return value ^ (value >>> 31);
    }

    /** Whether the way ahead is a slope down. */
    private boolean descends(Flow flow, int here, int ahead) {
        int[] step = DIRECTIONS[ahead];
        float length = (float) Math.sqrt(step[0] * step[0] + step[1] * step[1]);
        int far = ground.ground(
            flow.x + Math.round(step[0] / length * SLOPE_LOOK),
            flow.z + Math.round(step[1] / length * SLOPE_LOOK));
        return far != SnowGround.WALL && here - far >= SLOPE_DROP;
    }

    private void pickUp(Flow flow, int here, int ahead) {
        if (!descends(flow, here, ahead)) return;
        scour(flow, flow.x, flow.z);
        // The snow to either side goes too, but not off a roof or out of a hollow.
        for (int turn = 2; turn <= 6; turn += 4) {
            int[] side = DIRECTIONS[(ahead + turn) % 8];
            int x = flow.x + side[0];
            int z = flow.z + side[1];
            int there = ground.ground(x, z);
            if (there != SnowGround.WALL && Math.abs(there - here) <= SAME_SLOPE) scour(flow, x, z);
        }
    }

    /** Sets all but one layer of a column's resting snow moving with this flow. */
    private void scour(Flow flow, int x, int z) {
        if (settled.contains(key(x, z))) return;
        int wanted = Math.min(ground.snow(x, z) - 1, maxMass - pickedUp);
        if (wanted <= 0) return;
        int taken = lift(x, z, wanted);
        flow.mass += taken;
        pickedUp += taken;
        moving += taken;
    }

    /** The best few neighbours this column can flow to, best first. */
    private List<Target> targets(Flow flow, int here, int ahead) {
        long resting = resting(flow.x, flow.z, here);
        long height = resting + moving(flow.x, flow.z);
        List<Target> targets = new ArrayList<Target>(8);
        for (int direction = 0; direction < DIRECTIONS.length; direction++) {
            int turn = (direction - ahead + 8) % 8;
            // Snow does not turn back.
            if (turn >= 3 && turn <= 5) continue;
            int x = flow.x + DIRECTIONS[direction][0];
            int z = flow.z + DIRECTIONS[direction][1];
            int there = ground.ground(x, z);
            if (there == SnowGround.WALL) continue;

            // Moving snow only makes a way less good, never blocks it: it is on its way too, and is joined there. Deep
            // snow would otherwise be held up by the snow below it and come to rest where it started.
            long lying = resting(x, z, there);
            long fall = resting - lying;
            long below = height - lying - moving(x, z);
            boolean open = fall > 0 || below > 0 || turn == 0 && flow.energy > 0 && fall >= -CLIMB;
            // Spent snow only goes on downhill. Judged by the snow lying there, so that a filled hollow is level.
            boolean falls = fall >= LAYERS;
            if (!open || flow.energy <= 0 && !falls) continue;
            float weight = Math.max(1, below);
            if (turn == 0) weight *= 2;
            else if (turn == 1 || turn == 7) weight *= 1.5F;

            Target target = new Target();
            target.x = x;
            target.z = z;
            target.ground = there;
            target.direction = direction;
            target.falls = falls;
            target.weight = weight;
            targets.add(target);
        }
        Collections.sort(targets, new Comparator<Target>() {

            @Override
            public int compare(Target a, Target b) {
                return Float.compare(b.weight, a.weight);
            }
        });
        return targets.size() > TARGETS ? targets.subList(0, TARGETS) : targets;
    }

    /** The top of the resting snow on a column, in layers. */
    private long resting(int x, int z, int height) {
        return (long) height * LAYERS + ground.snow(x, z);
    }

    /** The moving snow on a column, whether or not it has moved in this step. */
    private int moving(int x, int z) {
        Long key = key(x, z);
        int mass = 0;
        Flow waiting = current.get(key);
        if (waiting != null) mass += waiting.mass;
        Flow arrived = next.get(key);
        if (arrived != null) mass += arrived.mass;
        return mass;
    }

    /** Lays moving snow down, passing on to the lowest neighbour what a column cannot take. */
    private void rest(int x, int z, int mass) {
        moving -= mass;
        List<Long> tried = new ArrayList<Long>(REST_CHAIN);
        for (int column = 0; column < REST_CHAIN && mass > 0; column++) {
            tried.add(key(x, z));
            int height = ground.ground(x, z);
            if (height == SnowGround.WALL) break;
            if (ground.swallows(x, z)) {
                swallowed += mass;
                return;
            }
            int given = lay(x, z, mass);
            note(x, z, given);
            mass -= given;
            if (mass == 0) return;

            long limit = (long) height * LAYERS + ground.snow(x, z) + CLIMB;
            long lowest = Long.MAX_VALUE;
            int nextX = x;
            int nextZ = z;
            for (int[] step : DIRECTIONS) {
                int sideX = x + step[0];
                int sideZ = z + step[1];
                int side = ground.ground(sideX, sideZ);
                if (side == SnowGround.WALL || tried.contains(key(sideX, sideZ))) continue;
                if (!ground.holds(sideX, sideZ) && !ground.swallows(sideX, sideZ)) continue;
                long top = (long) side * LAYERS + ground.snow(sideX, sideZ);
                if (top <= limit && top < lowest) {
                    lowest = top;
                    nextX = sideX;
                    nextZ = sideZ;
                }
            }
            if (lowest == Long.MAX_VALUE) break;
            x = nextX;
            z = nextZ;
        }
        destroyed += mass;
    }

    /** Lays up to this many layers on a column, within the cap. Returns how many were really laid. */
    private int lay(int x, int z, int layers) {
        Long key = key(x, z);
        Integer before = debris.get(key);
        int there = before == null ? 0 : before;
        int given = ground.give(x, z, (int) Math.min(layers, (long) maxDebris - there));
        if (given > 0) {
            debris.put(key, there + given);
            settled.add(key);
        }
        return given;
    }

    /** Takes up to this many layers off a column, which leaves room to lay as many again. */
    private int lift(int x, int z, int layers) {
        int taken = ground.take(x, z, layers);
        Long key = key(x, z);
        Integer before = debris.get(key);
        if (taken > 0) debris.put(key, (before == null ? 0 : before) - taken);
        return taken;
    }

    private void note(int x, int z, int given) {
        if (given <= 0) return;
        laid += given;
        Long key = key(x, z);
        int[] column = laidNow.get(key);
        if (column == null) laidNow.put(key, new int[] { x, z, given });
        else column[2] += given;
    }

    /** Rounds spikes off the snow just laid, passing half of each step down to the lowest neighbour. */
    private void slump() {
        Map<Long, int[]> columns = new LinkedHashMap<Long, int[]>(laidNow);
        for (int round = 0; round < SLUMP_ROUNDS && !columns.isEmpty(); round++) {
            Map<Long, int[]> passed = new LinkedHashMap<Long, int[]>();
            for (int[] column : columns.values()) slumpColumn(column, passed);
            columns = passed;
        }
        laidNow.clear();
    }

    private void slumpColumn(int[] column, Map<Long, int[]> passed) {
        int x = column[0];
        int z = column[1];
        int height = ground.ground(x, z);
        if (height == SnowGround.WALL) return;
        long top = (long) height * LAYERS + ground.snow(x, z);

        long lowest = top - SPIKE - 1;
        int toX = x;
        int toZ = z;
        boolean found = false;
        for (int[] step : DIRECTIONS) {
            int sideX = x + step[0];
            int sideZ = z + step[1];
            int side = ground.ground(sideX, sideZ);
            if (side == SnowGround.WALL) continue;
            long sideTop = (long) side * LAYERS + ground.snow(sideX, sideZ);
            if (sideTop <= lowest && ground.holds(sideX, sideZ)) {
                lowest = sideTop;
                toX = sideX;
                toZ = sideZ;
                found = true;
            }
        }
        if (!found) return;

        // Only what this slide put here: snow that already lay there stays.
        int wanted = (int) Math.min(column[2], (top - lowest) / 2);
        int taken = lift(x, z, wanted);
        if (taken <= 0) return;
        int given = lay(toX, toZ, taken);
        int back = given < taken ? lay(x, z, taken - given) : 0;
        int lost = taken - given - back;
        laid -= lost;
        destroyed += lost;
        column[2] -= taken - back;
        if (given > 0) {
            Long key = key(toX, toZ);
            int[] there = passed.get(key);
            if (there == null) passed.put(key, new int[] { toX, toZ, given });
            else there[2] += given;
        }
    }

    private static Flow flowAt(Map<Long, Flow> flows, int x, int z) {
        Long key = key(x, z);
        Flow flow = flows.get(key);
        if (flow == null) {
            flow = new Flow(x, z);
            flows.put(key, flow);
        }
        return flow;
    }

    /** Which of the eight directions this heading is nearest. */
    private static int sector(float x, float z) {
        return (int) Math.round(Math.atan2(z, x) / (Math.PI / 4)) & 7;
    }

    static long key(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }
}
