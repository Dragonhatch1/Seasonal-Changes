package com.seasonalchanges.blizzard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.seasonalchanges.blizzard.BlizzardCycle.Phase;

public class BlizzardCycleTest {

    private static final float EXACT = 0.0001F;

    private static void run(BlizzardCycle cycle, int ticks) {
        for (int i = 0; i < ticks; i++) cycle.tick();
    }

    @Test
    public void buildsHoldsFadesAndStops() {
        BlizzardCycle cycle = new BlizzardCycle(100, 200);
        cycle.start(50);
        assertEquals(Phase.BUILDING, cycle.phase());
        assertEquals(350, cycle.totalTicksLeft());
        assertEquals(0, cycle.intensity(), EXACT);

        run(cycle, 50);
        assertEquals(0.5F, cycle.intensity(), EXACT);

        run(cycle, 50);
        assertEquals(Phase.PEAK, cycle.phase());
        assertEquals(1, cycle.intensity(), EXACT);

        run(cycle, 50);
        assertEquals(Phase.FADING, cycle.phase());
        assertEquals(1, cycle.intensity(), EXACT);

        run(cycle, 100);
        assertEquals(0.5F, cycle.intensity(), EXACT);

        run(cycle, 100);
        assertFalse(cycle.active());
        assertEquals(0, cycle.intensity(), EXACT);
        assertEquals(0, cycle.totalTicksLeft());
    }

    @Test
    public void endingWhileBuildingFadesFromTheCurrentStrength() {
        BlizzardCycle cycle = new BlizzardCycle(100, 200);
        cycle.start(50);
        run(cycle, 25);
        cycle.end();
        assertEquals(Phase.FADING, cycle.phase());
        assertEquals(0.25F, cycle.intensity(), EXACT);
        assertEquals(50, cycle.ticksLeft());
    }

    @Test
    public void endingAgainDoesNotRestartTheFade() {
        BlizzardCycle cycle = new BlizzardCycle(100, 200);
        cycle.start(50);
        run(cycle, 100);
        cycle.end();
        run(cycle, 40);
        cycle.end();
        assertEquals(160, cycle.ticksLeft());
    }

    @Test
    public void endingBeforeAnyStrengthStopsAtOnce() {
        BlizzardCycle cycle = new BlizzardCycle(100, 200);
        cycle.start(50);
        cycle.end();
        assertFalse(cycle.active());
    }

    @Test
    public void startingAgainKeepsTheStrength() {
        BlizzardCycle cycle = new BlizzardCycle(100, 200);
        cycle.start(50);
        run(cycle, 100);
        cycle.start(70);
        assertEquals(Phase.PEAK, cycle.phase());
        assertEquals(70, cycle.ticksLeft());

        cycle.end();
        run(cycle, 100);
        cycle.start(50);
        assertEquals(Phase.BUILDING, cycle.phase());
        assertEquals(0.5F, cycle.intensity(), EXACT);
    }

    @Test
    public void looksAheadAcrossPhases() {
        BlizzardCycle cycle = new BlizzardCycle(100, 200);
        cycle.start(50);
        assertEquals(0.5F, cycle.intensityIn(50), EXACT);
        assertEquals(1, cycle.intensityIn(120), EXACT);
        assertEquals(0.5F, cycle.intensityIn(250), EXACT);
        assertEquals(0, cycle.intensityIn(1000), EXACT);
    }

    @Test
    public void restoresASavedStorm() {
        BlizzardCycle cycle = new BlizzardCycle(100, 200);
        cycle.restore(Phase.PEAK, 30, 50);
        assertTrue(cycle.active());
        assertEquals(230, cycle.totalTicksLeft());

        cycle.restore(Phase.PEAK, 0, 50);
        assertFalse(cycle.active());
    }
}
