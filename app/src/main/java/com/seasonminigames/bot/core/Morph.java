package com.seasonminigames.bot.core;

/** Small image helpers on yes/no masks: grow, shrink and distance-to-edge. */
final class Morph {
    private Morph() { }

    static boolean[] dilate(boolean[] m, int w, int h, int r) { return filter(m, w, h, r, true); }
    static boolean[] erode(boolean[] m, int w, int h, int r) { return filter(m, w, h, r, false); }

    /** Fill small holes and cracks (gem facets). */
    static boolean[] close(boolean[] m, int w, int h, int r) { return erode(dilate(m, w, h, r), w, h, r); }
    /** Remove specks and thin strokes. */
    static boolean[] open(boolean[] m, int w, int h, int r) { return dilate(erode(m, w, h, r), w, h, r); }

    /** Square window, done as a row pass then a column pass. any=true grows, any=false shrinks. */
    private static boolean[] filter(boolean[] m, int w, int h, int r, boolean any) {
        boolean[] tmp = new boolean[w * h], out = new boolean[w * h];
        for (int y = 0; y < h; y++) {
            int row = y * w, run = 0;
            // count of set pixels in the sliding window [x-r, x+r]
            for (int x = 0; x <= Math.min(w - 1, r); x++) if (m[row + x]) run++;
            for (int x = 0; x < w; x++) {
                int span = Math.min(w - 1, x + r) - Math.max(0, x - r) + 1;
                tmp[row + x] = any ? run > 0 : run == span;
                int add = x + r + 1, drop = x - r;
                if (add < w && m[row + add]) run++;
                if (drop >= 0 && m[row + drop]) run--;
            }
        }
        for (int x = 0; x < w; x++) {
            int run = 0;
            for (int y = 0; y <= Math.min(h - 1, r); y++) if (tmp[y * w + x]) run++;
            for (int y = 0; y < h; y++) {
                int span = Math.min(h - 1, y + r) - Math.max(0, y - r) + 1;
                out[y * w + x] = any ? run > 0 : run == span;
                int add = y + r + 1, drop = y - r;
                if (add < h && tmp[add * w + x]) run++;
                if (drop >= 0 && tmp[drop * w + x]) run--;
            }
        }
        return out;
    }

    /**
     * Chamfer distance (3-4 weights) from each set pixel to the nearest unset pixel or the edge.
     * Values are about 3x the distance in pixels.
     */
    static int[] distance(boolean[] m, int w, int h) {
        final int INF = 1 << 28;
        int[] d = new int[w * h];
        for (int i = 0; i < d.length; i++) d[i] = m[i] ? INF : 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                if (d[i] == 0) continue;
                int v = d[i];
                v = Math.min(v, x > 0 ? d[i - 1] + 3 : 3);
                v = Math.min(v, y > 0 ? d[i - w] + 3 : 3);
                v = Math.min(v, x > 0 && y > 0 ? d[i - w - 1] + 4 : 4);
                v = Math.min(v, x < w - 1 && y > 0 ? d[i - w + 1] + 4 : 4);
                d[i] = v;
            }
        }
        for (int y = h - 1; y >= 0; y--) {
            for (int x = w - 1; x >= 0; x--) {
                int i = y * w + x;
                if (d[i] == 0) continue;
                int v = d[i];
                v = Math.min(v, x < w - 1 ? d[i + 1] + 3 : 3);
                v = Math.min(v, y < h - 1 ? d[i + w] + 3 : 3);
                v = Math.min(v, x < w - 1 && y < h - 1 ? d[i + w + 1] + 4 : 4);
                v = Math.min(v, x > 0 && y < h - 1 ? d[i + w - 1] + 4 : 4);
                d[i] = v;
            }
        }
        return d;
    }
}
