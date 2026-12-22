package com.seasonalchanges.water;

import static org.junit.Assert.assertArrayEquals;

import org.junit.Test;

public class SeaReachTest {

    /** S is sea, . is low ground, # blocks the way (high ground or river). */
    private static void check(String[] map, String[] expected) {
        int width = map.length;
        boolean[] sources = new boolean[width * width];
        boolean[] open = new boolean[width * width];
        boolean[] want = new boolean[width * width];
        for (int z = 0; z < width; z++) {
            for (int x = 0; x < width; x++) {
                sources[z * width + x] = map[z].charAt(x) == 'S';
                open[z * width + x] = map[z].charAt(x) != '#';
                want[z * width + x] = expected[z].charAt(x) == 'x';
            }
        }
        assertArrayEquals(want, SeaReach.compute(sources, open, width));
    }

    @Test
    public void followsAWindingInlet() {
        check(new String[] { "S..#", "##.#", "#..#", "#.##" }, new String[] { "xxx-", "--x-", "-xx-", "-x--" });
    }

    @Test
    public void leavesCutOffPonds() {
        check(new String[] { "S#..", "S#..", "S###", "S#.#" }, new String[] { "x---", "x---", "x---", "x---" });
    }

    @Test
    public void doesNotLeakThroughCorners() {
        check(new String[] { "S#", "#." }, new String[] { "x-", "--" });
    }

    @Test
    public void nearStopsAtTheReachAndDoesNotWrap() {
        boolean[] sources = new boolean[16];
        sources[3] = true;
        boolean[] near = SeaReach.near(sources, 4, 1);
        boolean[] want = new boolean[16];
        want[2] = want[3] = want[6] = want[7] = true;
        assertArrayEquals(want, near);
    }

    @Test
    public void reachesNothingWithoutSea() {
        check(new String[] { "..", ".." }, new String[] { "--", "--" });
    }
}
