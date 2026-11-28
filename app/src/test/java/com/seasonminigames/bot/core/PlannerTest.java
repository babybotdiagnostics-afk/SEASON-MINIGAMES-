package com.seasonminigames.bot.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class PlannerTest {
    @Test public void firstMoveOfTheRecordingIsTheSeventeenRedChain() {
        // In the recording Brian tapped the big red group first and the game counted "17 COMBO!".
        GemDetector.Result r = new GemDetector().detect(TestImages.load("start.jpg"), null);
        Planner.Move m = new Planner(new Planner.Settings()).choose(r.gems, r.gemSize, 50, null);
        assertNotNull(m);
        assertEquals(Gem.Color.RED, m.color);
        assertEquals(17, m.chain.size());
        for (Gem g : m.chain) assertEquals(Gem.Color.RED, g.color);
        assertTrue(m.chain.contains(m.tap));
    }

    @Test public void setsOffSeveralBombsTogether() {
        GemDetector.Result r = new GemDetector().detect(TestImages.load("many_bombs.jpg"), null);
        Planner.Move m = new Planner(new Planner.Settings()).choose(r.gems, r.gemSize, 30, null);
        assertTrue(m.bombsUsed >= 2);
        assertTrue(m.points > m.chain.size());
    }

    static Gem g(int x, int y, Gem.Color c) { return new Gem(x, y, c, false); }

    @Test public void linksHopByHopWithinRange() {
        List<Gem> gems = Arrays.asList(
            g(100, 100, Gem.Color.RED), g(280, 100, Gem.Color.RED), g(460, 100, Gem.Color.RED),  // 1.8 apart: linked
            g(700, 100, Gem.Color.RED),                                                            // 2.4 away: not
            g(100, 300, Gem.Color.BLUE));
        List<Gem> chain = Planner.flood(gems, gems.get(0), Gem.Color.RED, 1.85 * 100);
        assertEquals(3, chain.size());
    }

    @Test public void universalBombJoinsAnyColor() {
        List<Gem> gems = new ArrayList<>(Arrays.asList(
            g(100, 100, Gem.Color.GREEN), g(250, 100, Gem.Color.GREEN),
            new Gem(400, 100, Gem.Color.UNIVERSAL, true), g(550, 100, Gem.Color.GREEN)));
        assertEquals(4, Planner.flood(gems, gems.get(0), Gem.Color.GREEN, 185).size());
    }

    @Test public void bombChainReaction() {
        // A red bomb in the chain reaches a blue bomb, which wipes the blue gems around it.
        Gem redBomb = new Gem(300, 100, Gem.Color.RED, true);
        Gem blueBomb = new Gem(500, 100, Gem.Color.BLUE, true);
        List<Gem> gems = Arrays.asList(
            g(100, 100, Gem.Color.RED), g(200, 100, Gem.Color.RED), redBomb, blueBomb,
            g(600, 100, Gem.Color.BLUE), g(600, 200, Gem.Color.BLUE), g(650, 150, Gem.Color.YELLOW));
        Planner p = new Planner(new Planner.Settings());
        List<Gem> chain = Planner.flood(gems, gems.get(0), Gem.Color.RED, 185);
        assertEquals(3, chain.size());
        assertEquals(6, p.blast(gems, chain, 100).size());   // 3 red + blue bomb + 2 blue, not the yellow
    }

    @Test public void holdsALoneBombEarlyButSpendsItAtTheEnd() {
        // Option A: 5 red gems + a red bomb that also catches 3 more reds (9 points, uses 1 bomb).
        // Option B: 8 plain blue gems (8 points + a new Color Bomb).
        List<Gem> gems = new ArrayList<>();
        for (int i = 0; i < 5; i++) gems.add(g(100 + i * 100, 100, Gem.Color.RED));
        gems.add(new Gem(600, 100, Gem.Color.RED, true));
        for (int i = 0; i < 3; i++) gems.add(g(600 + i * 60, 300, Gem.Color.RED));
        for (int i = 0; i < 8; i++) gems.add(g(100 + i * 100, 900, Gem.Color.BLUE));
        Planner p = new Planner(new Planner.Settings());
        assertEquals(Gem.Color.BLUE, p.choose(gems, 100, 30, null).color);
        Planner.Settings greedy = new Planner.Settings();
        greedy.saveBombs = false;
        // Greedy: 9 red points + bomb bonus beats 8 blue + bomb bonus.
        assertEquals(Gem.Color.RED, new Planner(greedy).choose(gems, 100, 30, null).color);
        // Last move: only points now count.
        assertEquals(Gem.Color.RED, p.choose(gems, 100, 1, null).color);
    }

    @Test public void skipsSpotsThatDidNothing() {
        GemDetector.Result r = new GemDetector().detect(TestImages.load("start.jpg"), null);
        Planner p = new Planner(new Planner.Settings());
        Planner.Move first = p.choose(r.gems, r.gemSize, 50, null);
        List<int[]> avoid = new ArrayList<>();
        avoid.add(new int[] { first.tap.x, first.tap.y });
        Planner.Move again = p.choose(r.gems, r.gemSize, 50, avoid);
        assertTrue(again.tap != first.tap);
    }

    @Test public void lookaheadBreaksAnImmediateTieByTheNextTurn() {
        GemDetector.Result board = new GemDetector().detect(TestImages.load("after_first_tap.jpg"), null);
        Planner.Settings settings = new Planner.Settings();
        Planner.Strategy.LOOKAHEAD.apply(settings);
        Planner planner = new Planner(settings);
        Planner.Move withOneMove = planner.choose(board.gems, board.gemSize, 1, null, board.board);
        Planner.Move withTwoMoves = planner.choose(board.gems, board.gemSize, 2, null, board.board);
        assertEquals(Gem.Color.BLUE, withOneMove.color);
        assertEquals(Gem.Color.YELLOW, withTwoMoves.color);
        assertEquals(withOneMove.points, withTwoMoves.points);
    }

    @Test public void createsAUniversalBombAtExactlyTwentyThreeGems() {
        List<Gem> gems = new ArrayList<>();
        for (int i = 0; i < 23; i++) gems.add(g(100 + i % 6 * 100, 100 + i / 6 * 100, Gem.Color.RED));
        Planner.Move move = new Planner(new Planner.Settings()).choose(gems, 100, 2, null);
        assertEquals(23, move.points);
        assertEquals(Gem.Color.UNIVERSAL, move.createdBomb);
    }

    @Test public void canTapAnIsolatedUniversalBomb() {
        Gem universal = new Gem(200, 200, Gem.Color.UNIVERSAL, true);
        Gem inBlast = g(450, 200, Gem.Color.BLUE);
        Planner.Move move = new Planner(new Planner.Settings()).choose(List.of(universal, inBlast), 100, 1, null);
        assertEquals(universal, move.tap);
        assertEquals(2, move.points);
    }
}
