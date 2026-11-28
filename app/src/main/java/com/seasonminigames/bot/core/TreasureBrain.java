package com.seasonminigames.bot.core;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The Treasure Breaker King player, with no Android code so it can be tested on a PC.
 *
 * Each screenshot goes through {@link #look}: find the board, read the moves counter, wait for the
 * gems to stop falling. Then {@link #plan} picks the tap.
 *
 * The moves counter on screen is the boss:
 *  - The counter drops the moment a tap registers. After every tap the bot checks it. If the
 *    board settles and the counter hasn't moved, the tap didn't register: it isn't counted and the
 *    bot taps again.
 *  - A new counter reading is only believed when it fits (one less right after a tap) or when it
 *    reads the same twice in a row, so one bad read can't throw the count off.
 *  - The game is done when the counter shows 0 (auto finish: it keeps going until then, it never
 *    stops on its own count). Only if the counter can't be read at all does it fall back to
 *    counting its own taps, and even then it keeps tapping until taps stop doing anything.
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

    /** A small amount of sparkles is acceptable after this wait. */
    static final long MAX_SETTLE_MS = 7000;
    /** No board for this long while playing: pause and ask for help. */
    static final long LOST_MS = 45_000;
    /** A spot that failed twice is avoided for this many moves. */
    static final int AVOID_FOR = 3;
    /** Counting our own taps (counter unreadable): this many dud taps in a row after the count ran out = game over. */
    static final int DUDS_TO_END = 3;

    public final Planner.Settings settings;
    private final GemDetector detector = new GemDetector();
    private final CounterReader counterReader = new CounterReader();
    private final Settle settle = new Settle();
    private final Planner planner;
    private MoveTracker tracker;
    private Planner.Move trackedTap;
    private int scoreCounter = -1, scoreCandidate = -1, acceptedScore = -1, scoreAttempts;
    private int trackedBefore = -1, trackedMoves = -1;

    /** Moves at the start of a game (Normal mode has 50). Only used if the counter can't be read. */
    public int movesPerGame = 50;

    private int counter = -1, candidate = -1, candidateSeen;
    private int taps, missed, dudsInARow, score = -1;
    private long lastTapAt, noBoardSince;
    private boolean awaiting, lastTapMissed;
    private int awaitFrom = -1;
    private int[] beforeTap;
    private Box beforeBoard;
    private int[] lastTapSpot, lastMissSpot;
    private final List<int[]> avoid = new ArrayList<>();   // {x, y, movesLeftToAvoid}

    public TreasureBrain(Planner.Settings settings) {
        this.settings = settings;
        this.planner = new Planner(settings);
    }

    public void configureTracker(MoveTracker tracker, boolean useLearnedValues) {
        this.tracker = tracker;
        settings.learnedValues = useLearnedValues ? tracker : null;
    }

    public void reset(long now) {
        counter = -1; candidate = -1; candidateSeen = 0;
        taps = 0; missed = 0; dudsInARow = 0; score = -1;
        lastTapAt = 0; noBoardSince = 0;
        awaiting = false; lastTapMissed = false; awaitFrom = -1;
        beforeTap = null; beforeBoard = null; lastTapSpot = null; lastMissSpot = null;
        trackedTap = null;
        resetScoreCheck(-1);
        avoid.clear();
        settle.reset();
    }

    /** Taps the game actually took. */
    public int taps() { return taps; }
    /** Taps that didn't register and were redone. */
    public int missed() { return missed; }
    public int score() { return score; }

    public int finishedScore() {
        if (tracker == null || counter != 0) return score;
        return scoreCounter == 0 ? acceptedScore : -1;
    }
    /** The moves counter as last confirmed on screen, or -1. */
    public int counter() { return counter; }
    /** True if the last tap didn't register (the bot waits a little longer before the retry). */
    public boolean lastTapMissed() { return lastTapMissed; }

    /** Moves left including the next one, or -1 if unknown. */
    public int movesLeft() {
        if (counter >= 0) return counter;
        return movesPerGame > 0 ? Math.max(0, movesPerGame - taps) : -1;
    }

    /** Step 1: look at a screenshot. READY means the board is still and it's time to choose. */
    public Decision look(Frame frame, List<Box> overlay, long now) {
        GemDetector.Result r = detector.detect(frame, overlay);
        if (!r.found()) {
            if (noBoardSince == 0) noBoardSince = now;
            settle.reset();
            if (counter == 0 && now - noBoardSince > 1500) return new Decision(Kind.FINISHED, "Game over", r, null);
            if (taps > 0 && now - noBoardSince > LOST_MS)
                return new Decision(Kind.PAUSE, "Can't see the Treasure Breaker King board", r, null);
            if (taps > 0 && now - noBoardSince > 4000)
                return new Decision(Kind.WAIT, "Board not visible, waiting (" + (now - noBoardSince) / 1000 + "s)", r, null);
            return new Decision(Kind.WAIT, taps == 0
                ? "Open Treasure Breaker King and start a game" : "Waiting for the board", r, null);
        }
        noBoardSince = 0;

        readCounter(frame, r.board);
        if (awaiting && counter >= 0 && awaitFrom >= 0 && counter < awaitFrom) confirmTap();

        boolean still = settle.feed(frame, r.board);
        boolean timeUp = lastTapAt > 0 && now - lastTapAt > MAX_SETTLE_MS;
        boolean sparklesOnly = timeUp && settle.lastDiff() >= 0 && settle.lastDiff() < 3.2;
        if (!still && !sparklesOnly) return new Decision(Kind.WAIT, "Gems falling…", r, null);
        if (counter == 0) return new Decision(Kind.FINISHED, "Out of moves", r, null);
        if (r.gems.size() < 25) return new Decision(Kind.WAIT, "Board filling up…", r, null);

        if (awaiting) {
            if (counter >= 0 && awaitFrom >= 0) {
                // Settled and the counter never moved: the game didn't take the tap.
                tapMissed();
            } else if (beforeTap != null && sameBoard(r.board)
                && Settle.diff(beforeTap, Settle.thumb(frame, r.board)) < 1.2) {
                tapMissed();   // no counter to go by, but nothing on the board changed either
            } else {
                confirmTap();
            }
        }
        beforeTap = Settle.thumb(frame, r.board);
        beforeBoard = r.board;

        if (counter < 0 && movesPerGame > 0 && taps >= movesPerGame && dudsInARow >= DUDS_TO_END)
            return new Decision(Kind.FINISHED, "Out of moves", r, null);
        return new Decision(Kind.READY, lastTapMissed ? "Last tap didn't register, tapping again" : "Board is still", r, null);
    }

    /**
     * Step 2: choose the tap.
     * @param screenScore the score read off the screen, or -1
     */
    public Decision plan(GemDetector.Result seen, int screenScore) {
        if (tracker != null && counter >= 0) {
            if (!verifyScore(screenScore)) return new Decision(Kind.WAIT, "Verifying score…", seen, null);
            screenScore = acceptedScore;
            recordTrackedTap();
        }
        if (screenScore >= 0 && screenScore >= score) score = screenScore;
        if (counter == 0) return new Decision(Kind.FINISHED, "Out of moves", seen, null);
        int left = movesLeft();
        // Our own count says we're done but the game still has the board up: keep going (auto finish),
        // treating every tap as the last one.
        if (left == 0) left = 1;
        List<int[]> spots = new ArrayList<>();
        for (int[] a : avoid) spots.add(new int[] { a[0], a[1] });
        Planner.Move m = planner.choose(seen.gems, seen.gemSize, left, spots, seen.board);
        if (m == null) return new Decision(Kind.WAIT, "No gems found", seen, null);
        return new Decision(Kind.TAP, m.describe(), seen, m);
    }

    private boolean verifyScore(int reading) {
        if (scoreCounter != counter) resetScoreCheck(counter);
        if (acceptedScore >= 0 || scoreAttempts >= 4) return true;
        scoreAttempts++;
        boolean awaitingPoints = trackedTap != null && counter == trackedMoves - 1;
        if (reading >= 0 && reading == scoreCandidate && (!awaitingPoints || reading > trackedBefore)) {
            acceptedScore = reading;
            return true;
        }
        scoreCandidate = reading;
        return scoreAttempts >= 4;
    }

    private void resetScoreCheck(int moves) {
        scoreCounter = moves;
        scoreAttempts = 0;
        scoreCandidate = -1;
        acceptedScore = -1;
    }

    private void recordTrackedTap() {
        Planner.Move move = trackedTap;
        trackedTap = null;
        if (move == null || counter != trackedMoves - 1 || acceptedScore <= trackedBefore) return;
        int created = move.createdBomb == null ? 0 : move.createdBomb == Gem.Color.UNIVERSAL ? 2 : 1;
        tracker.record(acceptedScore - trackedBefore, move.points, move.chain.size(), move.bombsUsed,
            created, trackedMoves);
    }

    /** Call once the tap gesture has been sent. */
    public void onTapped(int x, int y, long now) {
        onTapped(x, y, now, null);
    }

    public void onTapped(int x, int y, long now, Planner.Move move) {
        trackedTap = tracker != null && acceptedScore >= 0 && scoreCounter == counter && counter > 0
            ? move : null;
        trackedBefore = acceptedScore;
        trackedMoves = counter;
        resetScoreCheck(-1);
        awaiting = true;
        awaitFrom = counter;
        lastTapAt = now;
        lastTapSpot = new int[] { x, y };
        settle.reset();
        for (Iterator<int[]> it = avoid.iterator(); it.hasNext(); ) {
            int[] a = it.next();
            if (--a[2] <= 0) it.remove();
        }
    }

    private void confirmTap() {
        awaiting = false;
        lastTapMissed = false;
        dudsInARow = 0;
        taps++;
    }

    private void tapMissed() {
        trackedTap = null;
        awaiting = false;
        lastTapMissed = true;
        missed++;
        dudsInARow++;
        // Same spot failing twice in a row: try a different gem for a few moves.
        if (lastTapSpot != null && lastMissSpot != null
            && Math.hypot(lastTapSpot[0] - lastMissSpot[0], lastTapSpot[1] - lastMissSpot[1]) < 60) {
            avoid.add(new int[] { lastTapSpot[0], lastTapSpot[1], AVOID_FOR });
        }
        lastMissSpot = lastTapSpot;
    }

    /** Only believe a new counter value if it fits what just happened or reads the same twice. */
    void acceptCounterReading(int v) {
        if (v < 0 || v > 99) return;
        if (v == counter) { candidate = -1; candidateSeen = 0; return; }
        boolean fitsTap = awaiting && counter >= 0 && v == counter - 1;
        if (fitsTap) { counter = v; candidate = -1; candidateSeen = 0; return; }
        if (v == candidate) candidateSeen++;
        else { candidate = v; candidateSeen = 1; }
        if (candidateSeen >= 2) {
            counter = v;
            candidate = -1; candidateSeen = 0;
        }
    }

    private void readCounter(Frame frame, Box board) {
        CounterReader.Reading r = counterReader.read(frame, board);
        if (r.ok()) acceptCounterReading(r.value);
    }

    /** Where the score is: the red bar above the board. */
    public static Box scoreBox(Box board) {
        int bw = board.width();
        return new Box(board.left + (int) (bw * 0.15), board.top - (int) (bw * 0.20),
            board.right - (int) (bw * 0.15), board.top - (int) (bw * 0.075));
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
