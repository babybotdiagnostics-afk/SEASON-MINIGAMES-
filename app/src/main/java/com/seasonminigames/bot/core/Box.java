package com.seasonminigames.bot.core;

/** Plain rectangle so the decision logic has no Android dependencies and can be tested on a PC. */
public final class Box {
    public final int left, top, right, bottom;

    public Box(int left, int top, int right, int bottom) {
        this.left = left; this.top = top; this.right = right; this.bottom = bottom;
    }

    public int width() { return right - left; }
    public int height() { return bottom - top; }
    public int centerX() { return (left + right) / 2; }
    public int centerY() { return (top + bottom) / 2; }

    public boolean intersects(Box o) {
        return left < o.right && o.left < right && top < o.bottom && o.top < bottom;
    }

    public boolean contains(int x, int y) {
        return x >= left && x < right && y >= top && y < bottom;
    }

    public Box grow(int dx, int dy) {
        return new Box(left - dx, top - dy, right + dx, bottom + dy);
    }

    @Override public String toString() {
        return "[" + left + "," + top + " " + right + "," + bottom + "]";
    }
}
