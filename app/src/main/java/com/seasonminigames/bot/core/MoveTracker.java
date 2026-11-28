package com.seasonminigames.bot.core;

import java.util.ArrayDeque;

/** Recent, verified move results for one strategy. Kept independently from the game's score history. */
public final class MoveTracker {
    private static final int MAX_SAMPLES = 300;
    private static final int MIN_SAMPLES_PER_GROUP = 8;
    private static final int PRIOR_SAMPLES = 12;

    private record Sample(int actual, int predicted, int chain, int bombs, int created, int movesLeft) {
        int group() { return Math.min(bombs, 2); }

        int residual() {
            int cap = bombs == 0 ? 12 : 36;
            return Math.max(-cap, Math.min(cap, actual - predicted));
        }
    }

    private final ArrayDeque<Sample> recent = new ArrayDeque<>();
    private final int[] counts = new int[3];
    private final int[] residuals = new int[3];
    private int actualTotal, predictedTotal;
    private long revision;

    public MoveTracker(String saved) {
        if (saved.isEmpty()) return;
        for (String line : saved.split("\n")) {
            String[] values = line.split(",");
            if (values.length != 6) continue;
            try {
                record(Integer.parseInt(values[0]), Integer.parseInt(values[1]),
                    Integer.parseInt(values[2]), Integer.parseInt(values[3]),
                    Integer.parseInt(values[4]), Integer.parseInt(values[5]));
            } catch (NumberFormatException ignored) {
                // Keep the rest if one saved row is corrupt.
            }
        }
    }

    public void record(int actual, int predicted, int chain, int bombs, int created, int movesLeft) {
        if (actual <= 0 || actual > 10_000 || predicted <= 0 || predicted > 1000
            || chain < 1 || chain > predicted || bombs < 0 || bombs > predicted
            || created < 0 || created > 2 || movesLeft < 1 || movesLeft > 99) return;

        if (recent.size() == MAX_SAMPLES) addTotals(recent.removeFirst(), -1);
        Sample sample = new Sample(actual, predicted, chain, bombs, created, movesLeft);
        recent.addLast(sample);
        addTotals(sample, 1);
        revision++;
    }

    private void addTotals(Sample sample, int direction) {
        int group = sample.group();
        counts[group] += direction;
        residuals[group] += direction * sample.residual();
        actualTotal += direction * sample.actual();
        predictedTotal += direction * sample.predicted();
    }

    double estimate(int predicted, int bombs) {
        int group = Math.min(bombs, 2);
        if (counts[group] < MIN_SAMPLES_PER_GROUP) return predicted;
        double correction = residuals[group] / (double) (counts[group] + PRIOR_SAMPLES);
        double cap = Math.min(12, predicted * 0.35);
        return predicted + Math.max(-cap, Math.min(cap, correction));
    }

    public int size() { return recent.size(); }
    public long revision() { return revision; }
    public double averageActual() { return recent.isEmpty() ? 0 : actualTotal / (double) recent.size(); }
    public double averagePredicted() { return recent.isEmpty() ? 0 : predictedTotal / (double) recent.size(); }

    public String encode() {
        StringBuilder rows = new StringBuilder();
        for (Sample sample : recent) {
            rows.append(sample.actual()).append(',').append(sample.predicted()).append(',')
                .append(sample.chain()).append(',').append(sample.bombs()).append(',')
                .append(sample.created()).append(',').append(sample.movesLeft()).append('\n');
        }
        return rows.toString();
    }
}
