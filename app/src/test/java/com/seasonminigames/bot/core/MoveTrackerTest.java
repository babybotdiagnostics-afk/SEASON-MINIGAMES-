package com.seasonminigames.bot.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MoveTrackerTest {
    @Test public void waitsForEvidenceAndLearnsByBombCount() {
        MoveTracker tracker = new MoveTracker("");
        for (int i = 0; i < 7; i++) tracker.record(42, 20, 9, 2, 2, 30);
        assertEquals(20.0, tracker.estimate(20, 2), 0);
        tracker.record(42, 20, 9, 2, 2, 30);
        assertTrue(tracker.estimate(20, 2) > 20);
        assertTrue(tracker.estimate(20, 2) <= 27);
        assertEquals(20.0, tracker.estimate(20, 1), 0);
    }

    @Test public void retainsTheLatestMovesAcrossRestarts() {
        MoveTracker tracker = new MoveTracker("");
        tracker.record(80, 25, 10, 2, 2, 35);
        for (int i = 0; i < 300; i++) tracker.record(9, 8, 8, 0, 1, 20);
        MoveTracker restored = new MoveTracker(tracker.encode() + "bad,row\n-1,9,8,0,1,20\n");
        assertEquals(300, restored.size());
        assertEquals(8.0, restored.averagePredicted(), 0);
        assertEquals(9.0, restored.averageActual(), 0);
        assertEquals(tracker.estimate(8, 0), restored.estimate(8, 0), 0);
        assertEquals(25.0, restored.estimate(25, 2), 0);
    }
}
