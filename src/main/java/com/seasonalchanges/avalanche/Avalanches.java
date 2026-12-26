package com.seasonalchanges.avalanche;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.WorldServer;

import com.seasonalchanges.Config;
import com.seasonalchanges.blizzard.Blizzard;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Finds slopes, lets them go and runs the slides, all in the overworld. */
public class Avalanches {

    /** How far from the trigger a slope is looked for, and the spacing of the columns sampled. */
    private static final int SEARCH = 24;
    private static final int SAMPLE = 3;
    /** The score a column needs to be part of a release. */
    static final float UNSTABLE = 0.25F;
    /** The score at which the break spreads on from a column that has given way. */
    private static final float SPREADS = 0.15F;
    private static final int MAX_SLIDES = 3;
    private static final int APART = 32;
    /** Ticks between steps, and between the first few while the front gathers speed. */
    private static final int STEP_TICKS = 2;
    private static final int SLOW_STEP_TICKS = 4;
    private static final int SLOW_STEPS = 5;
    /** Ticks between telling clients where a front is, and how near a player must be to be told. */
    private static final int TELL_TICKS = 4;
    private static final int HEARING = 128;
    /** Steps in a second at full speed, by which the gathering time is counted. */
    private static final int STEPS_A_SECOND = 20 / STEP_TICKS;
    /** Columns moved between looks at the clock. */
    private static final int BATCH = 16;

    private static final class Pending {

        WorldServer world;
        int id;
        int x;
        int y;
        int z;
        int ticks;
        /** Who set it off, or null. */
        EntityPlayerMP starter;
    }

    private static final class Running {

        WorldServer world;
        SnowGround ground;
        Slide slide;
        int id;
        int x;
        int y;
        int z;
        /** Ticks it has run. */
        int age;
        /** Ticks since the last step began. */
        int waited;
        boolean stepping;
        /** The player who set it off and is being carried down with it, or null. */
        EntityPlayerMP caught;
    }

    private static final List<Pending> pending = new ArrayList<Pending>();
    private static final List<Running> running = new ArrayList<Running>();

    private static int lastId;

    /** Totals of the slides that have ended. */
    private static long pickedUp;
    private static long laid;
    private static long swallowed;
    private static long destroyed;
    /** Cost of the ticks that let slopes go or moved snow. */
    private static long ticks;
    private static long nanos;
    private static long worst;

