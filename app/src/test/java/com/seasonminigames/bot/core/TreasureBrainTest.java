package com.seasonminigames.bot.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TreasureBrainTest {
    @Test public void waitsForTheBoardToSettleThenTaps() {
        Frame f = TestImages.load("start.jpg");
        TreasureBrain b = new TreasureBrain(new Planner.Settings());
        b.reset(0);
        assertEquals(TreasureBrain.Kind.WAIT, b.look(f, null, 0).kind);
        assertEquals(TreasureBrain.Kind.WAIT, b.look(f, null, 350).kind);
        TreasureBrain.Decision d = b.look(f, null, 700);
        assertEquals(TreasureBrain.Kind.READY, d.kind);
        TreasureBrain.Decision p = b.plan(d.seen, 50, 0);
        assertEquals(TreasureBrain.Kind.TAP, p.kind);
        assertEquals(17, p.move.chain.size());
        assertEquals(50, b.movesLeft());
    }

    @Test public void aTapThatChangedNothingIsNotCountedAndIsAvoided() {
        Frame f = TestImages.load("start.jpg");
        TreasureBrain b = new TreasureBrain(new Planner.Settings());
        b.reset(0);
        b.look(f, null, 0); b.look(f, null, 350);
        TreasureBrain.Decision d = b.look(f, null, 700);
        TreasureBrain.Decision p = b.plan(d.seen, -1, -1);
        b.onTapped(p.move.tap.x, p.move.tap.y, 1000);
        assertEquals(49, b.movesLeft());
        // Same picture again: the tap did nothing.
        b.look(f, null, 1500); b.look(f, null, 1850);
        TreasureBrain.Decision d2 = b.look(f, null, 2200);
        assertEquals(TreasureBrain.Kind.READY, d2.kind);
        assertEquals(50, b.movesLeft());
        TreasureBrain.Decision p2 = b.plan(d2.seen, -1, -1);
        assertTrue(Math.hypot(p2.move.tap.x - p.move.tap.x, p2.move.tap.y - p.move.tap.y) > 40);
    }

    @Test public void stopsWhenOutOfMoves() {
        Frame f = TestImages.load("start.jpg");
        TreasureBrain b = new TreasureBrain(new Planner.Settings());
        b.reset(0);
        b.look(f, null, 0); b.look(f, null, 350);
        TreasureBrain.Decision d = b.look(f, null, 700);
        assertEquals(TreasureBrain.Kind.FINISHED, b.plan(d.seen, 0, 412).kind);
        assertEquals(412, b.score());
    }

    @Test public void ignoresMisreadMoveCounters() {
        TreasureBrain b = new TreasureBrain(new Planner.Settings());
        b.reset(0);
        assertTrue(b.plausibleMoves(41));     // starting mid-game is fine
        assertEquals(41, TreasureBrain.digits("👆 41"));
        assertEquals(50, TreasureBrain.digits("5O"));
        assertEquals(-1, TreasureBrain.digits("COMBO!"));
    }

    @Test public void readsNumbersAboveTheBoard() {
        Box board = new Box(106, 454, 976, 1560);
        Box moves = TreasureBrain.movesBox(board);
        assertTrue(moves.contains(1000, 330));   // the "50" in the recording
        Box score = TreasureBrain.scoreBox(board);
        assertTrue(score.contains(540, 330));    // the score in the red bar
        assertTrue(!score.intersects(moves));
    }
}
