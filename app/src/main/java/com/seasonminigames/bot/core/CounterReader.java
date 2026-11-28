package com.seasonminigames.bot.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads the moves counter (the "👆 50" box above the board, top right) straight from the pixels.
 *
 * The digits are a brush font that general text readers get wrong, so this compares each digit
 * with shapes taken from Brian's recording, where the counter runs 50 → 32 and shows every digit.
 * The digits are pale blue on strong teal, so "pale" pixels are the digit.
 */
public final class CounterReader {
    /** The counter box is resampled to this size first, so any phone looks the same. */
    static final int CW = 110, CH = 90;
    /** Each digit is compared at this size. */
    static final int GW = 16, GH = 24;

    /** A reading: the number, and how sure (0 = guess, 1 = certain). */
    public static final class Reading {
        public final int value;
        public final double confidence;
        Reading(int value, double confidence) { this.value = value; this.confidence = confidence; }
        public boolean ok() { return value >= 0 && confidence >= 0.25; }
        @Override public String toString() { return value + String.format(java.util.Locale.US, " (%.2f)", confidence); }
    }

    /** Where the counter digits are, from the board's position (measured on 1080x2340). */
    public static Box digitsBox(Box board) {
        int bw = board.width();
        return new Box(board.right - (int) Math.round(bw * 0.0276), board.top - (int) Math.round(bw * 0.1885),
            board.right + (int) Math.round(bw * 0.0989), board.top - (int) Math.round(bw * 0.0851));
    }

    public Reading read(Frame f, Box board) {
        boolean[] m = mask(f, digitsBox(board));
        List<int[]> spans = digitSpans(m);
        if (spans.isEmpty() || spans.size() > 2) return new Reading(-1, 0);
        int value = 0;
        double conf = 1;
        for (int[] s : spans) {
            double[] g = grid(m, s[0], s[1]);
            if (g == null) return new Reading(-1, 0);
            double best = Double.MAX_VALUE, second = Double.MAX_VALUE;
            int digit = -1;
            for (int d = 0; d < 10; d++) {
                double e = distance(g, TEMPLATES[d]);
                if (e < best) { second = best; best = e; digit = d; }
                else if (e < second) second = e;
            }
            value = value * 10 + digit;
            conf = Math.min(conf, second <= 0 ? 0 : (second - best) / second);
        }
        return new Reading(value, conf);
    }

    /** Pale pixels inside the counter box, resampled to CW x CH. */
    static boolean[] mask(Frame f, Box b) {
        boolean[] m = new boolean[CW * CH];
        for (int y = 0; y < CH; y++) {
            int sy = b.top + (int) ((y + 0.5) * b.height() / CH);
            for (int x = 0; x < CW; x++) {
                int sx = b.left + (int) ((x + 0.5) * b.width() / CW);
                if (sx < 0 || sy < 0 || sx >= f.w || sy >= f.h) continue;
                int c = f.px[sy * f.w + sx];
                int r = (c >> 16) & 255, g = (c >> 8) & 255, bl = c & 255;
                int max = Math.max(r, Math.max(g, bl)), min = Math.min(r, Math.min(g, bl));
                int sat = max == 0 ? 0 : (max - min) * 255 / max;
                m[y * CW + x] = sat < 170 && max > 100;
            }
        }
        return m;
    }

    /** Left/right columns of each digit. Two touching digits are split at the thinnest column. */
    static List<int[]> digitSpans(boolean[] m) {
        int[] col = new int[CW];
        for (int y = 0; y < CH; y++) for (int x = 0; x < CW; x++) if (m[y * CW + x]) col[x]++;
        List<int[]> runs = new ArrayList<>();
        int start = -1, lastOn = -10;
        for (int x = 0; x < CW; x++) {
            if (col[x] >= 2) {
                if (start < 0 || x - lastOn > 3) {
                    if (start >= 0) runs.add(new int[] { start, lastOn });
                    start = x;
                }
                lastOn = x;
            }
        }
        if (start >= 0) runs.add(new int[] { start, lastOn });
        // Drop specks and digit-sized blobs that are too faint to be a digit.
        List<int[]> out = new ArrayList<>();
        for (int[] r : runs) {
            int ink = 0;
            for (int x = r[0]; x <= r[1]; x++) ink += col[x];
            if (r[1] - r[0] + 1 >= 5 && ink >= 60) out.add(r);
        }
        // A single wide blob is two digits touching: split at the thinnest column near the middle.
        if (out.size() == 1 && out.get(0)[1] - out.get(0)[0] + 1 > 52) {
            int[] r = out.get(0);
            int w = r[1] - r[0] + 1, cut = -1, low = Integer.MAX_VALUE;
            for (int x = r[0] + w / 3; x <= r[1] - w / 3; x++) if (col[x] < low) { low = col[x]; cut = x; }
            out.clear();
            out.add(new int[] { r[0], cut - 1 });
            out.add(new int[] { cut + 1, r[1] });
        }
        return out;
    }

    /** The digit between columns x0..x1, cropped to its ink and shrunk to GW x GH (share of ink per cell). */
    static double[] grid(boolean[] m, int x0, int x1) {
        int y0 = -1, y1 = -1;
        for (int y = 0; y < CH; y++) {
            for (int x = x0; x <= x1; x++) if (m[y * CW + x]) { if (y0 < 0) y0 = y; y1 = y; break; }
        }
        if (y0 < 0 || y1 - y0 < 15) return null;
        double[] g = new double[GW * GH];
        int w = x1 - x0 + 1, h = y1 - y0 + 1;
        for (int gy = 0; gy < GH; gy++) {
            int ya = y0 + gy * h / GH, yb = Math.max(ya + 1, y0 + (gy + 1) * h / GH);
            for (int gx = 0; gx < GW; gx++) {
                int xa = x0 + gx * w / GW, xb = Math.max(xa + 1, x0 + (gx + 1) * w / GW);
                int n = 0, k = 0;
                for (int y = ya; y < yb; y++) for (int x = xa; x < xb; x++) { n++; if (m[y * CW + x]) k++; }
                g[gy * GW + gx] = n == 0 ? 0 : k / (double) n;
            }
        }
        return g;
    }

    static double distance(double[] a, double[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) s += Math.abs(a[i] - b[i]);
        return s;
    }

    static double[][] decode(String[] rows) {
        double[][] t = new double[rows.length][];
        for (int d = 0; d < rows.length; d++) {
            t[d] = new double[GW * GH];
            for (int i = 0; i < GW * GH; i++) t[d][i] = (rows[d].charAt(i) - '0') / 9.0;
        }
        return t;
    }

    /** Average shape of each digit 0-9 from the recording (GW x GH cells, ink 0-9). Made by CounterTrainer. */
    static final double[][] TEMPLATES = decode(new String[] {
        TemplateData.D0, TemplateData.D1, TemplateData.D2, TemplateData.D3, TemplateData.D4,
        TemplateData.D5, TemplateData.D6, TemplateData.D7, TemplateData.D8, TemplateData.D9,
    });
}
