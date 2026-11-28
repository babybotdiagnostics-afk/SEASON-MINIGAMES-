package com.seasonminigames.bot.core;

/** One gem on the Treasure Breaker King board, in full-screen pixel coordinates. */
public final class Gem {
    /** The five gem colors. UNIVERSAL is the rainbow bomb that links with any color. */
    public enum Color {
        RED, YELLOW, GREEN, BLUE, PURPLE, UNIVERSAL;
        public static final Color[] PLAIN = { RED, YELLOW, GREEN, BLUE, PURPLE };
    }

    public final int x, y;
    public final Color color;
    /** A Color Bomb (or, with color UNIVERSAL, a Universal Bomb). */
    public final boolean bomb;

    public Gem(int x, int y, Color color, boolean bomb) {
        this.x = x; this.y = y; this.color = color; this.bomb = bomb;
    }

    public boolean universal() { return color == Color.UNIVERSAL; }

    public double dist(Gem o) { return Math.hypot(x - o.x, y - o.y); }

    @Override public String toString() {
        return (bomb ? (universal() ? "U*" : color.name().charAt(0) + "*") : String.valueOf(color.name().charAt(0)))
            + "(" + x + "," + y + ")";
    }
}
