package com.seasonminigames.bot;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.HardwareBuffer;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.seasonminigames.bot.core.Box;
import com.seasonminigames.bot.core.Frame;
import com.seasonminigames.bot.core.GemDetector;
import com.seasonminigames.bot.core.MoveTracker;
import com.seasonminigames.bot.core.Pace;
import com.seasonminigames.bot.core.Planner;
import com.seasonminigames.bot.core.TreasureBrain;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Plays Treasure Breaker King: screenshot → wait for the gems to settle → read the moves counter →
 * ask the TreasureBrain which gem to tap → tap it. All decisions live in core/ so they can be
 * tested away from the phone.
 */
public final class MinigameService extends AccessibilityService {
    public enum Mode { STOPPED, WATCH, STEP, AUTO, FINISH, PAUSED }

    static final String PREFS = "treasure_breaker_king";
    static final String USE_LEARNED_VALUES = "use_learned_values";

    public static volatile MinigameService instance;

    private volatile Mode mode = Mode.STOPPED;
    private volatile String status = "Ready";
    private volatile boolean busy, tapPending;
    private volatile long lastGestureAt, lastShotAt, lastSavedAt;
    private volatile String lastWindowPackage = "";
    private volatile String lastMove = "";
    private volatile int movesLeftShown = -1, lastPoints;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Planner.Settings settings = new Planner.Settings();
    private Planner.Strategy strategy = Planner.Strategy.LOOKAHEAD;
    private MoveTracker tracker = new MoveTracker("");
    private long savedTrackerRevision;
    private boolean useLearnedValues;
    private final TreasureBrain brain = new TreasureBrain(settings);   // only touched on the worker thread
    private final Pace pace = new Pace(new Random());                   // only touched on the main thread
    private TextRecognizer recognizer;
    private int[] pixels;

    private WindowManager windows;
    private View panel;
    private TextView panelStatus, floatHandle;
    private LinearLayout expandedControls;

    private final Runnable cycle = new Runnable() {
        @Override public void run() {
            Mode m = mode;
            boolean active = m == Mode.WATCH || m == Mode.STEP || m == Mode.AUTO || m == Mode.FINISH;
            long now = SystemClock.elapsedRealtime();
            // Android allows about three screenshots a second.
            if (active && !busy && !tapPending && now - lastGestureAt > 450 && now - lastShotAt > 340) inspect();
            main.postDelayed(this, 100);
        }
    };

