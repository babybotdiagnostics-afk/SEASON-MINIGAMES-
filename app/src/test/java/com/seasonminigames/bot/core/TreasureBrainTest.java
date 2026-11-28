package com.seasonminigames.bot.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TreasureBrainTest {
    static TreasureBrain.Decision settle(TreasureBrain b, Frame f, long t) {
        b.look(f, null, t);
        b.look(f, null, t + 350);
        return b.look(f, null, t + 700);
    }

    @Test public void waitsForTheBoardToSettleThenTaps() {
        Frame f = TestImages.load("start.jpg");
        TreasureBrain b = new TreasureBrain(new Planner.Settings());
        b.reset(0);
        assertEquals(TreasureBrain.Kind.WAIT, b.look(f, null, 0).kind);
        assertEquals(TreasureBrain.Kind.WAIT, b.look(f, null, 350).kind);
        TreasureBrain.Decision d = b.look(f, null, 700);
        assertEquals(TreasureBrain.Kind.READY, d.kind);
        assertEquals(50, b.counter());
        TreasureBrain.Decision p = b.plan(d.seen, -1);
        assertEquals(TreasureBrain.Kind.TAP, p.kind);
        assertEquals(17, p.move.chain.size());
        assertEquals(50, b.movesLeft());
    }

    @Test public void aTapIsOnlyCountedWhenTheCounterDrops() {
        Frame before = TestImages.load("start.jpg"), after = TestImages.load("after_first_tap.jpg");
        TreasureBrain b = new TreasureBrain(new Planner.Settings());
        b.reset(0);
        TreasureBrain.Decision d = settle(b, before, 0);
        TreasureBrain.Decision p = b.plan(d.seen, -1);
        b.onTapped(p.move.tap.x, p.move.tap.y, 1000);
        assertEquals(0, b.taps());                       // not yet: waiting for the counter
        TreasureBrain.Decision d2 = settle(b, after, 1500);
        assertEquals(TreasureBrain.Kind.READY, d2.kind);
        assertEquals(49, b.counter());
        assertEquals(1, b.taps());
        assertEquals(0, b.missed());
        assertFalse(b.lastTapMissed());
    }

    @Test public void aTapThatDidntRegisterIsRedone() {
        Frame f = TestImages.load("start.jpg");
        TreasureBrain b = new TreasureBrain(new Planner.Settings());
        b.reset(0);
        TreasureBrain.Decision d = settle(b, f, 0);
        TreasureBrain.Decision p = b.plan(d.seen, -1);
        b.onTapped(p.move.tap.x, p.move.tap.y, 1000);
        // Board settles, counter still says 50: the game didn't take the tap.
        TreasureBrain.Decision d2 = settle(b, f, 1500);
        assertEquals(TreasureBrain.Kind.READY, d2.kind);
        assertTrue(b.lastTapMissed());
        assertEquals(0, b.taps());
        assertEquals(1, b.missed());
        assertEquals(50, b.movesLeft());
        assertEquals(TreasureBrain.Kind.TAP, b.plan(d2.seen, -1).kind);   // and it goes again
        // Second miss on the same spot: it tries a different gem.
        b.onTapped(p.move.tap.x, p.move.tap.y, 3000);
        TreasureBrain.Decision d3 = settle(b, f, 3500);
        TreasureBrain.Decision p3 = b.plan(d3.seen, -1);
        assertTrue(Math.hypot(p3.move.tap.x - p.move.tap.x, p3.move.tap.y - p.move.tap.y) > 40);
    }

    @Test public void oneBadReadingDoesntThrowTheCountOff() {
        TreasureBrain b = new TreasureBrain(new Planner.Settings());
        b.reset(0);
        b.acceptCounterReading(40);
        assertEquals(-1, b.counter());   // needs to see it twice first
        b.acceptCounterReading(40);
        assertEquals(40, b.counter());
        b.acceptCounterReading(18);      // a one-off misread
        b.acceptCounterReading(40);
        assertEquals(40, b.counter());
        b.acceptCounterReading(39);      // a real change shows up twice in a row
        b.acceptCounterReading(39);
        assertEquals(39, b.counter());
    }

    @Test public void keepsPlayingPastItsOwnCountUntilTheCounterSaysZero() {
        // Backup count says the game is over, but the counter on screen still shows moves: keep going.
        Frame f = TestImages.load("start.jpg");
        TreasureBrain b = new TreasureBrain(new Planner.Settings());
        b.movesPerGame = 1;
        b.reset(0);
        TreasureBrain.Decision d = settle(b, f, 0);
        assertEquals(TreasureBrain.Kind.READY, d.kind);
        assertEquals(TreasureBrain.Kind.TAP, b.plan(d.seen, -1).kind);
    }

    @Test public void finishesWhenTheCounterShowsZero() {
        TreasureBrain b = new TreasureBrain(new Planner.Settings());
        b.reset(0);
        b.acceptCounterReading(0);
        b.acceptCounterReading(0);
        GemDetector.Result seen = new GemDetector().detect(TestImages.load("start.jpg"), null);
        assertEquals(TreasureBrain.Kind.FINISHED, b.plan(seen, 412).kind);
        assertEquals(412, b.score());
    }

    @Test public void learnsOnceFromMatchingScoresAfterAConfirmedTap() {
        Frame before = TestImages.load("start.jpg"), after = TestImages.load("after_first_tap.jpg");
        TreasureBrain brain = new TreasureBrain(new Planner.Settings());
        MoveTracker tracker = new MoveTracker("");
        brain.configureTracker(tracker, false);
        brain.reset(0);
        TreasureBrain.Decision start = settle(brain, before, 0);
        assertEquals(TreasureBrain.Kind.WAIT, brain.plan(start.seen, 0).kind);
        TreasureBrain.Decision move = brain.plan(start.seen, 0);
        assertEquals(TreasureBrain.Kind.TAP, move.kind);
        brain.onTapped(move.move.tap.x, move.move.tap.y, 1000, move.move);
        TreasureBrain.Decision settled = settle(brain, after, 1500);
        assertEquals(49, brain.counter());
        assertEquals(TreasureBrain.Kind.WAIT, brain.plan(settled.seen, 17).kind);
        assertEquals(TreasureBrain.Kind.WAIT, brain.plan(settled.seen, 91).kind);
        assertEquals(TreasureBrain.Kind.WAIT, brain.plan(settled.seen, 17).kind);
        assertEquals(0, tracker.size());
        assertEquals(TreasureBrain.Kind.TAP, brain.plan(settled.seen, 17).kind);
        assertEquals(1, tracker.size());
        assertEquals(17.0, tracker.averageActual(), 0);
        brain.plan(settled.seen, 17);
        assertEquals(1, tracker.size());
    }

    @Test public void scoreDigits() {
        assertEquals(299, TreasureBrain.digits("299"));
        assertEquals(50, TreasureBrain.digits("5O"));
        assertEquals(-1, TreasureBrain.digits("COMBO!"));
    }
}
