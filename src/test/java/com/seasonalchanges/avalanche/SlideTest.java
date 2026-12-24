package com.seasonalchanges.avalanche;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Random;

import org.junit.Test;

public class SlideTest {

    /** A square of ground, walled all round as unloaded chunks would be. */
    private static class Field implements SnowGround {

        static final int SIZE = 64;
        final int[][] height = new int[SIZE][SIZE];
        final int[][] depth = new int[SIZE][SIZE];
        final boolean[][] bare = new boolean[SIZE][SIZE];
        final boolean[][] water = new boolean[SIZE][SIZE];
        int cap = 32;

        private static boolean inside(int x, int z) {
            return x >= 0 && z >= 0 && x < SIZE && z < SIZE;
        }

        @Override
        public int ground(int x, int z) {
            return inside(x, z) ? height[x][z] : WALL;
        }

        @Override
        public int snow(int x, int z) {
            return inside(x, z) ? depth[x][z] : 0;
        }

        @Override
        public boolean holds(int x, int z) {
            return inside(x, z) && !bare[x][z] && !water[x][z];
        }

        @Override
        public boolean swallows(int x, int z) {
            return inside(x, z) && water[x][z];
        }

        @Override
        public int trunksNear(int x, int z, int radius) {
            return 0;
        }

        @Override
        public int take(int x, int z, int layers) {
            assertTrue("write to an unloaded column", inside(x, z));
            int taken = Math.max(0, Math.min(layers, depth[x][z]));
            depth[x][z] -= taken;
            return taken;
        }

        @Override
        public int give(int x, int z, int layers) {
            assertTrue("write to an unloaded column", inside(x, z));
            if (!holds(x, z)) return 0;
            int given = Math.max(0, Math.min(layers, cap - depth[x][z]));
            depth[x][z] += given;
            return given;
        }

        int total() {
            int total = 0;
            for (int[] row : depth) for (int layers : row) total += layers;
            return total;
        }

        /** Falls one block a block eastwards until x = foot, then lies flat at 40. */
        static Field slope(int foot) {
            Field field = new Field();
            for (int x = 0; x < SIZE; x++) {
                for (int z = 0; z < SIZE; z++) field.height[x][z] = 40 + Math.max(0, foot - x);
            }
            return field;
        }

        /** A patch of deep snow near the top, set moving east. */
        Slide avalanche() {
            return avalanche(new Slide(this, 12000));
        }

        Slide avalanche(Slide slide) {
            for (int x = 2; x < 10; x++) {
                for (int z = 28; z < 36; z++) depth[x][z] = 16;
            }
            for (int x = 2; x < 10; x++) {
                for (int z = 28; z < 36; z++) slide.release(x, z, 15, 1, 0);
            }
            return slide;
        }
    }

    /** Runs a slide to its end, checking at every step that no snow appears or vanishes. */
    private static void run(Field field, Slide slide, int total, int columnsAtATime) {
        for (int guard = 0; !slide.done(); guard++) {
            assertTrue("the slide never ends", guard < 1000000);
            slide.advance(columnsAtATime);
            assertEquals(total, field.total() + slide.moving() + slide.swallowed() + slide.destroyed());
            assertEquals(slide.pickedUp(), slide.moving() + slide.laid() + slide.swallowed() + slide.destroyed());
        }
    }

    @Test
    public void runsDownASlopeAndStopsOnTheFlat() {
        Field field = Field.slope(20);
        Slide slide = field.avalanche();
        int total = field.total() + slide.moving();
        run(field, slide, total, 1000);
        int below = 0;
        for (int x = 20; x < Field.SIZE; x++) {
            for (int z = 0; z < Field.SIZE; z++) below += field.depth[x][z];
        }
        assertTrue("snow reaches the flat: " + below, below > slide.pickedUp() / 2);
        for (int z = 0; z < Field.SIZE; z++) assertEquals(0, field.depth[Field.SIZE - 1][z]);
    }

    @Test
    public void scoursTheSnowInAndBesideItsPath() {
        Field field = Field.slope(30);
        for (int x = 10; x < 24; x++) {
            for (int z = 0; z < Field.SIZE; z++) field.depth[x][z] = 8;
        }
        Slide slide = field.avalanche();
        int released = slide.pickedUp();
        run(field, slide, field.total() + slide.moving(), 1000);
        assertTrue("grew from " + released + " to " + slide.pickedUp(), slide.pickedUp() > released * 2);
        // Beyond the eight columns that were released.
        assertEquals(1, field.depth[14][27]);
        assertEquals(1, field.depth[14][36]);
    }

