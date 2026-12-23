package com.seasonalchanges.blizzard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.BitSet;

import org.junit.Test;

import com.seasonalchanges.water.RainSchedule;

public class SnowPicksTest {

    private static final int INTERVAL = 3600;

    private static int drain(SnowPicks picks) {
        int count = 0;
        for (SnowPicks.Batch batch = picks.next(); batch != null; batch = picks.next())
            count += batch.end - batch.start;
        return count;
    }

    private static void run(SnowPicks picks, long from, long to) {
        for (long time = from; time < to; time++) {
            picks.begin(time);
            picks.add(3, -5, time, INTERVAL);
            picks.trim(1);
        }
    }

    @Test
    public void nothingIsLostWhenNoTickHasTime() {
        SnowPicks picks = new SnowPicks();
        run(picks, 1000, 1000 + INTERVAL);
        assertEquals(256, drain(picks));
        assertNull(picks.next());
    }

    @Test
    public void keepsNoMoreThanOnePass() {
        SnowPicks picks = new SnowPicks();
        run(picks, 1000, 1000 + 3 * INTERVAL);
        assertEquals(256, drain(picks));
    }

    @Test
    public void forgetsWhatWasLeftAfterABreak() {
        SnowPicks picks = new SnowPicks();
        run(picks, 1000, 1000 + INTERVAL);
        picks.begin(1000 + INTERVAL + 50);
        assertTrue(picks.isEmpty());
    }

    /** Melting pauses at night, so its clock must stop too for a one-day interval to reach every column. */
    @Test
    public void clockOfMeltingTicksReachesEveryColumn() {
        int day = 24000;
        SnowPicks picks = new SnowPicks();
        BitSet columns = new BitSet();
        long meltTicks = 0;
        for (int time = 0; time < 2 * day; time++) {
            if (time % day >= day / 2) continue;
            picks.begin(meltTicks);
            picks.add(3, -5, meltTicks++, day);
            for (SnowPicks.Batch batch = picks.next(); batch != null; batch = picks.next()) {
                for (int pick = batch.start; pick < batch.end; pick++) columns.set(RainSchedule.column(pick));
            }
        }
        assertEquals(256, columns.cardinality());
    }

    @Test
    public void nobodyNearDropsEverything() {
        SnowPicks picks = new SnowPicks();
        run(picks, 1000, 1000 + INTERVAL);
        picks.trim(0);
        assertTrue(picks.isEmpty());
    }
}
