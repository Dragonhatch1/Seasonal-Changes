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
        assertEquals(Kind.OPEN, SnowDepth.kind(64, 64, 64, false));
        assertEquals(Kind.OPEN, SnowDepth.kind(64, 64, 60, false));
        assertEquals(Kind.DRIFT, SnowDepth.kind(64, 65, 64, false));
        assertEquals(Kind.DRIFT, SnowDepth.kind(64, 60, 70, false));
        assertEquals(Kind.EXPOSED, SnowDepth.kind(64, 63, 60, false));
        assertEquals(Kind.LEAVES, SnowDepth.kind(64, 70, 70, true));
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
}
