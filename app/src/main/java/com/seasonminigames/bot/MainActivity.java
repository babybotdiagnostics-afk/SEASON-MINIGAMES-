package com.seasonminigames.bot;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.seasonminigames.bot.core.MoveTracker;
import com.seasonminigames.bot.core.Planner;
import java.util.Locale;

/**
 * The app screen. Opening the app from the home screen pops up the floating window and goes
 * straight into Mafia City (once the accessibility service is on). The Settings button on the
 * floating window brings you back here without jumping to the game again.
 */
public class MainActivity extends Activity {
    static final String GAME_PACKAGE = "com.yottagames.mafiawar";
    static final String EXTRA_FROM_PANEL = "from_panel";

    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean autoLaunch;
    private TextView statusPill, serviceButton, movesValue, strategyButton, scores;
    private TextView learningButton, trackerSummary;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        autoLaunch = state == null && !getIntent().getBooleanExtra(EXTRA_FROM_PANEL, false);
        getWindow().setStatusBarColor(Look.BG_TOP);
        getWindow().setNavigationBarColor(Look.BG_BOTTOM);
        getWindow().getDecorView().setBackgroundColor(Look.BG_MID);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setFitsSystemWindows(true);
        scroll.setBackground(Look.screen());
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(22), dp(18), dp(28));
        scroll.addView(root);
        setContentView(scroll);

        // ---- header ----
        LinearLayout header = card(root);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        top.addView(icon, new LinearLayout.LayoutParams(dp(68), dp(68)));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(14), 0, 0, 0);
        TextView name = text(titles, "Season Minigames", 25, Look.TEXT, true);
        name.setShadowLayer(6f, 0f, 2f, 0xAA000000);
        text(titles, "Treasure Breaker King  ·  v" + BuildConfig.VERSION_NAME, 13, Look.GOLD_GLOW, false);
        top.addView(titles);
        header.addView(top);
        statusPill = new TextView(this);
        statusPill.setTextSize(13);
        statusPill.setTypeface(Typeface.DEFAULT_BOLD);
        statusPill.setPadding(dp(14), dp(7), dp(14), dp(7));
        LinearLayout.LayoutParams pillParams = new LinearLayout.LayoutParams(-2, -2);
        pillParams.topMargin = dp(14);
        header.addView(statusPill, pillParams);

        // ---- the big one ----
        TextView show = button(root, "💎  Show floating window", Look.GOLD, 20, 66, v -> popOut(false));
        ((LinearLayout.LayoutParams) show.getLayoutParams()).topMargin = dp(18);
        TextView hint = text(root, "Opening this app does it for you: the floating window pops up and Mafia City opens.",
            12.5f, Look.MUTED, false);
        hint.setPadding(dp(6), dp(8), dp(6), dp(4));

        // ---- controls ----
        LinearLayout controls = card(root);
        heading(controls, "Controls");
        LinearLayout row1 = row(controls);
        button(row1, "▶  Start", Look.GOLD, 17, 56, v -> run(MinigameService.Mode.AUTO));
        button(row1, "👁  Watch", Look.TEAL, 17, 56, v -> run(MinigameService.Mode.WATCH));
        LinearLayout rowFinish = row(controls);
        button(rowFinish, "⏩  Auto finish", Look.GOLD, 17, 56, v -> run(MinigameService.Mode.FINISH));
        LinearLayout row2 = row(controls);
        button(row2, "■  Stop", Look.RUBY, 17, 56, v -> run(MinigameService.Mode.STOPPED));
        button(row2, "Hide window", Look.STONE, 16, 56, v -> {
            MinigameService s = MinigameService.instance;
            if (s != null) s.hideControls();
            refresh();
        });
        text(controls, "Start plays the whole game, until the counter shows 0. Auto finish plays out whatever moves "
            + "are left (say you played some yourself), a bit quicker. Watch only shows what it would tap. "
            + "Hide also stops the bot.", 12.5f, Look.MUTED, false)
            .setPadding(dp(2), dp(10), dp(2), 0);

        // ---- game settings ----
        SharedPreferences prefs = getSharedPreferences(MinigameService.PREFS, MODE_PRIVATE);
        LinearLayout game = card(root);
        heading(game, "Treasure Breaker King");
        text(game, "Moves at the start of a game", 14, Look.TEXT, true);
        LinearLayout movesRow = row(game);
        button(movesRow, "−", Look.STONE, 22, 50, v -> changeMoves(-1));
        movesValue = new TextView(this);
        movesValue.setTextSize(24);
        movesValue.setTypeface(Typeface.DEFAULT_BOLD);
        movesValue.setTextColor(Look.GOLD_GLOW);
        movesValue.setGravity(Gravity.CENTER);
        movesRow.addView(movesValue, new LinearLayout.LayoutParams(0, dp(50), 1.2f));
        button(movesRow, "+", Look.STONE, 22, 50, v -> changeMoves(+1));
        text(game, "The bot reads the moves counter on screen and checks it after every tap. This number is only "
            + "a backup in case the counter can't be read.",
            12.5f, Look.MUTED, false).setPadding(dp(2), dp(8), dp(2), dp(12));
        text(game, "Strategy", 14, Look.TEXT, true);
        strategyButton = button(game, "", Look.TEAL, 16, 54, v -> chooseStrategy(prefs));
        ((LinearLayout.LayoutParams) strategyButton.getLayoutParams()).topMargin = dp(8);
        text(game, "Lookahead weighs the best follow-up after each likely refill. Bomb builder saves lone "
            + "bombs for combos. Greedy favors the current clear. Compare your best scores below.",
            12.5f, Look.MUTED, false).setPadding(dp(2), dp(8), dp(2), 0);

        // ---- scores ----
        LinearLayout scoreCard = card(root);
        heading(scoreCard, "Scores");
        scores = text(scoreCard, "", 14, Look.TEXT, false);
        scores.setLineSpacing(dp(3), 1f);

        LinearLayout tracking = card(root);
        heading(tracking, "Move tracking");
        trackerSummary = text(tracking, "", 14, Look.TEXT, false);
        trackerSummary.setLineSpacing(dp(3), 1f);
        LinearLayout trackerControls = row(tracking);
        learningButton = button(trackerControls, "", Look.TEAL, 14, 56, v -> {
            boolean enabled = prefs.getBoolean(MinigameService.USE_LEARNED_VALUES, false);
            prefs.edit().putBoolean(MinigameService.USE_LEARNED_VALUES, !enabled).apply();
            refresh();
        });
        button(trackerControls, "Copy stats", Look.STONE, 14, 56, v -> copyMoveStats(prefs));
        text(tracking, "The tuning setting applies when you start a new run.", 12.5f, Look.MUTED, false)
            .setPadding(dp(2), dp(8), dp(2), 0);

        // ---- setup ----
        LinearLayout setup = card(root);
        heading(setup, "Setup");
        serviceButton = button(setup, "1   Turn on the accessibility service", Look.TEAL, 16, 54,
            v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        TextView open = button(setup, "2   Open Mafia City", Look.STONE, 16, 54, v -> openGame());
        ((LinearLayout.LayoutParams) open.getLayoutParams()).topMargin = dp(10);
        text(setup, "If Android says the setting is restricted: Settings → Apps → Season Minigames → ⋮ → "
            + "Allow restricted settings.", 12.5f, Look.MUTED, false).setPadding(dp(2), dp(10), dp(2), 0);

        // ---- how it works ----
        LinearLayout how = card(root);
        heading(how, "How it plays");
        text(how,
            "•  Open Treasure Breaker King, enter Challenge or Normal Mode, then tap START on the floating window.\n"
            + "•  Waits for the gems to stop falling, finds every gem and works out every chain you could tap.\n"
            + "•  Looks for 6+ gems to create Color Bombs and 23+ to create Universal Bombs.\n"
            + "•  On the last move it takes the biggest predicted clear.\n"
            + "•  Checks the moves counter after every tap. If a tap didn't register, it doesn't count it and taps again.\n"
            + "•  Keeps going until the counter shows 0, then shows the score.\n"
            + "•  Plays at a human pace: every wait is different, the speed drifts, the odd longer look or short break.\n"
            + "•  Never touches Support Bomb, Fixative, Dye or anything that costs gold.\n"
            + "•  Tick \"Fast forward Color Bomb animation\" under the board: the bot gets through a game faster.\n"
            + "•  Keep the floating window below the board. Red square = stop. Holding the 💎 handle also stops it.",
            14, Look.TEXT, false).setLineSpacing(dp(3), 1f);

        TextView warn = text(root, "Heads up: automating a game can be against its rules and could put the account at risk.",
            12, Look.MUTED, false);
        warn.setGravity(Gravity.CENTER);
        warn.setPadding(dp(10), dp(18), dp(10), 0);
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
        if (autoLaunch && MinigameService.instance != null) {
            autoLaunch = false;
            statusPill.setText("●  Opening Mafia City…");
            main.postDelayed(() -> popOut(true), 650);
        }
    }

    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void changeMoves(int by) {
        SharedPreferences p = getSharedPreferences(MinigameService.PREFS, MODE_PRIVATE);
        int v = Math.max(1, Math.min(99, p.getInt("moves_per_game", 50) + by));
        p.edit().putInt("moves_per_game", v).apply();
        refresh();
    }

    private void chooseStrategy(SharedPreferences prefs) {
        Planner.Strategy[] strategies = Planner.Strategy.values();
        String[] labels = new String[strategies.length];
        for (int i = 0; i < strategies.length; i++) labels[i] = strategies[i].label;
        new AlertDialog.Builder(this).setTitle("Strategy")
            .setSingleChoiceItems(labels, MinigameService.selectedStrategy(prefs).ordinal(), (dialog, index) -> {
                prefs.edit().putString("strategy", strategies[index].name()).apply();
                dialog.dismiss();
                refresh();
            }).show();
    }

    private void copyMoveStats(SharedPreferences prefs) {
        Planner.Strategy strategy = MinigameService.selectedStrategy(prefs);
        String rows = prefs.getString(MinigameService.trackerKey(strategy), "");
        if (rows.isEmpty()) {
            Toast.makeText(this, "No verified moves yet for " + strategy.label, Toast.LENGTH_SHORT).show();
            return;
        }
        String header = "actual,predicted,chain,bombs_used,predicted_bomb_created,moves_left_before\n";
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText(strategy.label + " move stats", header + rows));
    }

    private void refresh() {
        MinigameService s = MinigameService.instance;
        boolean on = s != null;
        String label = on ? "●  Ready  ·  " + pretty(s.getMode()) : "●  Service is off  ·  do step 1";
        android.text.SpannableString text = new android.text.SpannableString(label);
        text.setSpan(new android.text.style.ForegroundColorSpan(on ? 0xFF7CE0A8 : 0xFFFF6B6B), 0, 1, 0);
        statusPill.setText(text);
        statusPill.setTextColor(on ? Look.TEXT : 0xFFFF9A8A);
        statusPill.setBackground(Look.pill(this, on ? 0x40133A3E : 0x40B71C1C, on ? 0xFF6E5A2E : 0xCCC8161E));
        serviceButton.setText(on ? "✓   Accessibility service is on" : "1   Turn on the accessibility service");

        SharedPreferences p = getSharedPreferences(MinigameService.PREFS, MODE_PRIVATE);
        movesValue.setText(String.valueOf(p.getInt("moves_per_game", 50)));
        Planner.Strategy selected = MinigameService.selectedStrategy(p);
        strategyButton.setText(selected.label + "  ▾");
        boolean useLearned = p.getBoolean(MinigameService.USE_LEARNED_VALUES, false);
        learningButton.setText(useLearned ? "Learned values on" : "Learned values off");
        MoveTracker moves = new MoveTracker(p.getString(MinigameService.trackerKey(selected), ""));
        if (moves.size() == 0) {
            trackerSummary.setText(selected.label + " · No verified moves yet");
        } else {
            trackerSummary.setText(String.format(Locale.US,
                "%s · %d verified moves\n%.1f actual vs. %.1f predicted points per move",
                selected.label, moves.size(), moves.averageActual(), moves.averagePredicted()));
        }
        int best = p.getInt("best", 0);
        String hist = p.getString("history", "");
        StringBuilder records = new StringBuilder("Best overall  ").append(best);
        for (Planner.Strategy strategy : Planner.Strategy.values()) {
            int baseline = p.getInt(MinigameService.bestKey(strategy, false), -1);
            int learned = p.getInt(MinigameService.bestKey(strategy, true), -1);
            records.append('\n').append(strategy.label).append("  ·  Original ")
                .append(baseline < 0 ? "—" : baseline).append("  ·  Learned ")
                .append(learned < 0 ? "—" : learned);
        }
        scores.setText(hist.isEmpty()
            ? "No games yet. Scores show up here after each game."
            : records + "\n\n" + hist);
    }

    private static String pretty(MinigameService.Mode m) {
        switch (m) {
            case AUTO: return "playing";
            case FINISH: return "auto finishing";
            case WATCH: return "watching";
            case PAUSED: return "paused";
            case STEP: return "one tap";
            default: return "stopped";
        }
    }

    /** Pop up the floating window over the game and open Mafia City. */
    private void popOut(boolean leaveThisScreen) {
        MinigameService s = MinigameService.instance;
        if (s == null) {
            Toast.makeText(this, "Turn on the accessibility service first (step 1).", Toast.LENGTH_LONG).show();
            return;
        }
        s.showControls(true);
        if (openGame() && leaveThisScreen) finish();
    }

    private boolean openGame() {
        Intent intent = getPackageManager().getLaunchIntentForPackage(GAME_PACKAGE);
        if (intent == null) {
            Toast.makeText(this, "Couldn't find Mafia City. Open it yourself.", Toast.LENGTH_LONG).show();
            return false;
        }
        startActivity(intent);
        return true;
    }

    private void run(MinigameService.Mode mode) {
        MinigameService s = MinigameService.instance;
        if (s == null) {
            Toast.makeText(this, "Turn on the accessibility service first (step 1).", Toast.LENGTH_LONG).show();
            return;
        }
        s.showControls(false);
        s.setMode(mode);
        refresh();
        if (mode == MinigameService.Mode.AUTO || mode == MinigameService.Mode.WATCH
            || mode == MinigameService.Mode.FINISH) openGame();
    }

    // ---- small view helpers ----

    private int dp(float v) { return Look.dp(this, v); }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Look.card(this, 16, 0xF2));
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        c.setElevation(dp(4));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(16);
        parent.addView(c, p);
        return c;
    }

    private void heading(LinearLayout parent, String s) {
        TextView t = text(parent, s.toUpperCase(), 12.5f, Look.GOLD_GLOW, true);
        t.setLetterSpacing(0.12f);
        t.setPadding(dp(2), 0, 0, dp(12));
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        if (parent.getChildCount() > 1) p.topMargin = dp(10);
        parent.addView(r, p);
        return r;
    }

    private TextView text(LinearLayout parent, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        parent.addView(t);
        return t;
    }

    private TextView button(LinearLayout parent, String label, Look.Tone tone, float sp, int heightDp,
                            View.OnClickListener onClick) {
        TextView b = new TextView(this);
        b.setText(label);
        Look.style(b, tone, sp, 14);
        b.setOnClickListener(onClick);
        boolean inRow = parent.getOrientation() == LinearLayout.HORIZONTAL;
        LinearLayout.LayoutParams p = inRow
            ? new LinearLayout.LayoutParams(0, dp(heightDp), 1)
            : new LinearLayout.LayoutParams(-1, dp(heightDp));
        if (inRow && parent.getChildCount() > 0) p.leftMargin = dp(10);
        parent.addView(b, p);
        return b;
    }
}
