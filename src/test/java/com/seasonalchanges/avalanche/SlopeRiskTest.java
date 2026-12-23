package com.seasonalchanges.avalanche;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SlopeRiskTest {

    private interface Heights {

        int at(int x, int z);
    }

    /** Ground of any shape with the same snow everywhere. */
    private static class Hill implements SnowGround {

        private final Heights heights;
        private final int snow;
        int trunks;
        int treeSearches;

        Hill(Heights heights, int snow) {
            this.heights = heights;
            this.snow = snow;
        }

        @Override
        public int ground(int x, int z) {
            return heights.at(x, z);
        }

        @Override
        public int snow(int x, int z) {
            return snow;
        }

        @Override
        public boolean holds(int x, int z) {
            return true;
        }

        @Override
        public boolean swallows(int x, int z) {
            return false;
        }

        @Override
        public int trunksNear(int x, int z, int radius) {
            treeSearches++;
            return trunks;
        }

        @Override
        public int take(int x, int z, int layers) {
            return 0;
        }

        @Override
        public int give(int x, int z, int layers) {
            return 0;
        }
    }

    private static final Heights FLAT = (x, z) -> 64;
    /** Falls one block for every block east. */
    private static final Heights STEEP = (x, z) -> 64 - x;
    /** Falls one block for every two east. */
    private static final Heights GENTLE = (x, z) -> 64 - Math.floorDiv(x, 2);

    private static float score(SnowGround ground) {
        return SlopeRisk.score(ground, 0, 0);
    }

    @Test
    public void flatGroundNeverSlides() {
        assertEquals(0, score(new Hill(FLAT, 160)), 0);
    }

    @Test
    public void deepSnowOnASteepSlopeScoresFull() {
        SlopeRisk.Risk risk = SlopeRisk.assess(new Hill(STEEP, 16), 0, 0);
        assertEquals(1, risk.score, 0);
        assertEquals(8, risk.drop, 0);
        assertEquals(1, risk.directionX);
        assertEquals(0, risk.directionZ);
    }

    @Test
    public void gentleSlopesBarelyCount() {
        assertEquals(0.2F, score(new Hill(GENTLE, 16)), 0.001F);
    }

    @Test
    public void thinSnowScoresLowAndSingleLayersNothing() {
        assertEquals(0.2F, score(new Hill(STEEP, 6)), 0.001F);
        assertEquals(0, score(new Hill(STEEP, 4)), 0);
        assertEquals(0, score(new Hill(STEEP, 1)), 0);
    }

    @Test
    public void diagonalSlopesCountByTheirRealLength() {
        SlopeRisk.Risk risk = SlopeRisk.assess(new Hill((x, z) -> 64 - Math.floorDiv(x + z, 2), 16), 0, 0);
        assertEquals(8 / 1.4F, risk.drop, 0.001F);
        assertEquals(1, risk.directionX);
        assertEquals(1, risk.directionZ);
    }

    @Test
    public void treesHoldTheSlope() {
        Hill hill = new Hill(STEEP, 16);
        hill.trunks = 2;
        assertEquals(0.5F, score(hill), 0.001F);
        hill.trunks = 4;
        assertEquals(0, score(hill), 0);
        hill.trunks = 9;
        assertEquals(0, score(hill), 0);
    }

    @Test
    public void treesAreOnlySearchedForWhereTheyMatter() {
        Hill hill = new Hill(FLAT, 16);
        score(hill);
        assertEquals(0, hill.treeSearches);
    }

    @Test
    public void aPitBetweenTwoReadingsSkipsThatDirection() {
        // Down to a pit 4 blocks out, then up again: snow cannot run out this way.
        Hill pit = new Hill((x, z) -> x == 4 ? 40 : x > 4 ? 60 : 64, 16);
        assertEquals(0, score(pit), 0);
    }

    @Test
    public void unloadedGroundIsNotAWayDown() {
        Hill edge = new Hill((x, z) -> x > 4 ? SnowGround.WALL : 64 - x, 16);
        SlopeRisk.Risk risk = SlopeRisk.assess(edge, 0, 0);
        assertEquals(0, risk.drop, 0);
        assertEquals(0, score(new Hill((x, z) -> SnowGround.WALL, 16)), 0);
    }
}