    @SubscribeEvent
    public void onWorldTick(TickEvent.WorldTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.world instanceof WorldServer)
            || event.world.provider.dimensionId != 0) return;
        if (pending.isEmpty() && running.isEmpty()) return;

        long started = System.nanoTime();
        boolean worked = !running.isEmpty();
        for (Iterator<Pending> waiting = pending.iterator(); waiting.hasNext();) {
            Pending next = waiting.next();
            if (--next.ticks > 0) continue;
            waiting.remove();
            release(next);
            worked = true;
        }
        move(started);
        if (worked) record(System.nanoTime() - started);
        for (Running next : running) {
            if (next.caught != null && !SlideVictims.carry(next.world, next.slide, next.caught)) next.caught = null;
            if (next.age++ % TELL_TICKS == 0) tellFront(next);
        }
    }

    /**
     * Sets off the most unstable slope near this place after the warning time, whatever the chances. Returns what
     * happened, in words.
     */
    static String trigger(WorldServer world, int x, int z, EntityPlayerMP starter) {
        if (!Config.avalancheEnabled) return "Avalanches are turned off (avalanche.enabled).";
        if (pending.size() + running.size() >= MAX_SLIDES) return "There are already " + MAX_SLIDES + " avalanches.";

        SnowGround ground = new WorldSnowGround(world);
        Best found = steepest(ground, x, z);
        float best = found.score;
        int bestX = found.x;
        int bestZ = found.z;
        if (best < UNSTABLE) {
            return String.format(
                Locale.ROOT,
                "No unstable slope within %d blocks: the best scores %.2f and %.2f is needed.",
                SEARCH,
                best,
                UNSTABLE);
        }
        if (tooClose(bestX, bestZ)) return "There is already an avalanche within " + APART + " blocks of that slope.";
        int columns = unstable(ground, bestX, bestZ).size();
        if (columns < Config.avalancheMinReleaseColumns) {
            return "The unstable patch at " + bestX
                + ", "
                + bestZ
                + " is only "
                + columns
                + " columns, and "
                + Config.avalancheMinReleaseColumns
                + " are needed.";
        }

        start(world, bestX, bestZ, Config.avalancheWarningTicks, starter);
        return String.format(
            Locale.ROOT,
            "The slope at %d, %d (%d columns) lets go in %.1f s.",
            bestX,
            bestZ,
            columns,
            Config.avalancheWarningTicks / 20.0);
    }

    /** The most unstable of the columns sampled around a place. */
    static final class Best {

        final int x;
        final int z;
        final float score;

        Best(int x, int z, float score) {
            this.x = x;
            this.z = z;
            this.score = score;
        }
    }

    static Best steepest(SnowGround ground, int x, int z) {
        return steepest(ground, x, z, SEARCH, SAMPLE);
    }

    static Best steepest(SnowGround ground, int x, int z, int search, int sample) {
        Best best = new Best(x, z, 0);
        for (int dx = -search; dx <= search; dx += sample) {
            for (int dz = -search; dz <= search; dz += sample) {
                if (dx * dx + dz * dz > search * search) continue;
                float score = SlopeRisk.score(ground, x + dx, z + dz);
                if (score > best.score) best = new Best(x + dx, z + dz, score);
            }
        }
        return best;
    }

    /** Whether another avalanche may start here. */
    static boolean roomFor(int x, int z) {
        return pending.size() + running.size() < MAX_SLIDES && !tooClose(x, z);
    }

    /**
     * Sounds the warning at a column, which lets go after this many ticks if it is still unstable. The player who set
     * it off, if any, goes down with it should they still be on or just above it then.
     */
    static void start(WorldServer world, int x, int z, int warningTicks, EntityPlayerMP starter) {
        if (!roomFor(x, z)) return;
        Pending next = new Pending();
        next.world = world;
        next.x = x;
        next.z = z;
        next.ticks = warningTicks;
        next.starter = starter;
        next.id = ++lastId;
        int height = new WorldSnowGround(world).ground(x, z);
        next.y = height == SnowGround.WALL ? 0 : height;
        pending.add(next);
        tell(world, new AvalancheMessage(AvalancheMessage.CRACK, next.id, x, next.y, z), x, z);
    }

    private static boolean tooClose(int x, int z) {
        for (Pending other : pending) {
            if (near(x, z, other.x, other.z)) return true;
        }
        for (Running other : running) {
            if (near(x, z, other.x, other.z)) return true;
        }
        return false;
    }

    private static boolean near(int x, int z, int otherX, int otherZ) {
        long dx = x - otherX;
        long dz = z - otherZ;
        return dx * dx + dz * dz <= APART * APART;
    }

    private static final class Column {

        final int x;
        final int z;
        final SlopeRisk.Risk risk;

        Column(int x, int z, SlopeRisk.Risk risk) {
            this.x = x;
            this.z = z;
            this.risk = risk;
        }
    }

    /** The columns that give way with this one, nearest first: none unless it is unstable itself. */
    private static List<Column> unstable(SnowGround ground, int startX, int startZ) {
        List<Column> found = new ArrayList<Column>();
        Set<Long> seen = new HashSet<Long>();
        Deque<int[]> open = new ArrayDeque<int[]>();
        open.add(new int[] { startX, startZ });
        seen.add(Slide.key(startX, startZ));

        while (!open.isEmpty() && found.size() < Config.avalancheMaxReleaseColumns) {
            int[] at = open.poll();
            SlopeRisk.Risk risk = SlopeRisk.assess(ground, at[0], at[1]);
            if (risk.score < (found.isEmpty() ? UNSTABLE : SPREADS)) continue;
            found.add(new Column(at[0], at[1], risk));
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (seen.add(Slide.key(at[0] + dx, at[1] + dz))) open.add(new int[] { at[0] + dx, at[1] + dz });
                }
            }
        }
        return found;
    }

    /** Lets the slope go, if it is still unstable enough. */
    private static void release(Pending from) {
        SnowGround ground = new WorldSnowGround(from.world);
        // Every score is read before any snow is taken, which would change its neighbours'.
        List<Column> columns = unstable(ground, from.x, from.z);
        if (columns.size() < Config.avalancheMinReleaseColumns) return;

        Slide slide = new Slide(
            ground,
            Config.avalancheMaxMass,
            Config.avalancheMaxDebrisLayers,
            Config.avalancheGatherSeconds * STEPS_A_SECOND,
            Config.avalanchePatchChancePercent / 100F,
            Config.avalanchePatchMaxLayers,
            from.world.rand.nextLong());
        // Looked at before any snow is taken from under them.
        boolean caught = false;
        if (from.starter != null) {
            for (Column column : columns) caught |= SlideVictims.grips(ground, from.starter, column.x, column.z);
        }
        for (Column column : columns) {
            // One layer stays, so the slope stays white and too thin to slide again soon.
            int layers = ground.snow(column.x, column.z) - 1;
            if (layers > 0) {
                slide.release(column.x, column.z, layers, column.risk.directionX, column.risk.directionZ);
            }
        }
        if (slide.done()) return;

        Running next = new Running();
        next.world = from.world;
        next.ground = ground;
        next.slide = slide;
        next.id = from.id;
        next.x = from.x;
        next.y = from.y;
        next.z = from.z;
        next.caught = caught ? from.starter : null;
        running.add(next);
    }

    /** Moves the slides that are due, in what is left of the tick's budget. A step that does not fit carries over. */
    private static void move(long started) {
        if (running.isEmpty()) return;
        long deadline = started + Config.avalancheBudgetMillis * 1000000L;

        for (Running next : running) {
            next.waited++;
            int interval = next.slide.steps() < SLOW_STEPS ? SLOW_STEP_TICKS : STEP_TICKS;
            if (!next.stepping && next.waited < interval) continue;
            if (!next.stepping) {
                next.stepping = true;
                next.waited = 0;
            }
            // Always one batch, so no slide is starved by the others.
            do {
                if (next.slide.advance(BATCH)) {
                    next.stepping = false;
                    SlideVictims.hit(next.world, next.ground, next.slide);
                    break;
                }
            } while (System.nanoTime() < deadline);
        }
        // Takes turns at going first.
        running.add(running.remove(0));
        retire();
    }

    private static void record(long spent) {
        ticks++;
        nanos += spent;
        worst = Math.max(worst, spent);
    }

    private static void retire() {
        for (Iterator<Running> slides = running.iterator(); slides.hasNext();) {
            Running ended = slides.next();
            Slide slide = ended.slide;
            if (!slide.done()) continue;
            tellEnded(ended.world, ended.id, ended.x, ended.y, ended.z);
            pickedUp += slide.pickedUp();
            laid += slide.laid();
            swallowed += slide.swallowed();
            destroyed += slide.destroyed();
            slides.remove();
        }
    }

    private static void tellFront(Running slide) {
        List<Slide.Flow> flows = slide.slide.front(AvalancheMessage.MAX_POINTS);
        List<AvalancheMessage.Point> points = new ArrayList<AvalancheMessage.Point>(flows.size());
        for (Slide.Flow flow : flows) {
            int height = slide.ground.ground(flow.x, flow.z);
            if (height == SnowGround.WALL) continue;
            int top = height + (slide.ground.snow(flow.x, flow.z) + flow.mass) / 8;
            points.add(new AvalancheMessage.Point(flow.x, top, flow.z, flow.directionX, flow.directionZ, flow.mass));
        }
        if (points.isEmpty()) return;

        AvalancheMessage.Point head = points.get(0);
        AvalancheMessage message = new AvalancheMessage(
            AvalancheMessage.RUNNING,
            slide.id,
            head.x,
            head.y,
            head.z,
            slide.slide.moving(),
            points.toArray(new AvalancheMessage.Point[points.size()]));
        tell(slide.world, message, head.x, head.z);
    }

    /** Sends to the players near a place. */
    private static void tell(WorldServer world, AvalancheMessage message, int x, int z) {
        for (Object entry : world.playerEntities) {
            EntityPlayerMP player = (EntityPlayerMP) entry;
            double dx = player.posX - x;
            double dz = player.posZ - z;
            if (dx * dx + dz * dz <= HEARING * HEARING) Blizzard.send(message, player);
        }
    }

    /** Everyone hears of an ending, wherever they have got to since they heard it start. */
    private static void tellEnded(WorldServer world, int id, int x, int y, int z) {
        AvalancheMessage message = new AvalancheMessage(AvalancheMessage.ENDED, id, x, y, z);
        for (Object entry : world.playerEntities) Blizzard.send(message, (EntityPlayerMP) entry);
    }

    /** Forgets slopes about to go and brings every slide to rest at once. Returns how many there were. */
    static int stop() {
        int count = pending.size() + running.size();
        for (Pending next : pending) tellEnded(next.world, next.id, next.x, next.y, next.z);
        pending.clear();
        for (Running next : running) next.slide.settle();
        retire();
        return count;
    }

    /**
     * For a stopping server, before its last save: brings all snow to rest, and forgets everything so that nothing
     * carries over to the next world.
     */
    public static void shutdown() {
        stop();
        AvalancheTriggers.clear();
        pickedUp = laid = swallowed = destroyed = 0;
        ticks = nanos = worst = 0;
    }

    /** What /avalanche status shows: running slides, then totals since the server started. */
    static List<String> status() {
        long moving = 0;
        long columns = 0;
        long picked = pickedUp;
        long down = laid;
        long water = swallowed;
        long lost = destroyed;
        for (Running next : running) {
            moving += next.slide.moving();
            columns += next.slide.columns();
            picked += next.slide.pickedUp();
            down += next.slide.laid();
            water += next.slide.swallowed();
            lost += next.slide.destroyed();
        }
        List<String> lines = new ArrayList<String>();
        lines.add(
            running.size() + " running and "
                + pending.size()
                + " about to go. "
                + moving
                + " layers moving on "
                + columns
                + " columns.");
        lines.add(
            "Since the server started, in layers: " + picked
                + " picked up, "
                + down
                + " laid, "
                + water
                + " swallowed, "
                + lost
                + " destroyed.");
        lines.add(
            String.format(
                Locale.ROOT,
                "Over %d ticks of release and movement: %.3f ms a tick, worst %.3f ms.",
                ticks,
                ticks == 0 ? 0 : nanos / 1e6 / ticks,
                worst / 1e6));
        return lines;
    }
}
