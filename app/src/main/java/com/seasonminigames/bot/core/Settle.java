package com.seasonminigames.bot.core;

/**
 * Tells when the gems have stopped falling. Each screenshot of the board is shrunk to a tiny
 * gray thumbnail; when a few in a row barely differ, the board has settled and it's safe to look.
 */
public final class Settle {
    public static final int TW = 48, TH = 60;
    /** Average brightness change (0-255) below which two thumbnails count as "the same". */
    public static double stillBelow = 2.2;
    /** How many same-looking screenshots in a row mean "settled". */
    public static int needed = 2;

    private int[] last;
    private int still;
    private double lastDiff = -1;

    public void reset() { last = null; still = 0; lastDiff = -1; }

    /** Feed the latest screenshot; returns true once the board has been still long enough. */
    public boolean feed(Frame full, Box board) {
        int[] t = thumb(full, board);
        if (last != null && last.length == t.length) {
            lastDiff = diff(last, t);
            still = lastDiff < stillBelow ? still + 1 : 0;
        } else {
            still = 0;
        }
        last = t;
        return still >= needed;
    }

    public double lastDiff() { return lastDiff; }

    /** Change between this screenshot and the one fed before, without updating anything. */
    public double peekDiff(Frame full, Box board) {
        if (last == null) return Double.MAX_VALUE;
        int[] t = thumb(full, board);
        return t.length == last.length ? diff(last, t) : Double.MAX_VALUE;
    }

    static int[] thumb(Frame f, Box b) {
        int[] out = new int[TW * TH];
        int bw = Math.max(1, b.width()), bh = Math.max(1, b.height());
        for (int y = 0; y < TH; y++) {
            int y0 = b.top + y * bh / TH, y1 = Math.max(y0 + 1, b.top + (y + 1) * bh / TH);
            for (int x = 0; x < TW; x++) {
                int x0 = b.left + x * bw / TW, x1 = Math.max(x0 + 1, b.left + (x + 1) * bw / TW);
                long sum = 0; int n = 0;
                int sy = Math.max(1, (y1 - y0) / 4), sx = Math.max(1, (x1 - x0) / 4);
                for (int yy = y0; yy < y1 && yy < f.h; yy += sy)
                    for (int xx = x0; xx < x1 && xx < f.w; xx += sx) {
                        int c = f.px[yy * f.w + xx];
                        sum += ((c >> 16) & 255) * 3 + ((c >> 8) & 255) * 6 + (c & 255);
                        n++;
                    }
                out[y * TW + x] = n == 0 ? 0 : (int) (sum / (10L * n));
            }
        }
        return out;
    }

    static double diff(int[] a, int[] b) {
        long s = 0;
        for (int i = 0; i < a.length; i++) s += Math.abs(a[i] - b[i]);
        return s / (double) a.length;
    }
}
