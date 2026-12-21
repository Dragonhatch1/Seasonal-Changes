package com.seasonalcycle.water;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ActiveCellsTest {

    private final ActiveCells cells = new ActiveCells();
    private final int[] position = new int[3];

    @Test
    public void positionsSurviveEncodingIncludingNegativeChunks() {
        cells.add(-1, 255, -17);
        assertTrue(cells.beginPass());
        assertTrue(cells.poll(position));
        assertArrayEquals(new int[] { -1, 255, -17 }, position);
        assertFalse(cells.poll(position));
        assertTrue(cells.passDone());
    }

    @Test
    public void aPositionIsQueuedOnce() {
        cells.add(3, 4, 5);
        cells.add(3, 4, 5);
        assertEquals(1, cells.size());
    }

    @Test
    public void cellsWokenDuringAPassWaitForTheNext() {
        cells.add(0, 1, 0);
        cells.beginPass();
        assertTrue(cells.poll(position));
        cells.add(0, 1, 0);
        assertFalse(cells.poll(position));

        assertTrue(cells.beginPass());
        assertTrue(cells.poll(position));
        assertFalse(cells.poll(position));
        assertFalse(cells.beginPass());
    }

    @Test
    public void savingKeepsUnfinishedAndNewlyWokenCells() {
        cells.add(1, 1, 1);
        cells.add(2, 1, 1);
        cells.beginPass();
        cells.poll(position);
        cells.add(3, 1, 1);

        ActiveCells restored = new ActiveCells();
        restored.load(0, 0, cells.save(0, 0));
        assertEquals(2, restored.size());
    }

    @Test
    public void droppingAChunkRemovesItFromThePass() {
        cells.add(0, 1, 0);
        cells.add(32, 1, 0);
        cells.beginPass();
        cells.dropChunk(0, 0);

        assertNull(cells.save(0, 0));
        assertTrue(cells.poll(position));
        assertEquals(32, position[0]);
        assertFalse(cells.poll(position));
    }
}