    /** Snow deeper than a step of the slope must not be held up by the snow below it that has yet to move. */
    @Test
    public void deepSnowLeavesTheSlope() {
        for (int seed = 0; seed < 5; seed++) {
            Random random = new Random(seed);
            Field field = Field.slope(30);
            field.cap = 48;
            for (int x = 2; x < 22; x++) {
                for (int z = 22; z < 42; z++) field.depth[x][z] = 24 + random.nextInt(25);
            }
            Slide slide = new Slide(field, 30000);
            for (int x = 2; x < 22; x++) {
                for (int z = 22; z < 42; z++) slide.release(x, z, field.depth[x][z] - 1, 1, 0);
            }
            int released = slide.pickedUp();
            run(field, slide, field.total() + slide.moving(), 1000);

            int left = 0;
            for (int x = 2; x < 22; x++) {
                for (int z = 0; z < Field.SIZE; z++) left += field.depth[x][z];
            }
            String result = "of " + released + " layers, " + left + " still there, " + slide.destroyed() + " destroyed";
            assertTrue(result, left < released / 5);
            assertTrue(result, slide.destroyed() < released / 10);
        }
    }

    /** The cap is on what the slide adds, so snow already deeper than the cap still takes debris. */
    @Test
    public void capsOnlyTheSnowItAdds() {
        int cap = 48;
        for (int deep : new int[] { 8, 47, 60, 100 }) {
            Field field = Field.slope(30);
            field.cap = 1000;
            for (int[] row : field.depth) Arrays.fill(row, deep);
            Slide slide = new Slide(field, 30000, cap, Slide.MAX_STEPS, 0, 1, 0);
            for (int x = 2; x < 22; x++) {
                for (int z = 22; z < 42; z++) slide.release(x, z, deep - 1, 1, 0);
            }
            run(field, slide, field.total() + slide.moving(), 1000);

            int deepest = 0;
            for (int[] row : field.depth) for (int layers : row) deepest = Math.max(deepest, layers);
            String result = deep + " deep: "
                + slide.pickedUp()
                + " picked up, "
                + slide.destroyed()
                + " destroyed, deepest "
                + deepest;
            assertTrue(result, slide.destroyed() < slide.pickedUp() / 100);
            assertTrue(result, deepest > deep && deepest <= deep + cap);
        }
    }

    /** Layers lying on the slope below the released patch, where nothing comes to rest of itself. */
    private static int onTheSlope(Field field) {
        int layers = 0;
        for (int x = 12; x < 25; x++) {
            for (int z = 0; z < Field.SIZE; z++) layers += field.depth[x][z];
        }
        return layers;
    }

    @Test
    public void leavesPatchesOnceItStopsGathering() {
        Field plain = Field.slope(30);
        Slide without = plain.avalanche();
        run(plain, without, plain.total() + without.moving(), 1000);

        Field patchy = Field.slope(30);
        Slide with = patchy.avalanche(new Slide(patchy, 12000, 48, 3, 0.3F, 4, 1));
        run(patchy, with, patchy.total() + with.moving(), 1000);
        assertTrue("patches on the slope", onTheSlope(patchy) > onTheSlope(plain) + 50);
    }

    @Test
    public void patchesDoNotDependOnHowTheStepsAreSplit() {
        Field whole = Field.slope(30);
        Field split = Field.slope(30);
        Slide first = whole.avalanche(new Slide(whole, 12000, 48, 3, 0.3F, 4, 1));
        Slide second = split.avalanche(new Slide(split, 12000, 48, 3, 0.3F, 4, 1));
        run(whole, first, whole.total() + first.moving(), 100000);
        run(split, second, split.total() + second.moving(), 3);
        for (int x = 0; x < Field.SIZE; x++) assertArrayEquals(whole.depth[x], split.depth[x]);
    }

    /** A valley across the way of the slide, deep in snow, with uneven sides. */
    private static Field valley() {
        Random random = new Random(1);
        Field field = new Field();
        field.cap = 48;
        for (int x = 0; x < Field.SIZE; x++) {
            for (int z = 0; z < Field.SIZE; z++) {
                field.height[x][z] = 40 + Math.max(0, 28 - x) + Math.max(0, x - 36) + random.nextInt(2);
                field.depth[x][z] = 8 + random.nextInt(8);
            }
        }
        return field;
    }

    /** Snow that has come to rest stays: no pile may shrink again, however little of a step has been done. */
    @Test
    public void pilesOnceLaidStay() {
        Field field = valley();
        Slide slide = field.avalanche(new Slide(field, 12000, 48, 60, 0.15F, 4, 1));
        int[][] before = new int[Field.SIZE][];
        boolean[][] laid = new boolean[Field.SIZE][Field.SIZE];
        for (int x = 0; x < Field.SIZE; x++) before[x] = field.depth[x].clone();
        while (!slide.done()) {
            slide.advance(3);
            for (int x = 0; x < Field.SIZE; x++) {
                for (int z = 0; z < Field.SIZE; z++) {
                    int now = field.depth[x][z];
                    if (laid[x][z]) assertTrue("the pile at " + x + ", " + z + " shrank", now >= before[x][z]);
                    laid[x][z] |= now > before[x][z];
                    before[x][z] = now;
                }
            }
        }
    }

