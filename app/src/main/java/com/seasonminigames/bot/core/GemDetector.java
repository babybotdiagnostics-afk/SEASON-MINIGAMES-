package com.seasonminigames.bot.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Finds the Treasure Breaker King board on a screenshot and every gem on it.
 *
 * How it works (tuned on Brian's screen recordings, 1080x2340):
 *  1. The inside of the board is a dark teal; the area around it is brown stone. The board is the
 *     box where that dark teal shows up.
 *  2. Each pixel inside the board is sorted into red / yellow / green / blue / purple by its hue.
 *  3. For each color, a distance map says how deep inside a colored blob every pixel is. Gem
 *     centers are the deepest points, at least ~0.7 gem widths apart. Thin things such as the
 *     yellow "COMBO!" lettering are never deep enough to count.
 *  4. Bombs have a pale emblem in the middle. A bomb whose rim mixes several colors is the
 *     rainbow Universal Bomb.
 *
 * Everything runs on a copy shrunk to {@link #WORK_WIDTH} pixels wide, then is scaled back up.
 */
public final class GemDetector {
    public static final int WORK_WIDTH = 540;
    /** About this many gem widths fit across the board. */
    public static final double GEMS_ACROSS = 8.8;

    static final int BG = 5, NONE = -1;

    /** Result of one look at the screen. */
    public static final class Result {
        /** Board inside, full-screen pixels; null when no board is on screen. */
        public final Box board;
        /** Gem width in full-screen pixels. */
        public final double gemSize;
        public final List<Gem> gems;

        Result(Box board, double gemSize, List<Gem> gems) {
            this.board = board; this.gemSize = gemSize; this.gems = gems;
        }

        public boolean found() { return board != null; }
    }

    /**
     * @param exclude screen areas to ignore (the floating window); may be null
     */
    public Result detect(Frame full, List<Box> exclude) {
        double s = full.w > WORK_WIDTH ? full.w / (double) WORK_WIDTH : 1.0;
        Frame f = s > 1.0 ? full.scaled(WORK_WIDTH, (int) Math.round(full.h / s)) : full;
        int w = f.w, h = f.h;

        byte[] cls = new byte[w * h];
        boolean[] pale = new boolean[w * h];
        classify(f, cls, pale);

        Box b = findBoard(cls, w, h);
        if (b == null) return new Result(null, 0, new ArrayList<>());
        double d = b.width() / GEMS_ACROSS;

        List<Gem> found = new ArrayList<>();
        int r = Math.max(1, (int) Math.round(d * 0.06));
        for (int c = 0; c < 5; c++) {
            int bw = b.width(), bh = b.height();
            boolean[] m = new boolean[bw * bh];
            for (int y = 0; y < bh; y++) {
                int row = (y + b.top) * w + b.left;
                for (int x = 0; x < bw; x++) m[y * bw + x] = cls[row + x] == c;
            }
            m = Morph.close(m, bw, bh, r);
            m = Morph.open(m, bw, bh, r);
            int[] dt = Morph.distance(m, bw, bh);   // in thirds of a pixel
            for (int[] p : peaks(dt, bw, bh, d * 0.27 * 3, d * 0.7)) {
                int gx = p[0] + b.left, gy = p[1] + b.top;
                found.add(new Gem(gx, gy, Gem.Color.PLAIN[c], false));
            }
        }

        // Bombs and the Universal Bomb.
        List<Gem> out = new ArrayList<>();
        for (Gem g : found) {
            double paleShare = share(pale, w, h, g.x, g.y, d * 0.22);
            if (paleShare <= 0.15) { out.add(g); continue; }
            boolean rainbow = isRainbow(cls, w, h, g.x, g.y, d);
            out.add(new Gem(g.x, g.y, rainbow ? Gem.Color.UNIVERSAL : g.color, true));
        }
        out = mergeUniversal(out, d * 0.65);

        // Back to full-screen pixels, and drop anything under the floating window.
        List<Gem> gems = new ArrayList<>();
        for (Gem g : out) {
            int x = (int) Math.round((g.x + 0.5) * s), y = (int) Math.round((g.y + 0.5) * s);
            boolean hidden = false;
            if (exclude != null) for (Box e : exclude) if (e.contains(x, y)) hidden = true;
            if (!hidden) gems.add(new Gem(x, y, g.color, g.bomb));
        }
        Box board = new Box((int) Math.round(b.left * s), (int) Math.round(b.top * s),
            (int) Math.round(b.right * s), (int) Math.round(b.bottom * s));
        return new Result(board, d * s, gems);
    }

    // ------------------------------------------------------------------ pixels

    /** Hue 0-360, saturation and value 0-255, same scale as the tuning (OpenCV hue x2). */
    static void classify(Frame f, byte[] cls, boolean[] pale) {
        int[] px = f.px;
        for (int i = 0; i < px.length; i++) {
            int c = px[i];
            int r = (c >> 16) & 255, g = (c >> 8) & 255, bl = c & 255;
            int max = Math.max(r, Math.max(g, bl)), min = Math.min(r, Math.min(g, bl));
            int v = max;
            int sat = max == 0 ? 0 : (max - min) * 255 / max;
            double hue;
            if (max == min) hue = 0;
            else if (max == r) hue = 60.0 * (g - bl) / (max - min);
            else if (max == g) hue = 120.0 + 60.0 * (bl - r) / (max - min);
            else hue = 240.0 + 60.0 * (r - g) / (max - min);
            if (hue < 0) hue += 360;
            pale[i] = sat < 110 && v > 150;
            cls[i] = (byte) hueClass(hue, sat, v);
        }
    }

    static int hueClass(double hue, int sat, int v) {
        if (sat > 120 && v < 80 && v > 8 && hue >= 170 && hue <= 230) return BG;
        if (sat <= 50 || v <= 95) return NONE;
        if (hue <= 18 || hue >= 336) return 0;            // red
        if (hue >= 28 && hue <= 68) return 1;             // yellow
        if (hue >= 76 && hue <= 170) return 2;            // green
        if (hue >= 176 && hue <= 236) return 3;           // blue
        if (hue >= 244 && hue <= 330) return 4;           // purple
        return NONE;
    }

    /** The board is where the dark teal background shows; null if it isn't on screen. */
    static Box findBoard(byte[] cls, int w, int h) {
        int y0 = (int) (h * 0.15), y1 = (int) (h * 0.75);
        int left = -1, right = -1;
        for (int x = 0; x < w; x++) {
            int n = 0;
            for (int y = y0; y < y1; y++) if (cls[y * w + x] == BG) n++;
            if (n > 0.06 * (y1 - y0)) { if (left < 0) left = x; right = x; }
        }
        if (left < 0 || right - left < w * 0.5) return null;
        int gap = Math.max(4, (int) Math.round(25.0 * w / 1080));
        int bestTop = -1, bestBottom = -1, runTop = -1, last = -1;
        for (int y = 0; y < h; y++) {
            int n = 0;
            for (int x = left; x <= right; x++) if (cls[y * w + x] == BG) n++;
            if (n > 0.06 * (right - left + 1)) {
                if (runTop < 0 || y - last > gap) runTop = y;
                last = y;
                if (last - runTop > bestBottom - bestTop) { bestTop = runTop; bestBottom = last; }
            }
        }
        if (bestTop < 0) return null;
        Box b = new Box(left, bestTop, right + 1, bestBottom + 1);
        if (b.height() < b.width() * 0.8 || b.height() > b.width() * 1.8) return null;
        return b;
    }

    /** Deepest points of the distance map, strongest first, kept apart by minSep pixels. */
    static List<int[]> peaks(int[] dt, int w, int h, double minDepth, double minSep) {
        int max = 0;
        for (int v : dt) if (v > max) max = v;
        int lo = (int) Math.ceil(minDepth);
        List<int[]> picked = new ArrayList<>();
        if (max < lo) return picked;
        // Bucket pixels by depth so we can go from deepest to shallowest without a full sort.
        int[] count = new int[max + 2];
        for (int v : dt) if (v >= lo) count[v]++;
        int[] start = new int[max + 2];
        int acc = 0;
        for (int v = max; v >= lo; v--) { start[v] = acc; acc += count[v]; }
        int[] order = new int[acc];
        int[] fill = start.clone();
        for (int i = 0; i < dt.length; i++) if (dt[i] >= lo) order[fill[dt[i]]++] = i;
        double sep2 = minSep * minSep;
        for (int i : order) {
            int x = i % w, y = i / w;
            boolean ok = true;
            for (int[] p : picked) {
                double dx = p[0] - x, dy = p[1] - y;
                if (dx * dx + dy * dy < sep2) { ok = false; break; }
            }
            if (ok) picked.add(new int[] { x, y });
        }
        return picked;
    }

    static double share(boolean[] m, int w, int h, int cx, int cy, double half) {
        int r = (int) Math.round(half), n = 0, k = 0;
        for (int y = Math.max(0, cy - r); y < Math.min(h, cy + r); y++)
            for (int x = Math.max(0, cx - r); x < Math.min(w, cx + r); x++) { n++; if (m[y * w + x]) k++; }
        return n == 0 ? 0 : k / (double) n;
    }

    /** A rim made of several gem colors = the rainbow Universal Bomb. */
    static boolean isRainbow(byte[] cls, int w, int h, int cx, int cy, double d) {
        int[] hist = new int[5];
        int total = 0;
        double r0 = d * 0.28, r1 = d * 0.55;
        int r = (int) Math.ceil(r1);
        for (int y = Math.max(0, cy - r); y < Math.min(h, cy + r + 1); y++)
            for (int x = Math.max(0, cx - r); x < Math.min(w, cx + r + 1); x++) {
                double dd = Math.hypot(x - cx, y - cy);
                if (dd < r0 || dd > r1) continue;
                int c = cls[y * w + x];
                if (c >= 0 && c < 5) { hist[c]++; total++; }
            }
        if (total < 20) return false;
        int top = 0;
        for (int v : hist) top = Math.max(top, v);
        return top < total * 0.55;
    }

    /** A Universal Bomb can show up as two or three gems of different colors; keep one. */
    static List<Gem> mergeUniversal(List<Gem> in, double within) {
        List<Gem> out = new ArrayList<>();
        for (Gem g : in) {
            boolean absorbed = false;
            for (Gem u : in) {
                if (u != g && u.universal() && !g.universal() && g.dist(u) < within) absorbed = true;
            }
            if (g.universal()) {
                for (Gem o : out) if (o.universal() && o.dist(g) < within) absorbed = true;
            }
            if (!absorbed) out.add(g);
        }
        return out;
    }
}
