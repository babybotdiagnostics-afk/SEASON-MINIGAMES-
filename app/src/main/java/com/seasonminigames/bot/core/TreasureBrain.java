package com.seasonminigames.bot.core;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The Treasure Breaker King player, with no Android code so it can be tested on a PC.
 *
 * Each screenshot goes through {@link #look}: find the board, wait for the gems to stop falling,
 * then (after the phone reads the moves counter) {@link #plan} picks the tap.
 * It keeps count of moves, notices a tap that did nothing (and avoids that spot for a while),
 * and knows when the game is over.
 */
public final class TreasureBrain {
    public enum Kind { WAIT, READY, TAP, FINISHED, PAUSE }

    public static final class Decision {
        public final Kind kind;
        public final String reason;
        public final GemDetector.Result seen;
        public final Planner.Move move;

        Decision(Kind kind, String reason, GemDetector.Result seen, Planner.Move move) {
            this.kind = kind; this.reason = reason; this.seen = seen; this.move = move;
        }
    }

    /** Gems falling for longer than this: look anyway (sparkles can keep the board "moving"). */
    static final long MAX_SETTLE_MS = 7000;
    /** No board for this long while playing: pause and ask for help. */
    static final long LOST_MS = 15_000;
    /** A tap whose spot did nothing is avoided for this many moves. */
    static final int AVOID_FOR = 3;

    public final Planner.Settings settings;
    private final GemDetector detector = new GemDetector();
    private final Settle settle = new Settle();
    private final Planner planner;

    /** Moves at the start of a game (Normal mode has 50). */
    public int movesPerGame = 50;

    private int taps, lastScreenMoves = -1, score = -1;
    private long lastTapAt, noBoardSince, startedAt;
    private boolean awaitingResult, outOfMoves;
    private int[] beforeTap;
    private Box beforeBoard;
    private int[] lastTapSpot;
    private final List<int[]> avoid = new ArrayList<>();   // {x, y, movesLeftToAvoid}

    public TreasureBrain(Planner.Settings settings) {
        this.settings = settings;
        this.planner = new Planner(settings);
    }

    public void reset(long now) {
        taps = 0; lastScreenMoves = -1; score = -1;
        lastTapAt = 0; noBoardSince = 0; startedAt = now;
        awaitingResult = false; outOfMoves = false;
        beforeTap = null; beforeBoard = null; lastTapSpot = null;
        avoid.clear();
        settle.reset();
    }

    public int taps() { return taps; }
    public int score() { return score; }

    /** Moves left including the next one, or -1 if unknown. */
    public int movesLeft() {
        if (lastScreenMoves >= 0) return lastScreenMoves;
        return movesPerGame > 0 ? Math.max(0, movesPerGame - taps) : -1;
    }

    /** Step 1: look at a screenshot. READY means the board is still and it's time to choose. */
    public Decision look(Frame frame, List<Box> overlay, long now) {
        GemDetector.Result r = detector.detect(frame, overlay);
        if (!r.found()) {
            if (noBoardSince == 0) noBoardSince = now;
            settle.reset();
            if (outOfMoves && now - noBoardSince > 1500) return new Decision(Kind.FINISHED, "Game over", r, null);
            if (taps > 0 && now - noBoardSince > LOST_MS)
                return new Decision(Kind.PAUSE, "Can't see the Treasure Breaker King board", r, null);
            return new Decision(Kind.WAIT, taps == 0
                ? "Open Treasure Breaker King and start a game" : "Waiting for the board", r, null);
        }
        noBoardSince = 0;
        boolean still = settle.feed(frame, r.board);
        boolean timeUp = lastTapAt > 0 && now - lastTapAt > MAX_SETTLE_MS;
        if (!still && !timeUp) return new Decision(Kind.WAIT, "Gems falling…", r, null);
        if (r.gems.size() < 25 && !timeUp) return new Decision(Kind.WAIT, "Board filling up…", r, null);

        if (awaitingResult) {
            awaitingResult = false;
            if (beforeTap != null && sameBoard(r.board) &&
                Settle.diff(beforeTap, Settle.thumb(frame, r.board)) < 1.2) {
                // Nothing happened: the tap didn't count. Don't count it and avoid that spot.
                taps = Math.max(0, taps - 1);
                if (lastScreenMoves >= 0) lastScreenMoves++;
                outOfMoves = false;
                if (lastTapSpot != null) avoid.add(new int[] { lastTapSpot[0], lastTapSpot[1], AVOID_FOR });
            }
        }
        beforeTap = Settle.thumb(frame, r.board);
        beforeBoard = r.board;
        if (outOfMoves) return new Decision(Kind.FINISHED, "Out of moves", r, null);
        return new Decision(Kind.READY, "Board is still", r, null);
    }

    /**
     * Step 2: choose the tap.
     * @param screenMoves the moves counter read off the screen, or -1 if it couldn't be read
     * @param screenScore the score read off the screen, or -1
     */
    public Decision plan(GemDetector.Result seen, int screenMoves, int screenScore) {
        if (screenScore >= 0 && screenScore >= score) score = screenScore;
        if (screenMoves >= 0 && plausibleMoves(screenMoves)) lastScreenMoves = screenMoves;
        int left = movesLeft();
        if (left == 0) {
            outOfMoves = true;
            return new Decision(Kind.FINISHED, "Out of moves", seen, null);
        }
        List<int[]> spots = new ArrayList<>();
        for (int[] a : avoid) spots.add(new int[] { a[0], a[1] });
        Planner.Move m = planner.choose(seen.gems, seen.gemSize, left, spots);
        if (m == null) return new Decision(Kind.WAIT, "No gems found", seen, null);
        return new Decision(Kind.TAP, m.describe(), seen, m);
    }

    /** Call once the tap has really been made. */
    public void onTapped(int x, int y, long now) {
        taps++;
        if (lastScreenMoves > 0) lastScreenMoves--;
        if (movesLeft() == 0) outOfMoves = true;
        lastTapAt = now;
        lastTapSpot = new int[] { x, y };
        awaitingResult = true;
        settle.reset();
        for (Iterator<int[]> it = avoid.iterator(); it.hasNext(); ) {
            int[] a = it.next();
            if (--a[2] <= 0) it.remove();
        }
    }

    /** Where the moves counter is: top right, above the board. */
    public static Box movesBox(Box board) {
        int bw = board.width();
        return new Box(board.left + (int) (bw * 0.93), board.top - (int) (bw * 0.20),
            board.right + (int) (bw * 0.12), board.top - (int) (bw * 0.075));
    }

    /** Where the score is: the red bar above the board. */
    public static Box scoreBox(Box board) {
        int bw = board.width();
        return new Box(board.left + (int) (bw * 0.15), board.top - (int) (bw * 0.20),
            board.right - (int) (bw * 0.15), board.top - (int) (bw * 0.075));
    }

    /** Read numbers are only trusted if they fit what we know (counter only goes down, slowly). */
    boolean plausibleMoves(int v) {
        if (v < 0 || v > 99) return false;
        if (lastScreenMoves < 0) return taps == 0 || Math.abs(v - Math.max(0, movesPerGame - taps)) <= 5 || movesPerGame <= 0;
        return v <= lastScreenMoves && v >= lastScreenMoves - 2;
    }

    private boolean sameBoard(Box b) {
        return beforeBoard != null && Math.abs(beforeBoard.left - b.left) <= 4 && Math.abs(beforeBoard.top - b.top) <= 4
            && Math.abs(beforeBoard.width() - b.width()) <= 6;
    }

    /** Pull the digits out of text read off the screen; -1 if there are none. */
    public static int digits(String s) {
        if (s == null) return -1;
        boolean anyDigit = false;
        for (char c : s.toCharArray()) if (c >= '0' && c <= '9') anyDigit = true;
        if (!anyDigit) return -1;   // letters that look like digits only count next to real digits
        StringBuilder d = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c >= '0' && c <= '9') d.append(c);
            else if (c == 'O' || c == 'o') d.append('0');
            else if (c == 'l' || c == 'I' || c == '|') d.append('1');
        }
        if (d.length() == 0 || d.length() > 6) return -1;
        return Integer.parseInt(d.toString());
    }
}
