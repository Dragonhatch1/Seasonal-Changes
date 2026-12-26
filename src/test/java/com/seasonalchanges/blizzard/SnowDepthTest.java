package com.seasonalchanges.blizzard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.seasonalchanges.blizzard.SnowDepth.Kind;

public class SnowDepthTest {

    private static int change(Kind kind, int depth, int shallowest, int wallLayers, float roll) {
        return SnowDepth.change(kind, depth, shallowest, wallLayers, 8, 16, roll);
    }

    @Test
    public void readsTheGroundAlongTheWind() {
        assertEquals(Kind.OPEN, SnowDepth.kind(64, 64, 64, 64, false));
        assertEquals(Kind.OPEN, SnowDepth.kind(64, 64, 60, 63, false));
        assertEquals(Kind.DRIFT, SnowDepth.kind(64, 65, 64, 64, false));
        assertEquals(Kind.EXPOSED, SnowDepth.kind(64, 63, 60, 63, false));
        assertEquals(Kind.LEAVES, SnowDepth.kind(64, 70, 70, 70, true));
    }

    @Test
    public void slopesFacingTheWindGatherLessThanWalls() {
        // Rising gently downwind, then as a wall right beside the column.
        assertEquals(Kind.WINDWARD, SnowDepth.kind(64, 60, 70, 65, false));
        assertEquals(Kind.WINDWARD, SnowDepth.kind(64, 64, 70, 64, false));
        assertEquals(Kind.DRIFT, SnowDepth.kind(64, 60, 70, 66, false));
        // Sheltered from the wind wins, whatever lies downwind.
        assertEquals(Kind.DRIFT, SnowDepth.kind(64, 65, 70, 65, false));
    }

    @Test
    public void windwardGroundGainsAsOpenGroundDoes() {
        assertEquals(1, change(Kind.WINDWARD, 0, 0, 16, 0));
        assertEquals(0, change(Kind.WINDWARD, 8, 8, 16, 0));
        assertEquals(0, change(Kind.WINDWARD, 4, 1, 16, 0));
    }

    @Test
    public void openGroundGainsOneLayerUpToTheLimit() {
        assertEquals(1, change(Kind.OPEN, 0, 0, 0, 0));
        assertEquals(1, change(Kind.OPEN, 7, 7, 0, 0));
        assertEquals(0, change(Kind.OPEN, 8, 8, 0, 0));
        assertEquals(0, change(Kind.OPEN, 12, 12, 0, 0));
    }

    @Test
    public void driftsGrowTwiceAsFastAndDeeper() {
        assertEquals(2, change(Kind.DRIFT, 8, 8, 0, 0));
        assertEquals(1, change(Kind.DRIFT, 15, 15, 0, 0));
        assertEquals(0, change(Kind.DRIFT, 16, 16, 0, 0));
    }

    @Test
    public void onlyADriftAgainstAWallStandsSteeply() {
        assertEquals(0, change(Kind.OPEN, 4, 1, 0, 0));
        assertEquals(1, change(Kind.DRIFT, 3, 1, 0, 0));
        assertEquals(2, change(Kind.DRIFT, 9, 0, 16, 0));
    }

    @Test
    public void aDriftStandsSteeplyOnlyAsHighAsItsWall() {
        assertEquals(2, change(Kind.DRIFT, 6, 0, 8, 0));
        assertEquals(1, change(Kind.DRIFT, 7, 0, 8, 0));
        assertEquals(0, change(Kind.DRIFT, 8, 0, 8, 0));
        // Once its neighbours fill in, it may rise above the wall by the usual step.
        assertEquals(2, change(Kind.DRIFT, 8, 8, 8, 0));
    }

    @Test
    public void exposedGroundIsScouredButNeverBare() {
        assertEquals(1, change(Kind.EXPOSED, 1, 1, 0, 0.1F));
        assertEquals(0, change(Kind.EXPOSED, 4, 4, 0, 0.1F));
        assertEquals(-1, change(Kind.EXPOSED, 3, 3, 0, 0.3F));
        assertEquals(0, change(Kind.EXPOSED, 1, 1, 0, 0.3F));
        assertEquals(0, change(Kind.EXPOSED, 3, 3, 0, 0.9F));
    }

    @Test
    public void leavesHoldOneLayer() {
        assertEquals(1, change(Kind.LEAVES, 0, 0, 0, 0));
        assertEquals(0, change(Kind.LEAVES, 1, 0, 0, 0));
    }

