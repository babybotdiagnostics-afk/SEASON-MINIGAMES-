package com.seasonminigames.bot.core;

/** A screenshot as packed ARGB pixels (same layout as android.graphics.Bitmap#getPixels). */
public final class Frame {
    public final int w, h;
    public final int[] px;

    public Frame(int w, int h, int[] px) {
        this.w = w; this.h = h; this.px = px;
    }

    /** Area-averaged downscale to the given size. */
    public Frame scaled(int tw, int th) {
        int[] out = new int[tw * th];
        for (int y = 0; y < th; y++) {
            int sy0 = (int) ((long) y * h / th), sy1 = Math.max(sy0 + 1, (int) ((long) (y + 1) * h / th));
            for (int x = 0; x < tw; x++) {
                int sx0 = (int) ((long) x * w / tw), sx1 = Math.max(sx0 + 1, (int) ((long) (x + 1) * w / tw));
                long r = 0, g = 0, b = 0; int n = 0;
                // Sample at most a 4x4 grid inside the source block; plenty for icon detection.
                int stepY = Math.max(1, (sy1 - sy0) / 4), stepX = Math.max(1, (sx1 - sx0) / 4);
                for (int yy = sy0; yy < sy1; yy += stepY) {
                    int row = yy * w;
                    for (int xx = sx0; xx < sx1; xx += stepX) {
                        int c = px[row + xx];
                        r += (c >> 16) & 255; g += (c >> 8) & 255; b += c & 255; n++;
                    }
                }
                out[y * tw + x] = 0xFF000000 | ((int) (r / n) << 16) | ((int) (g / n) << 8) | (int) (b / n);
            }
        }
        return new Frame(tw, th, out);
    }
}
