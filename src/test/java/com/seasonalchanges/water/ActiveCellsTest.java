package com.seasonalchanges.water;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ActiveCellsTest {

    private final ActiveCells cells = new ActiveCells();
    private final int[] position = new int[3];
    private final ActiveCells.Nearness nearOrigin = new ActiveCells.Nearness() {

        @Override
        public boolean isNear(int chunkX, int chunkZ) {
            return chunkX == 0 && chunkZ == 0;
        }
    };

    @Test
    public void positionsSurviveEncodingIncludingNegativeChunks() {
        cells.add(-1, 255, -17);
        assertTrue(cells.beginPass(false));
        assertTrue(cells.poll(false, position));
        assertArrayEquals(new int[] { -1, 255, -17 }, position);
        assertFalse(cells.poll(false, position));
        assertTrue(cells.passDone(false));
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
        cells.beginPass(false);
        assertTrue(cells.poll(false, position));
        cells.add(0, 1, 0);
        assertFalse(cells.poll(false, position));

        assertTrue(cells.beginPass(false));
        assertTrue(cells.poll(false, position));
        assertFalse(cells.poll(false, position));
        assertFalse(cells.beginPass(false));
    }

    @Test
    public void savingKeepsUnfinishedAndNewlyWokenCells() {
        cells.add(1, 1, 1);
        cells.add(2, 1, 1);
        cells.beginPass(false);
        cells.poll(false, position);
        cells.add(3, 1, 1);

        ActiveCells restored = new ActiveCells();
        restored.load(0, 0, cells.save(0, 0));
        assertEquals(2, restored.size());
    }

    @Test
    public void parkedCellsWaitUntilUnparkedAndAreSaved() {
        cells.park(15, 1, 0);
        assertFalse(cells.beginPass(false));

        ActiveCells restored = new ActiveCells();
        restored.load(0, 0, cells.save(0, 0));
        assertEquals(1, restored.size());

        cells.unpark(0, 0);
        assertTrue(cells.beginPass(false));
        assertTrue(cells.poll(false, position));
        assertArrayEquals(new int[] { 15, 1, 0 }, position);
        assertFalse(cells.poll(false, position));
        assertFalse(cells.beginPass(false));
        assertNull(cells.save(0, 0));
    }

    @Test
    public void droppingAChunkRemovesItFromThePass() {
        cells.add(0, 1, 0);
        cells.add(32, 1, 0);
        cells.beginPass(false);
        cells.dropChunk(0, 0);

        assertNull(cells.save(0, 0));
        assertTrue(cells.poll(false, position));
        assertEquals(32, position[0]);
        assertFalse(cells.poll(false, position));
    }

    @Test
    public void aDeferredChunkResumesFirstNextTickWithoutLosingItsCell() {
        cells.add(0, 1, 0);
        cells.add(1, 1, 0);
        cells.add(16, 1, 0);
        cells.add(32, 1, 0);
        cells.beginPass(false);

        assertTrue(cells.poll(false, position));
        assertArrayEquals(new int[] { 0, 1, 0 }, position);
        assertTrue(cells.poll(false, position));
        assertArrayEquals(new int[] { 1, 1, 0 }, position);
        cells.deferChunk(false);

        // The rest of the tick goes to other chunks.
        assertTrue(cells.poll(false, position));
        assertArrayEquals(new int[] { 16, 1, 0 }, position);
        assertTrue(cells.poll(false, position));
        assertArrayEquals(new int[] { 32, 1, 0 }, position);
        assertFalse(cells.poll(false, position));
        assertFalse(cells.passDone(false));

        cells.resumeDeferred();
        assertTrue(cells.poll(false, position));
        assertArrayEquals(new int[] { 1, 1, 0 }, position);
        assertFalse(cells.poll(false, position));
        assertTrue(cells.passDone(false));
    }

    @Test
    public void deferredChunksResumeAheadOfUnreachedOnesInOrder() {
        cells.add(0, 1, 0);
        cells.add(16, 1, 0);
        cells.add(32, 1, 0);
        cells.beginPass(false);

        cells.poll(false, position);
        cells.deferChunk(false);
        cells.poll(false, position);
        cells.deferChunk(false);

        cells.resumeDeferred();
        cells.poll(false, position);
        assertEquals(0, position[0]);
        cells.poll(false, position);
        assertEquals(16, position[0]);
        cells.poll(false, position);
        assertEquals(32, position[0]);
    }

    @Test
    public void droppingADeferredChunkForgetsIt() {
        cells.add(0, 1, 0);
        cells.beginPass(false);
        cells.poll(false, position);
        cells.deferChunk(false);
        cells.dropChunk(0, 0);
        assertTrue(cells.passDone(false));
    }

    @Test
    public void aChunkDroppedThenWokenAgainIsQueued() {
        cells.add(0, 1, 0);
        cells.dropChunk(0, 0);
        cells.add(1, 1, 0);
        assertTrue(cells.beginPass(false));
        assertTrue(cells.poll(false, position));
        assertArrayEquals(new int[] { 1, 1, 0 }, position);
    }

    @Test
    public void aChunkEmptiedByAPassIsQueuedWhenWokenAgain() {
        cells.add(0, 1, 0);
        cells.beginPass(false);
        cells.poll(false, position);
        assertFalse(cells.poll(false, position));
        assertFalse(cells.beginPass(false));
        cells.add(2, 1, 0);
        assertTrue(cells.beginPass(false));
        assertTrue(cells.poll(false, position));
        assertArrayEquals(new int[] { 2, 1, 0 }, position);
    }

    @Test
    public void nearWaterStepsAgainWhileFarWaterIsStillWaiting() {
        cells.add(0, 1, 0);
        cells.add(160, 1, 0);
        cells.assign(nearOrigin);
        cells.beginPass(true);
        cells.beginPass(false);

        assertTrue(cells.poll(true, position));
        cells.add(1, 1, 0);
        assertFalse(cells.poll(true, position));
        assertTrue(cells.beginPass(true));
        assertTrue(cells.poll(true, position));
        assertEquals(1, position[0]);

        assertTrue(cells.poll(false, position));
        assertEquals(160, position[0]);
    }

    @Test
    public void aChunkChangingGroupsKeepsTheRestOfItsPass() {
        cells.add(0, 1, 0);
        cells.add(1, 1, 0);
        cells.beginPass(false);
        cells.poll(false, position);

        cells.assign(nearOrigin);
        assertTrue(cells.passDone(false));
        assertEquals(1, cells.nearSize());
        assertTrue(cells.poll(true, position));
        assertEquals(1, position[0]);
        assertFalse(cells.poll(true, position));
    }

    @Test
    public void countsOnlyTheChunksAskedAbout() {
        ActiveCells cells = new ActiveCells();
        cells.add(0, 60, 0);
        cells.add(5000, 60, 5000);
        cells.add(5001, 60, 5000);
        assertEquals(3, cells.size());
        assertEquals(1, cells.size(nearOrigin));
    }
}
