package com.seasonminigames.bot.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Picks which gem to tap.
 *
 * Game rules as seen in the recordings and the in-game Tips:
 *  - Tapping a gem links every gem of that color that is close enough, hop by hop, and wipes them
 *    all out. One point per gem wiped out (the COMBO number).
 *  - "Close enough" is about 1.85 gem widths center to center (matches the recording: the first
 *    tap linked exactly 17 reds, then 8 blues, then 6 yellows).
 *  - Wiping out 6 or more in one tap leaves a Color Bomb, more than 23 leaves a Universal Bomb.
 *  - A Color Bomb links like a gem of its color; when it goes off it also wipes out gems of its
 *    color within its range and sets off any other bomb in range (chain reactions).
 *  - A Universal Bomb links with any color.
 *
 * Every possible tap is scored by the points it should make now, plus a bonus for leaving a new
 * bomb behind, minus a small cost for spending a lone bomb early (bombs are worth more when several
 * go off together). On the last moves only the points right now count.
 */
public final class Planner {

    public static final class Settings {
        /** Link distance, in gem widths, center to center. */
        public double linkRange = 1.85;
        /** Color Bomb blast radius, in gem widths. */
        public double bombRange = 2.4;
        /** Universal Bomb blast radius (all colors), in gem widths. */
        public double universalRange = 3.0;
        /** Smallest chain the bot will tap (unless nothing bigger exists). */
        public int minChain = 3;
        /** Hold on to single bombs until they can set each other off or the game is ending. */
        public boolean saveBombs = true;
        /** Expected extra points from a Color Bomb used later. */
        public double colorBombValue = 6;
        /** Expected extra points from a Universal Bomb used later. */
        public double universalBombValue = 22;
        /** Cost of spending one bomb on its own while moves remain. */
        public double holdValue = 4;
        /** Chains this long make a Color Bomb / Universal Bomb. */
        public int colorBombAt = 6, universalBombAt = 24;
    }

    /** The chosen tap. */
    public static final class Move {
        public final Gem tap;
        public final Gem.Color color;
        public final List<Gem> chain;
        public final int points;
        public final int bombsUsed;
        public final double value;

        Move(Gem tap, Gem.Color color, List<Gem> chain, int points, int bombsUsed, double value) {
            this.tap = tap; this.color = color; this.chain = chain;
            this.points = points; this.bombsUsed = bombsUsed; this.value = value;
        }

        public String describe() {
            String c = color.name().charAt(0) + color.name().substring(1).toLowerCase();
            StringBuilder s = new StringBuilder(c).append(" chain of ").append(chain.size());
            if (bombsUsed > 0) s.append(", ").append(bombsUsed).append(bombsUsed == 1 ? " bomb" : " bombs");
            s.append(" \u2192 ~").append(points).append(" pts");
            if (points >= 24) s.append(" + Universal Bomb");
            else if (points >= 6) s.append(" + Color Bomb");
            return s.toString();
        }
    }

    private final Settings set;

    public Planner(Settings settings) { this.set = settings; }

    /**
     * @param movesLeft moves left in this game, including this one; 0 or less if unknown
     * @param avoid taps that did nothing last time (skip gems within half a gem of these)
     * @return the best tap, or null if there are no gems
     */
    public Move choose(List<Gem> gems, double gemSize, int movesLeft, List<int[]> avoid) {
        List<Move> all = candidates(gems, gemSize, movesLeft, avoid);
        Move best = null;
        for (Move m : all) {
            boolean ok = m.chain.size() >= set.minChain || m.bombsUsed > 0;
            boolean bestOk = best != null && (best.chain.size() >= set.minChain || best.bombsUsed > 0);
            if (best == null || (ok && !bestOk) || (ok == bestOk && better(m, best))) best = m;
        }
        return best;
    }

    private static boolean better(Move a, Move b) {
        if (a.value != b.value) return a.value > b.value;
        if (a.points != b.points) return a.points > b.points;
        return a.tap.y > b.tap.y;   // lower on the board shakes more gems loose
    }