    // ------------------------------------------------------------------ lifecycle

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null) return;
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        String pkg = event.getPackageName().toString();
        if (!pkg.equals(getPackageName())) lastWindowPackage = pkg;
    }

    @Override public void onInterrupt() { }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        createOverlay();
        main.post(cycle);
        setStatus("Ready. Open Treasure Breaker King, start a game, then tap START.");
    }

    @Override public void onDestroy() {
        mode = Mode.STOPPED;
        main.removeCallbacksAndMessages(null);
        if (panel != null && windows != null) {
            try { windows.removeView(panel); } catch (IllegalArgumentException ignored) { }
        }
        if (recognizer != null) recognizer.close();
        worker.shutdownNow();
        instance = null;
        super.onDestroy();
    }

    // ------------------------------------------------------------------ public controls

    public String getStatus() { return status; }
    public Mode getMode() { return mode; }

    public void setMode(Mode next) {
        Mode before = mode;
        mode = next;
        pace.fast = next == Mode.FINISH;
        if (next == Mode.AUTO || next == Mode.STEP || next == Mode.WATCH || next == Mode.FINISH) {
            if (before == Mode.STOPPED) {
                SharedPreferences p = prefs();
                final int moves = p.getInt("moves_per_game", 50);
                final Planner.Strategy selected = selectedStrategy(p);
                final boolean useLearned = p.getBoolean(USE_LEARNED_VALUES, false);
                worker.execute(() -> {
                    strategy = selected;
                    strategy.apply(settings);
                    tracker = new MoveTracker(p.getString(trackerKey(strategy), ""));
                    savedTrackerRevision = tracker.revision();
                    useLearnedValues = useLearned;
                    brain.configureTracker(tracker, useLearnedValues);
                    brain.movesPerGame = moves;
                    brain.reset(SystemClock.elapsedRealtime());
                });
                lastMove = "";
                movesLeftShown = -1;
            }
            collapseControls();
        }
        if (next == Mode.STOPPED) collapseControls();
        switch (next) {
            case AUTO: setStatus("Running until every move is used"); break;
            case FINISH: setStatus("Auto finish: playing out every move left, quicker"); break;
            case WATCH: setStatus("Watching only, no taps"); break;
            case STEP: setStatus("Will do one tap"); break;
            case PAUSED: setStatus("Paused"); break;
            default: setStatus("Stopped"); break;
        }
    }

    public void hideControls() {
        setMode(Mode.STOPPED); // never run without a visible stop button
        if (panel != null) panel.setVisibility(View.GONE);
    }

    /** Show the floating window; expanded = with all the buttons open. */
    public void showControls(boolean expanded) {
        main.post(() -> {
            if (panel != null) panel.setVisibility(View.VISIBLE);
            if (expanded) expandControls(); else collapseControls();
        });
    }

    SharedPreferences prefs() { return getSharedPreferences(PREFS, MODE_PRIVATE); }

    static Planner.Strategy selectedStrategy(SharedPreferences prefs) {
        return Planner.Strategy.fromPreference(prefs.getString("strategy", ""));
    }

    static String bestKey(Planner.Strategy strategy, boolean learned) {
        return (learned ? "learned_best_" : "best_") + strategy.name();
    }

    static String trackerKey(Planner.Strategy strategy) { return "move_samples_" + strategy.name(); }

    private TreasureBrain.Decision plan(GemDetector.Result seen, int score) {
        TreasureBrain.Decision decision = brain.plan(seen, score);
        if (tracker.revision() != savedTrackerRevision) {
            prefs().edit().putString(trackerKey(strategy), tracker.encode()).apply();
            savedTrackerRevision = tracker.revision();
        }
        return decision;
    }

    private void openSettings() {
        Intent i = new Intent(this, MainActivity.class)
            .putExtra(MainActivity.EXTRA_FROM_PANEL, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(i);
    }

    // ------------------------------------------------------------------ the loop

    private static boolean isGame(String pkg) {
        return pkg != null && (pkg.contains("yottagames") || pkg.toLowerCase(Locale.ROOT).contains("mafia"));
    }

    private String foregroundPackage() {
        try {
            AccessibilityNodeInfo node = getRootInActiveWindow();
            if (node != null && node.getPackageName() != null) {
                String pkg = node.getPackageName().toString();
                if (!pkg.equals(getPackageName())) return pkg;
            }
        } catch (RuntimeException ignored) { }
        return lastWindowPackage;
    }

    private List<Box> overlayBoxes() {
        List<Box> out = new ArrayList<>();
        if (panel != null && panel.getVisibility() == View.VISIBLE && panel.isAttachedToWindow()) {
            int[] at = new int[2];
            panel.getLocationOnScreen(at);
            out.add(new Box(at[0] - 8, at[1] - 8, at[0] + panel.getWidth() + 8, at[1] + panel.getHeight() + 8));
        }
        return out;
    }

    private void inspect() {
        String pkg = foregroundPackage();
        if (!isGame(pkg)) {
            setStatus(pkg.isEmpty() ? "Waiting for Mafia City to be on screen" : "Mafia City isn't on screen");
            return;
        }
        busy = true;
        final long shotAt = SystemClock.elapsedRealtime();
        lastShotAt = shotAt;
        final List<Box> overlay = overlayBoxes();
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, worker, new TakeScreenshotCallback() {
                @Override public void onSuccess(ScreenshotResult result) {
                    Bitmap bitmap = null;
                    HardwareBuffer buffer = result.getHardwareBuffer();
                    try {
                        Bitmap hardware = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                        if (hardware != null) {
                            bitmap = hardware.copy(Bitmap.Config.ARGB_8888, false);
                            hardware.recycle();
                        }
                    } catch (RuntimeException e) {
                        setStatus("Screenshot error: " + e.getMessage());
                    } finally {
                        buffer.close();
                    }
                    if (bitmap == null) { busy = false; return; }
                    try {
                        handle(bitmap, overlay, shotAt);
                    } catch (RuntimeException e) {
                        bitmap.recycle();
                        busy = false;
                        setStatus("Error: " + e);
                    }
                }
                @Override public void onFailure(int errorCode) {
                    busy = false;
                    setStatus("Screenshot not allowed right now (error " + errorCode + ")");
                }
            });
        } catch (RuntimeException e) {
            busy = false;
            setStatus("Screenshot error: " + e.getMessage());
        }
    }

    /** Runs on the worker thread. Owns the bitmap: recycles it and clears busy when done. */
    private void handle(Bitmap bmp, List<Box> overlay, long shotAt) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        if (pixels == null || pixels.length != w * h) pixels = new int[w * h];
        bmp.getPixels(pixels, 0, w, 0, 0, w, h);
        Frame frame = new Frame(w, h, pixels);
        long now = SystemClock.elapsedRealtime();
        TreasureBrain.Decision d = brain.look(frame, overlay, now);
        switch (d.kind) {
            case WAIT:
                movesLeftShown = brain.movesLeft();
                setStatus(withMoves(d.reason));
                done(bmp);
                return;
            case PAUSE:
                saveScreenshot(bmp, "lost");
                done(bmp);
                main.post(() -> {
                    if (mode == Mode.STOPPED) return;
                    mode = Mode.PAUSED;
                    setStatus("PAUSED: " + d.reason + ". A picture was saved to Pictures/SeasonMinigames.");
                    expandControls();
                });
                return;
            case FINISHED:
                if (d.seen.found()) {
                    readScore(bmp, d.seen.board, score -> {
                        TreasureBrain.Decision result = plan(d.seen, score);
                        if (result.kind == TreasureBrain.Kind.WAIT) {
                            setStatus(result.reason);
                            return;
                        }
                        finishGame(brain.finishedScore(), brain.taps(), brain.missed());
                    });
                } else {
                    finishGame(brain.finishedScore(), brain.taps(), brain.missed());
                    done(bmp);
                }
                return;
            case READY:
                movesLeftShown = brain.movesLeft();
                final boolean retry = brain.lastTapMissed();
                if (retry) setStatus(withMoves(d.reason));
                readScore(bmp, d.seen.board, score -> {
                    TreasureBrain.Decision p = plan(d.seen, score);
                    if (p.kind == TreasureBrain.Kind.FINISHED) {
                        finishGame(brain.finishedScore(), brain.taps(), brain.missed());
                        return;
                    }
                    if (p.kind != TreasureBrain.Kind.TAP) { setStatus(withMoves(p.reason)); return; }
                    final double gem = d.seen.gemSize;
                    tapPending = true;   // no new screenshot until this tap is done or dropped
                    main.post(() -> act(p, gem, w, h, shotAt, retry));
                });
                return;
            default:
                done(bmp);
        }
    }

    private void done(Bitmap bmp) {
        bmp.recycle();
        busy = false;
    }

    interface Score { void read(int score); }

    /**
     * Reads the score above the board with on-device text reading (only for the score history; the
     * moves counter is read from the pixels by the brain), then calls back on the worker thread with
     * -1 if it couldn't. Recycles the bitmap and clears busy once the callback has run.
     */
    private void readScore(Bitmap bmp, Box board, Score then) {
        Box sb = TreasureBrain.scoreBox(board);
        int left = clampInt(sb.left, 0, bmp.getWidth() - 1);
        int right = clampInt(sb.right, left + 1, bmp.getWidth());
        int top = clampInt(sb.top, 0, bmp.getHeight() - 1);
        int bottom = clampInt(sb.bottom, top + 1, bmp.getHeight());
        final Bitmap strip;
        try {
            strip = Bitmap.createBitmap(bmp, left, top, right - left, bottom - top);
        } catch (RuntimeException e) {
            bmp.recycle();
            safeRun(() -> then.read(-1));
            return;
        }
        bmp.recycle();   // busy stays on until the score is read and the tap is chosen
        recognizer.process(InputImage.fromBitmap(strip, 0))
            .addOnSuccessListener(worker, text -> {
                int score = -1;
                for (Text.TextBlock block : text.getTextBlocks()) {
                    for (Text.Line line : block.getLines()) score = Math.max(score, TreasureBrain.digits(line.getText()));
                }
                strip.recycle();
                final int sc = score;
                safeRun(() -> then.read(sc));
            })
            .addOnFailureListener(worker, e -> {
                strip.recycle();
                safeRun(() -> then.read(-1));
            });
    }

    private void safeRun(Runnable r) {
        try { r.run(); } catch (RuntimeException e) { setStatus("Error: " + e); }
        finally { busy = false; }
    }

    private void act(TreasureBrain.Decision d, double gemSize, int w, int h, long shotAt, boolean retry) {
        Mode m = mode;
        if (m != Mode.AUTO && m != Mode.STEP && m != Mode.FINISH) {
            tapPending = false;
            if (m == Mode.WATCH) setStatus(withMoves("Would tap: " + d.reason));
            return;
        }
        long now = SystemClock.elapsedRealtime();
        long delay = Math.max(40, pace.thinkMs(now, lastPoints) - (now - shotAt));
        if (retry) delay += pace.retryMs();   // give the game a moment before tapping again
        final int[] at = pace.near(d.move.tap.x, d.move.tap.y, gemSize);
        main.postDelayed(() -> realTap(d, at, w, h, m), delay);
    }

    private void realTap(TreasureBrain.Decision d, int[] at, int w, int h, Mode requested) {
        if (mode != requested) { tapPending = false; return; }
        if (!isGame(foregroundPackage())) {
            tapPending = false;
            setStatus("Mafia City left the screen, tap skipped");
            return;
        }
        Path p = new Path();
        p.moveTo(clamp(at[0], 1, w - 2), clamp(at[1], 1, h - 2));
        int[] lift = pace.wobble(at);
        if (lift != at) p.lineTo(clamp(lift[0], 1, w - 2), clamp(lift[1], 1, h - 2));
        GestureDescription g = new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(p, 0, pace.pressMs())).build();
        boolean started = dispatchGesture(g, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription gesture) {
                final long t = SystemClock.elapsedRealtime();
                lastGestureAt = t;
                tapPending = false;
                lastMove = d.reason;
                lastPoints = d.move.points;
                worker.execute(() -> {
                    brain.onTapped(at[0], at[1], t, d.move);
                    movesLeftShown = brain.movesLeft();
                    setStatus(withMoves("Tapped: " + d.reason));
                });
                if (mode == Mode.STEP) mode = Mode.PAUSED;
            }
            @Override public void onCancelled(GestureDescription gesture) {
                tapPending = false;
                lastGestureAt = SystemClock.elapsedRealtime();
                setStatus("Tap was interrupted, will look again");
            }
        }, main);
        if (!started) {
            tapPending = false;
            mode = Mode.PAUSED;
            setStatus("PAUSED: Android refused the tap");
        }
    }

    private void finishGame(int score, int taps, int missed) {
        String extra = taps + " moves" + (missed > 0 ? " · " + missed + " taps redone" : "");
        String result = score >= 0 ? "Game over · score " + score + " · " + extra : "Game over · " + extra;
        if (score >= 0) {
            SharedPreferences p = prefs();
            String hist = p.getString("history", "");
            String stamp = new SimpleDateFormat("MMM d HH:mm", Locale.US).format(new Date());
            String line = stamp + "  ·  " + score + " pts  ·  " + strategy.label
                + (useLearnedValues ? " (learned)" : "")
                + (missed > 0 ? "  ·  " + missed + " redone" : "");
            String next = hist.isEmpty() ? line : line + "\n" + hist;
            String[] rows = next.split("\n");
            StringBuilder keep = new StringBuilder();
            for (int i = 0; i < Math.min(12, rows.length); i++) { if (i > 0) keep.append('\n'); keep.append(rows[i]); }
            int best = Math.max(p.getInt("best", 0), score);
            String strategyBest = bestKey(strategy, useLearnedValues);
            p.edit().putString("history", keep.toString()).putInt("best", best)
                .putInt(strategyBest, Math.max(p.getInt(strategyBest, 0), score)).apply();
        }
        main.post(() -> {
            mode = Mode.STOPPED;
            setStatus(result);
            expandControls();
        });
    }

    private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }
    private static int clampInt(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    private String withMoves(String s) {
        int left = movesLeftShown;
        int counter = brain.counter();   // a plain int read; fine across threads for a status line
        String tag = left < 0 ? "" : left + (counter >= 0 ? " moves left" : " moves left (counting)") + " · ";
        return tag + s;
    }

    /** Saves what the bot saw to Pictures/SeasonMinigames so it can be sent over for fixing. */
    private void saveScreenshot(Bitmap bmp, String what) {
        long now = SystemClock.elapsedRealtime();
        if (now - lastSavedAt < 30_000) return;
        lastSavedAt = now;
        try {
            String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
            ContentValues v = new ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME, "treasure-" + what + "-" + stamp + ".jpg");
            v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/SeasonMinigames");
            Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            if (uri == null) return;
            try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                if (os != null) bmp.compress(Bitmap.CompressFormat.JPEG, 88, os);
            }
        } catch (Exception ignored) {
            // Saving is a nice-to-have; never let it stop the bot.
        }
    }

    // ------------------------------------------------------------------ overlay

    private void setStatus(String value) {
        status = value;
        main.post(() -> {
            if (panelStatus != null) panelStatus.setText(value);
            if (floatHandle != null && (expandedControls == null || expandedControls.getVisibility() != View.VISIBLE)) {
                floatHandle.setText(handleLabel());
            }
        });
    }

    private String handleLabel() {
        switch (mode) {
            case AUTO: return movesLeftShown >= 0 ? "💎 ▶ " + movesLeftShown : "💎 ▶";
            case FINISH: return movesLeftShown >= 0 ? "💎 ⏩ " + movesLeftShown : "💎 ⏩";
            case PAUSED: return "💎 ⏸";
            case WATCH: return "💎 👁";
            default: return "💎 ☰";
        }
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private static final float MIN_SCALE = 0.7f, MAX_SCALE = 1.8f;
    private float panelScale = 1f;
    private final List<Runnable> scalers = new ArrayList<>();
    private WindowManager.LayoutParams panelParams;

    /** dp at the floating window's current size. */
    private int sdp(float value) { return Math.round(value * panelScale * getResources().getDisplayMetrics().density); }

    /** Register something that depends on the window size; runs now and again on every resize. */
    private void sized(Runnable r) { scalers.add(r); r.run(); }

    private void applyScale(float s) {
        panelScale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, s));
        for (Runnable r : scalers) r.run();
        relayout();
    }

    private SharedPreferences windowPrefs() { return getSharedPreferences("floating_window", MODE_PRIVATE); }

    private void saveWindow() {
        if (panelParams == null) return;
        windowPrefs().edit().putFloat("scale", panelScale)
            .putInt("x", panelParams.x).putInt("y", panelParams.y).apply();
    }

    /** Pull the window back on screen after it was moved or made bigger. */
    private void keepOnScreen() {
        if (panel == null || panelParams == null) return;
        DisplayMetrics m = getResources().getDisplayMetrics();
        panelParams.x = Math.max(0, Math.min(Math.max(0, m.widthPixels - panel.getWidth()), panelParams.x));
        panelParams.y = Math.max(0, Math.min(Math.max(0, m.heightPixels - panel.getHeight()), panelParams.y));
        relayout();
    }

    private void collapseControls() {
        main.post(() -> {
            if (expandedControls != null) expandedControls.setVisibility(View.GONE);
            if (floatHandle != null) floatHandle.setText(handleLabel());
            relayout();
        });
    }

    private void expandControls() {
        main.post(() -> {
            if (panel != null && panel.getVisibility() != View.VISIBLE) return;
            if (expandedControls != null) expandedControls.setVisibility(View.VISIBLE);
            if (floatHandle != null) floatHandle.setText("💎 ▴");
            relayout();
            main.postDelayed(this::keepOnScreen, 50);
        });
    }

    private void relayout() {
        if (panel != null && windows != null) {
            try { windows.updateViewLayout(panel, panel.getLayoutParams()); }
            catch (IllegalArgumentException ignored) { }
        }
    }

    private void control(String label, Look.Tone tone, LinearLayout row, Runnable action) {
        TextView b = new TextView(this);
        b.setText(label);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1);
        row.addView(b, lp);
        sized(() -> {
            Look.style(b, tone, 12.5f * panelScale, 10 * panelScale);
            b.setPadding(sdp(2), 0, sdp(2), dp(4));
            lp.height = sdp(46);
            lp.setMargins(sdp(3), sdp(3), sdp(3), sdp(3));
            b.setLayoutParams(lp);
        });
    }

    /**
     * The floating window. The gold handle drags it around (tap to open/close, hold to stop).
     * When open, the grip in the bottom-right corner resizes the whole window. Size and place are
     * remembered. It starts low on the screen, below the board, and the bot never looks at or taps
     * anything underneath it.
     */
    private void createOverlay() {
        windows = (WindowManager) getSystemService(WINDOW_SERVICE);
        SharedPreferences saved = windowPrefs();
        panelScale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, saved.getFloat("scale", 1f)));

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        sized(() -> {
            outer.setPadding(sdp(5), sdp(6), sdp(5), sdp(5));
            outer.setBackground(Look.card(this, 16 * panelScale, 0xF0));
        });

        // --- header: handle + stop ---
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView handle = new TextView(this);
        handle.setText("💎 ☰");
        handle.setTextColor(0xFF3A2200);
        handle.setTypeface(Typeface.DEFAULT_BOLD);
        handle.setLetterSpacing(0.06f);
        handle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(1, 1);
        header.addView(handle, handleParams);
        sized(() -> {
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] { 0xFFFFDD7A, 0xFFD99A1E, 0xFF9C6408 });
            bg.setCornerRadius(sdp(12));
            bg.setStroke(dp(1), 0x99FFF3C4);
            handle.setBackground(bg);
            handle.setTextSize(13 * panelScale);
            handle.setPadding(sdp(8), 0, sdp(8), 0);
            handleParams.width = sdp(96);
            handleParams.height = sdp(40);
            handle.setLayoutParams(handleParams);
        });
        TextView stop = new TextView(this);
        stop.setText("■");
        stop.setContentDescription("Stop the bot");
        stop.setOnClickListener(v -> setMode(Mode.STOPPED));
        LinearLayout.LayoutParams stopParams = new LinearLayout.LayoutParams(1, 1);
        header.addView(stop, stopParams);
        sized(() -> {
            Look.style(stop, Look.RUBY, 17 * panelScale, 10 * panelScale);
            stop.setPadding(0, 0, 0, dp(4));
            stopParams.width = sdp(42);
            stopParams.height = sdp(42);
            stopParams.leftMargin = sdp(5);
            stop.setLayoutParams(stopParams);
        });
        TextView close = new TextView(this);
        close.setText("✕");
        close.setContentDescription("Close the floating window");
        close.setOnClickListener(v -> hideControls());
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(1, 1);
        header.addView(close, closeParams);
        sized(() -> {
            Look.style(close, Look.STONE, 15 * panelScale, 10 * panelScale);
            close.setPadding(0, 0, 0, dp(4));
            closeParams.width = sdp(42);
            closeParams.height = sdp(42);
            closeParams.leftMargin = sdp(5);
            close.setLayoutParams(closeParams);
        });
        outer.addView(header);
        floatHandle = handle;

        // --- body: the buttons ---
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setVisibility(View.GONE);
        expandedControls = body;

        TextView hint = new TextView(this);
        hint.setText("START plays the whole game. AUTO FINISH plays out whatever moves are left, quicker. Keep this window off the board. Red square = stop.");
        hint.setTextColor(0xFFD8CFB8);
        body.addView(hint);
        sized(() -> {
            body.setPadding(sdp(2), sdp(7), sdp(2), 0);
            hint.setTextSize(11 * panelScale);
            hint.setPadding(sdp(4), 0, sdp(4), sdp(4));
        });

        LinearLayout first = new LinearLayout(this);
        LinearLayout second = new LinearLayout(this);
        LinearLayout third = new LinearLayout(this);
        first.setOrientation(LinearLayout.HORIZONTAL);
        second.setOrientation(LinearLayout.HORIZONTAL);
        third.setOrientation(LinearLayout.HORIZONTAL);
        control("▶ START", Look.GOLD, first, () -> setMode(Mode.AUTO));
        control("WATCH", Look.TEAL, first, () -> setMode(Mode.WATCH));
        control("1 TAP", Look.TEAL, first, () -> setMode(Mode.STEP));
        control("PAUSE", Look.STONE, second, () -> setMode(Mode.PAUSED));
        control("■ STOP", Look.RUBY, second, () -> setMode(Mode.STOPPED));
        control("HIDE", Look.STONE, second, this::hideControls);
        LinearLayout fourth = new LinearLayout(this);
        fourth.setOrientation(LinearLayout.HORIZONTAL);
        control("⏩ AUTO FINISH", Look.GOLD, fourth, () -> setMode(Mode.FINISH));
        control("⚙  SETTINGS & SCORES", Look.TEAL, third, this::openSettings);
        body.addView(first);
        body.addView(second);
        body.addView(fourth);
        body.addView(third);

        // --- status line + resize grip ---
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.BOTTOM);
        panelStatus = new TextView(this);
        panelStatus.setTextColor(0xFFF6F0E1);
        panelStatus.setMaxLines(4);
        bottom.addView(panelStatus, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView grip = new TextView(this);
        grip.setText("◢");
        grip.setContentDescription("Drag to resize");
        grip.setTextColor(0xFFC9B27A);
        grip.setGravity(Gravity.BOTTOM | Gravity.END);
        LinearLayout.LayoutParams gripParams = new LinearLayout.LayoutParams(1, 1);
        bottom.addView(grip, gripParams);
        body.addView(bottom);
        sized(() -> {
            panelStatus.setTextSize(11 * panelScale);
            panelStatus.setPadding(sdp(4), sdp(4), sdp(4), sdp(2));
            grip.setTextSize(22 * panelScale);
            gripParams.width = sdp(44);
            gripParams.height = sdp(44);
            grip.setLayoutParams(gripParams);
        });

        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(1, LinearLayout.LayoutParams.WRAP_CONTENT);
        outer.addView(body, bodyParams);
        sized(() -> {
            bodyParams.width = sdp(300);
            body.setLayoutParams(bodyParams);
        });

        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        p.x = Math.max(0, saved.getInt("x", dp(8)));
        // Default: low on the screen, below the board (over the stone floor).
        p.y = Math.max(0, saved.getInt("y", (int) (dm.heightPixels * 0.80)));
        windows.addView(outer, p);
        panel = outer;
        panelParams = p;

        handle.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY;
            private int startX, startY;
            private long downAt;
            private boolean dragging;

            @Override public boolean onTouch(View v, MotionEvent ev) {
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = ev.getRawX(); downY = ev.getRawY();
                        startX = p.x; startY = p.y;
                        downAt = SystemClock.elapsedRealtime();
                        dragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(ev.getRawX() - downX), dy = Math.round(ev.getRawY() - downY);
                        if (Math.abs(dx) + Math.abs(dy) > dp(12)) dragging = true;
                        if (dragging) {
                            p.x = Math.max(0, startX + dx);
                            p.y = Math.max(0, startY + dy);
                            windows.updateViewLayout(outer, p);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (dragging) {
                            keepOnScreen();
                            saveWindow();
                        } else if (SystemClock.elapsedRealtime() - downAt >= 700) {
                            setMode(Mode.STOPPED);
                        } else if (body.getVisibility() == View.VISIBLE) {
                            collapseControls();
                        } else {
                            expandControls();
                        }
                        return true;
                    default:
                        return true;
                }
            }
        });

        grip.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY, startScale;
            private int startWidth;

            @Override public boolean onTouch(View v, MotionEvent ev) {
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = ev.getRawX(); downY = ev.getRawY();
                        startScale = panelScale;
                        startWidth = Math.max(1, outer.getWidth());
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float pull = ((ev.getRawX() - downX) + (ev.getRawY() - downY)) / 2f;
                        float next = startScale * (startWidth + pull) / startWidth;
                        if (Math.abs(next - panelScale) >= 0.02f) applyScale(next);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        main.postDelayed(() -> { keepOnScreen(); saveWindow(); }, 50);
                        return true;
                    default:
                        return true;
                }
            }
        });
    }
}