    @Test
    public void meltwaterMatchesTheSnow() {
        assertEquals(8, SnowDepth.waterUnits(8, 100));
        assertEquals(2, SnowDepth.waterUnits(2, 100));
        assertEquals(1, SnowDepth.waterUnits(2, 50));
        assertEquals(0, SnowDepth.waterUnits(2, 20));
        assertEquals(0, SnowDepth.waterUnits(8, 0));
    }

    @Test
    public void meltsOnlyInClearDaylight() {
        assertTrue(SnowDepth.mayMelt(true, false, true));
        assertFalse(SnowDepth.mayMelt(true, true, true));
        assertFalse(SnowDepth.mayMelt(true, false, false));
        assertFalse(SnowDepth.mayMelt(false, false, true));
    }

    /** A column from the bottom up: a digit for layers of snow, w for meltwater or ice, # for anything else. */
    private static int meltingCell(final String cells, int ground) {
        return SnowDepth.meltingCell(new SnowDepth.Column() {

            private char at(int y) {
                return y >= 0 && y < cells.length() ? cells.charAt(y) : ' ';
            }

            @Override
            public int layers(int y) {
                return Character.isDigit(at(y)) ? at(y) - '0' : 0;
            }

            @Override
            public boolean meltwater(int y) {
                return at(y) == 'w';
            }
        }, ground);
    }

    @Test
    public void meltsTheTopmostSnow() {
        assertEquals(1, meltingCell("#5", 1));
        assertEquals(2, meltingCell("#83", 1));
        assertEquals(2, meltingCell("#81", 1));
        assertEquals(2, meltingCell("#88", 1));
    }

    @Test
    public void meltsSnowUnderItsOwnWater() {
        assertEquals(2, meltingCell("#88w", 4));
        assertEquals(1, meltingCell("#8www", 5));
        assertEquals(2, meltingCell("#81w", 4));
    }

    @Test
    public void findsSingleLayersButNotBareGround() {
        assertEquals(1, meltingCell("#1", 1));
        assertEquals(-1, meltingCell("#", 1));
        assertEquals(-1, meltingCell("#ww", 3));
        assertEquals(1, meltingCell("#1w", 3));
        assertEquals(-1, meltingCell("ww", 2));
    }

    @Test
    public void theFloorRisesThroughWinter() {
        assertEquals(1, SnowDepth.floor(true, 0));
        assertEquals(0, SnowDepth.floor(false, 0));
        assertEquals(3, SnowDepth.floor(true, 0.5));
        assertEquals(2, SnowDepth.floor(false, 0.5));
        assertEquals(6, SnowDepth.floor(true, 1));
        assertEquals(4, SnowDepth.floor(false, 1));
    }

    @Test
    public void buildupRisesInWinterAndFallsInTheThaw() {
        assertEquals(0.6, SnowDepth.buildup(0.5, true, 1, 10, 5), 1.0E-9);
        assertEquals(0.3, SnowDepth.buildup(0.5, false, 1, 10, 5), 1.0E-9);
        assertEquals(1, SnowDepth.buildup(1, true, 1, 10, 5), 0);
        assertEquals(0, SnowDepth.buildup(0, false, 1, 10, 5), 0);
    }

    @Test
    public void winterSnowfallFollowsTheWinterLengthAndCap() {
        long week = 7 * SnowDepth.TICKS_PER_REAL_DAY;
        assertEquals(250000, SnowDepth.winterLayerInterval(250000, week, 8));
        assertEquals(500000, SnowDepth.winterLayerInterval(250000, 2 * week, 8));
        assertEquals(125000, SnowDepth.winterLayerInterval(250000, week, 16));
        assertEquals(375000, SnowDepth.winterLayerInterval(250000, 3 * week, 16));
        assertEquals(1200, SnowDepth.winterLayerInterval(1, 1, 160));
    }

    @Test
    public void settingTheTimeHardlyCountsAsSleep() {
        assertEquals(1, SnowDepth.playedShare(24000, 24000), 0);
        assertEquals(0.75, SnowDepth.playedShare(18000, 24000), 1.0E-9);
        // A whole day skipped by command.
        assertEquals(0.5, SnowDepth.playedShare(1, 24000), 0);
        // The time was set back.
        assertEquals(1, SnowDepth.playedShare(30000, 24000), 0);
        assertEquals(1, SnowDepth.playedShare(1, 0), 0);
    }

    @Test
    public void onlyDeepSnowStopsTheWind() {
        assertFalse(SnowDepth.stopsWind(0));
        assertFalse(SnowDepth.stopsWind(4));
        assertTrue(SnowDepth.stopsWind(5));
        assertTrue(SnowDepth.stopsWind(8));
    }
}
