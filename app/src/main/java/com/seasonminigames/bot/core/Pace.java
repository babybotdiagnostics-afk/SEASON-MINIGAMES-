package com.seasonminigames.bot.core;

import java.util.Random;

/**
 * Human-looking timing and taps.
 *
 *  - Every wait is different (log-normal spread: mostly around the usual time, sometimes a lot longer).
 *  - The overall speed drifts slowly: some stretches quicker, some slower, changing every 20-90 s.
 *  - Now and then a longer look at the board, and once in a while a few seconds' break.
 *  - A move right after a big combo or a bomb chain gets a little extra time (a person watches it).
 *  - The finger stays down a different time on every tap and can wobble a pixel or two.
 *  - Taps land anywhere near the middle of the gem, never on the same pixel twice.
 *
 * Fast mode (Auto finish) keeps the randomness but plays quicker and skips the breaks.
 */
public final class Pace {
    static final double PACE_MIN = 0.75, PACE_MAX = 1.6;

    private final Random rng;
    private double pace = 1.0, target = 1.0;
    private long nextShiftAt, lastUpdate;
    public boolean fast;

    public Pace(Random rng) { this.rng = rng; }

    /**
     * Wait after the board settles before tapping (a person spotting the move), in ms.
     * @param lastPoints points the previous tap made (bigger combos get watched a bit longer)
     */
    public long thinkMs(long now, int lastPoints) {
        drift(now);
        double median = fast ? 260 : 520;
        double v = median * Math.exp(rng.nextGaussian() * (fast ? 0.35 : 0.45)) * pace;
        if (!fast) {
            double roll = rng.nextDouble();
            if (roll < 0.015) v += 3000 + rng.nextDouble() * 5000;          // a short break
            else if (roll < 0.085) v += 600 + rng.nextDouble() * 1600;      // a longer look
            if (lastPoints >= 20) v += 200 + rng.nextDouble() * 600;        // watched the big combo
        }
        long max = fast ? 1500 : 9000;
        return Math.max(fast ? 90 : 160, Math.min(max, Math.round(v)));
    }

    /** Extra wait before retrying a tap the game didn't take. */
    public long retryMs() { return 350 + rng.nextInt(650); }

    /** How long the finger stays down: mostly 60-110 ms, sometimes quicker or slower. */
    public long pressMs() {
        double v = 82 * Math.exp(rng.nextGaussian() * 0.3);
        return Math.max(45, Math.min(170, Math.round(v)));
    }

    /** A spot inside the gem: up to about a fifth of a gem width from its middle. */
    public int[] near(int x, int y, double gemSize) {
        double r = gemSize * 0.2 * Math.sqrt(rng.nextDouble()), a = rng.nextDouble() * Math.PI * 2;
        return new int[] { (int) Math.round(x + r * Math.cos(a)), (int) Math.round(y + r * Math.sin(a)) };
    }

    /** Where the finger ends up when it lifts: usually where it landed, sometimes a pixel or two off. */
    public int[] wobble(int[] at) {
        if (rng.nextDouble() < 0.5) return at;
        return new int[] { at[0] + rng.nextInt(5) - 2, at[1] + rng.nextInt(5) - 2 };
    }

    double pace() { return pace; }

    /** Slowly move the pace toward a new target every 20-90 seconds. */
    void drift(long now) {
        if (now >= nextShiftAt) {
            target = PACE_MIN + rng.nextDouble() * (PACE_MAX - PACE_MIN);
            nextShiftAt = now + 20_000 + rng.nextInt(70_000);
        }
        double dt = lastUpdate == 0 ? 0 : Math.min(30_000, now - lastUpdate);
        pace += (target - pace) * Math.min(1.0, dt / 15_000.0);
        pace = Math.max(PACE_MIN, Math.min(PACE_MAX, pace));
        lastUpdate = now;
    }
}
