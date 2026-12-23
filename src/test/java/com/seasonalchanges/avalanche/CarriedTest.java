package com.seasonalchanges.avalanche;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class CarriedTest {

    private final AvalancheView.Carried east = new AvalancheView.Carried(1, 0, 1);

    @Test
    public void gathersSpeedAlongTheSnowsWay() {
        assertEquals(0.15, east.push(0, 0)[0], 1e-9);
        assertEquals(0.5, east.push(0.45, 0)[0], 1e-9);
    }

    @Test
    public void leavesSidewaysMovementAlone() {
        assertEquals(0.2, east.push(0, 0.2)[1], 1e-9);
    }

    @Test
    public void neverSlowsAPlayerAlreadyGoingFaster() {
        assertEquals(0.8, east.push(0.8, 0)[0], 1e-9);
    }
}