    /** Snow must not mill about at the bottom of a valley until its energy has worn off. */
    @Test
    public void stopsSoonInAValley() {
        Field field = valley();
        Slide slide = field.avalanche(new Slide(field, 12000, 48, 60, 0.15F, 4, 1));
        run(field, slide, field.total() + slide.moving(), 1000);
        assertTrue("took " + slide.steps() + " steps", slide.steps() < 60);
    }

    @Test
    public void stopsAtATallWall() {
        Field field = Field.slope(20);
        for (int z = 0; z < Field.SIZE; z++) field.height[24][z] = 100;
        Slide slide = field.avalanche();
        run(field, slide, field.total() + slide.moving(), 1000);
        for (int x = 24; x < Field.SIZE; x++) {
            for (int z = 0; z < Field.SIZE; z++) assertEquals(0, field.depth[x][z]);
        }
    }

    @Test
    public void flowsRoundASmallHouse() {
        Field field = Field.slope(20);
        for (int x = 22; x < 27; x++) {
            for (int z = 30; z < 34; z++) field.height[x][z] = 60;
        }
        Slide slide = field.avalanche();
        run(field, slide, field.total() + slide.moving(), 1000);
        int beside = 0;
        for (int x = 22; x < 27; x++) {
            for (int z = 30; z < 34; z++) assertEquals("snow on the house", 0, field.depth[x][z]);
            beside += field.depth[x][29] + field.depth[x][34];
        }
        assertTrue("snow against the walls", beside > 0);
    }

    @Test
    public void goesOverAWallOnceThePileReachesTheTop() {
        Field field = Field.slope(20);
        for (int z = 0; z < Field.SIZE; z++) field.height[22][z] = 42;
        Slide slide = field.avalanche();
        run(field, slide, field.total() + slide.moving(), 1000);
        int beyond = 0;
        for (int x = 23; x < Field.SIZE; x++) {
            for (int z = 0; z < Field.SIZE; z++) beyond += field.depth[x][z];
        }
        assertTrue(beyond > 0);
    }

    @Test
    public void columnsThatDoNotHoldSnowStayEmpty() {
        Field field = Field.slope(20);
        for (int x = 20; x < 30; x++) {
            for (int z = 0; z < Field.SIZE; z += 2) field.bare[x][z] = true;
        }
        Slide slide = field.avalanche();
        run(field, slide, field.total() + slide.moving(), 1000);
        for (int x = 20; x < 30; x++) {
            for (int z = 0; z < Field.SIZE; z += 2) assertEquals(0, field.depth[x][z]);
        }
    }

    @Test
    public void waterSwallowsSnow() {
        Field field = Field.slope(20);
        for (int x = 20; x < Field.SIZE; x++) {
            for (int z = 0; z < Field.SIZE; z++) field.water[x][z] = true;
        }
        Slide slide = field.avalanche();
        run(field, slide, field.total() + slide.moving(), 1000);
        assertTrue(slide.swallowed() > 0);
    }

    @Test
    public void conservesSnowOnRoughGround() {
        for (int seed = 0; seed < 20; seed++) {
            Random random = new Random(seed);
            Field field = Field.slope(40);
            for (int x = 0; x < Field.SIZE; x++) {
                for (int z = 0; z < Field.SIZE; z++) {
                    field.height[x][z] += random.nextInt(4);
                    field.depth[x][z] = random.nextInt(12);
                    field.bare[x][z] = random.nextInt(10) == 0;
                    field.water[x][z] = random.nextInt(20) == 0;
                }
            }
            field.cap = 16;
            Slide slide = field.avalanche();
            run(field, slide, field.total() + slide.moving(), 7);
        }
    }

    @Test
    public void theResultDoesNotDependOnHowTheStepsAreSplit() {
        Field whole = Field.slope(20);
        Field split = Field.slope(20);
        Slide first = whole.avalanche();
        Slide second = split.avalanche();
        run(whole, first, whole.total() + first.moving(), 100000);
        run(split, second, split.total() + second.moving(), 3);
        for (int x = 0; x < Field.SIZE; x++) assertArrayEquals(whole.depth[x], split.depth[x]);
    }

    @Test
    public void headingFollowsTheSnowNearAPoint() {
        Slide slide = Field.slope(20)
            .avalanche();

        Slide.Heading uphill = slide.heading(1, 32, 8);
        assertEquals(1, uphill.directionX, 1e-6);
        assertEquals(0, uphill.directionZ, 1e-6);
        assertTrue("behind the snow", uphill.lead < 0);
        assertTrue("ahead of the snow", slide.heading(12, 32, 8).lead > 3);
        assertNull(slide.heading(40, 32, 8));
    }

    @Test
    public void settlingMidSlideLosesNothing() {
        Field field = Field.slope(20);
        Slide slide = field.avalanche();
        int total = field.total() + slide.moving();
        for (int i = 0; i < 100; i++) slide.advance(1);
        slide.settle();
        assertTrue(slide.done());
        assertEquals(total, field.total() + slide.swallowed() + slide.destroyed());
    }
}
