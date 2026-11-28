package com.seasonminigames.bot.core;

import java.util.Random;

/**
 * Human-looking timing and tap spots: every wait is a little different, the overall speed drifts
 * slowly between quicker and slower stretches, and taps land anywhere near the middle of the gem,
 * never on the same pixel twice.
 */
public final class Pace {
    static final double PACE_MIN = 0.8, PACE_MAX = 1.35;

    private final Random rng;
    private double pace = 1.0, target = 1.0;
    private long nextShiftAt, lastUpdate;

    public Pace(Random rng) { this.rng = rng; }

    /** Wait after the board settles before tapping (a person spotting the move), in ms. */
    public long thinkMs(long now) {
        drift(now);
        double v = 380 * Math.exp(rng.nextGaussian() * 0.35) * pace;
        if (rng.nextDouble() < 0.04) v += 300 + rng.nextDouble() * 700;   // the odd longer look
        return Math.max(120, Math.min(2500, Math.round(v)));
    }

    /** How long the finger stays down. */
    public long pressMs() { return 50 + rng.nextInt(70); }

    /** A spot inside the gem: up to a fifth of a gem width from its middle. */
    public int[] near(int x, int y, double gemSize) {
        double r = gemSize * 0.2 * Math.sqrt(rng.nextDouble()), a = rng.nextDouble() * Math.PI * 2;
        return new int[] { (int) Math.round(x + r * Math.cos(a)), (int) Math.round(y + r * Math.sin(a)) };
    }

    double pace() { return pace; }

    /** Slowly move the pace toward a new target every 30-120 seconds. */
    void drift(long now) {
        if (now >= nextShiftAt) {
            target = PACE_MIN + rng.nextDouble() * (PACE_MAX - PACE_MIN);
            nextShiftAt = now + 30_000 + rng.nextInt(90_000);
        }
        double dt = lastUpdate == 0 ? 0 : Math.min(30_000, now - lastUpdate);
        pace += (target - pace) * Math.min(1.0, dt / 20_000.0);
        pace = Math.max(PACE_MIN, Math.min(PACE_MAX, pace));
        lastUpdate = now;
    }
}
