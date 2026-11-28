package com.seasonminigames.bot.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class GemDetectorTest {
    static int count(List<Gem> gems, Gem.Color c, boolean bomb) {
        int n = 0;
        for (Gem g : gems) if (g.color == c && g.bomb == bomb) n++;
        return n;
    }

    @Test public void findsTheBoardAndEveryGemAtTheStart() {
        GemDetector.Result r = new GemDetector().detect(TestImages.load("start.jpg"), null);
        assertTrue(r.found());
        assertEquals(106, r.board.left, 6);
        assertEquals(454, r.board.top, 6);
        assertEquals(976, r.board.right, 6);
        assertEquals(1560, r.board.bottom, 8);
        assertEquals(70, r.gems.size());
        assertEquals(23, count(r.gems, Gem.Color.RED, false));
        assertEquals(12, count(r.gems, Gem.Color.BLUE, false));
        assertEquals(15, count(r.gems, Gem.Color.GREEN, false));
        assertEquals(11, count(r.gems, Gem.Color.YELLOW, false));
        assertEquals(9, count(r.gems, Gem.Color.PURPLE, false));
    }

    @Test public void spotsColorBombsAndIgnoresComboText() {
        // "6 COMBO!" is written in yellow across the top of this board; it must not count as gems.
        GemDetector.Result r = new GemDetector().detect(TestImages.load("bombs.jpg"), null);
        assertEquals(70, r.gems.size());
        assertEquals(1, count(r.gems, Gem.Color.RED, true));
        assertEquals(1, count(r.gems, Gem.Color.BLUE, true));
        assertEquals(1, count(r.gems, Gem.Color.YELLOW, true));
        for (Gem g : r.gems) assertTrue("gem in the COMBO text area: " + g, g.y > 454 + 150);
    }

    @Test public void skipsGemsUnderTheFloatingWindow() {
        Frame f = TestImages.load("start.jpg");
        int all = new GemDetector().detect(f, null).gems.size();
        int some = new GemDetector().detect(f, Collections.singletonList(new Box(0, 1300, 600, 1700))).gems.size();
        assertTrue(some < all - 8);
    }

    @Test public void noBoardOnAnEmptyScreen() {
        int[] px = new int[1080 * 2340];
        java.util.Arrays.fill(px, 0xFF000000);
        assertFalse(new GemDetector().detect(new Frame(1080, 2340, px), null).found());
    }
}
