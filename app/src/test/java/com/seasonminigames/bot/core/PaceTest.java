package com.seasonminigames.bot.core;

import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.Test;

public class PaceTest {
    @Test public void waitsVaryLikeAPerson() {
        Pace p = new Pace(new Random(3));
        List<Long> v = new ArrayList<>();
        long t = 0;
        for (int i = 0; i < 2000; i++) { t += 3000; v.add(p.thinkMs(t, 10)); }
        Collections.sort(v);
        long median = v.get(v.size() / 2), p95 = v.get((int) (v.size() * 0.95)), min = v.get(0);
        assertTrue("median " + median, median > 350 && median < 900);
        assertTrue("some long looks " + p95, p95 > 1200);
        assertTrue("never instant " + min, min >= 160);
        assertTrue("all different", new HashSet<>(v).size() > 500);
    }

    @Test public void autoFinishIsQuickerWithoutBreaks() {
        Pace p = new Pace(new Random(4));
        p.fast = true;
        long t = 0, max = 0, sum = 0;
        for (int i = 0; i < 1000; i++) { t += 2000; long v = p.thinkMs(t, 30); max = Math.max(max, v); sum += v; }
        assertTrue("max " + max, max <= 1500);
        assertTrue("mean " + sum / 1000, sum / 1000 < 450);
    }

    @Test public void pressAndSpotChangeEveryTap() {
        Pace p = new Pace(new Random(5));
        Set<Long> press = new HashSet<>();
        Set<String> spots = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            long ms = p.pressMs();
            assertTrue(ms >= 45 && ms <= 170);
            press.add(ms);
            int[] at = p.near(500, 800, 100);
            assertTrue(Math.hypot(at[0] - 500, at[1] - 800) <= 21);
            spots.add(at[0] + "," + at[1]);
        }
        assertTrue(press.size() > 40);
        assertTrue(spots.size() > 150);
    }
}