    /** Every distinct chain on the board with its score. */
    public List<Move> candidates(List<Gem> gems, double gemSize, int movesLeft, List<int[]> avoid) {
        List<Move> out = new ArrayList<>();
        double link = set.linkRange * gemSize;
        int bombsOnBoard = 0;
        for (Gem g : gems) if (g.bomb) bombsOnBoard++;
        boolean known = movesLeft > 0;
        boolean last = known && movesLeft <= 1;
        // Near the end, spend bombs freely: there won't be time to line them up.
        boolean endgame = !known ? false : movesLeft <= Math.max(3, bombsOnBoard + 1);

        for (Gem.Color c : Gem.Color.PLAIN) {
            Set<Gem> seen = new HashSet<>();
            for (Gem start : gems) {
                if (start.color != c || seen.contains(start)) continue;
                List<Gem> chain = flood(gems, start, c, link);
                seen.addAll(chain);
                Gem tap = pickTap(chain, c, gemSize, avoid);
                if (tap == null) continue;

                Set<Gem> wiped = blast(gems, chain, gemSize);
                int bombsUsed = 0;
                for (Gem g : wiped) if (g.bomb) bombsUsed++;
                int n = wiped.size();
                double v = n;
                if (!last) {
                    if (n >= set.universalBombAt) v += set.universalBombValue;
                    else if (n >= set.colorBombAt) v += set.colorBombValue;
                }
                if (set.saveBombs && !endgame && bombsUsed == 1) v -= set.holdValue;
                out.add(new Move(tap, c, chain, wiped.size(), bombsUsed, v));
            }
        }
        return out;
    }

    /** All gems linked to start: same color (or the Universal Bomb), hop by hop. */
    static List<Gem> flood(List<Gem> gems, Gem start, Gem.Color c, double link) {
        List<Gem> chain = new ArrayList<>();
        Set<Gem> in = new HashSet<>();
        ArrayDeque<Gem> q = new ArrayDeque<>();
        q.add(start); in.add(start);
        while (!q.isEmpty()) {
            Gem g = q.poll();
            chain.add(g);
            for (Gem o : gems) {
                if (in.contains(o) || (o.color != c && !o.universal())) continue;
                if (g.dist(o) <= link) { in.add(o); q.add(o); }
            }
        }
        return chain;
    }

    /** Everything a chain wipes out once its bombs (and the bombs they reach) go off. */
    Set<Gem> blast(List<Gem> gems, List<Gem> chain, double gemSize) {
        Set<Gem> gone = new HashSet<>(chain);
        ArrayDeque<Gem> fuses = new ArrayDeque<>();
        for (Gem g : chain) if (g.bomb) fuses.add(g);
        Set<Gem> fired = new HashSet<>();
        while (!fuses.isEmpty()) {
            Gem b = fuses.poll();
            if (!fired.add(b)) continue;
            double r = (b.universal() ? set.universalRange : set.bombRange) * gemSize;
            for (Gem o : gems) {
                if (b.dist(o) > r) continue;
                if (o.bomb) { gone.add(o); if (!fired.contains(o)) fuses.add(o); }
                else if (b.universal() || o.color == b.color) gone.add(o);
            }
        }
        return gone;
    }

    /** Tap a plain gem of the chain's color near the middle of the chain (a safe, unambiguous spot). */
    static Gem pickTap(List<Gem> chain, Gem.Color c, double gemSize, List<int[]> avoid) {
        double cx = 0, cy = 0;
        for (Gem g : chain) { cx += g.x; cy += g.y; }
        cx /= chain.size(); cy /= chain.size();
        Gem best = null;
        double bestScore = Double.MAX_VALUE;
        for (Gem g : chain) {
            if (g.universal()) continue;
            if (blocked(g, gemSize, avoid)) continue;
            double d = Math.hypot(g.x - cx, g.y - cy) + (g.bomb ? gemSize * 50 : 0);
            if (d < bestScore) { bestScore = d; best = g; }
        }
        return best;
    }

    private static boolean blocked(Gem g, double gemSize, List<int[]> avoid) {
        if (avoid == null) return false;
        for (int[] a : avoid) if (Math.hypot(g.x - a[0], g.y - a[1]) < gemSize * 0.5) return true;
        return false;
    }
}
