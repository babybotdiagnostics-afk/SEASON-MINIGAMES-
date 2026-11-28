package com.seasonminigames.bot;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.widget.TextView;

/**
 * "Tomb gold" look shared by the app screen and the floating window, matching Treasure Breaker
 * King: deep teal stone, gold trim and raised gold buttons that sink in when pressed.
 */
final class Look {
    private Look() { }

    /** A button color: top and bottom of the face gradient, the darker edge underneath, and the text. */
    static final class Tone {
        final int top, bottom, edge, text;
        Tone(int top, int bottom, int edge, int text) { this.top = top; this.bottom = bottom; this.edge = edge; this.text = text; }
    }

    /** Polished gold: the main action. */
    static final Tone GOLD = new Tone(0xFFFFD66B, 0xFFC98A12, 0xFF5E3B05, 0xFF3A2200);
    /** Turquoise stone: everyday buttons. */
    static final Tone TEAL = new Tone(0xFF2FA3A0, 0xFF155E63, 0xFF07282B, Color.WHITE);
    /** Ruby: Stop. */
    static final Tone RUBY = new Tone(0xFFE5484D, 0xFF8E1218, 0xFF3E0508, Color.WHITE);
    /** Dark stone: quiet buttons. */
    static final Tone STONE = new Tone(0xFF3A4A4C, 0xFF1C2627, 0xFF0A1011, 0xFFE6DCC4);

    static final int BG_TOP = 0xFF0F2A2E, BG_MID = 0xFF081619, BG_BOTTOM = 0xFF1E1407;
    static final int GOLD_LINE = 0xFFD9A441, GOLD_GLOW = 0xFFFFCF5C;
    static final int STONE_EDGE = 0xFF5B4A28, TEXT = 0xFFF1E9D6, MUTED = 0xFFA79F8C;

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    /** Raised button: a darker edge shows below the face; when pressed the face sinks onto the edge. */
    static Drawable button3d(Context c, Tone t, float radiusDp) {
        int depth = dp(c, 4), r = dp(c, radiusDp);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] { android.R.attr.state_pressed }, layers(c, t, r, depth, true));
        s.addState(new int[] { }, layers(c, t, r, depth, false));
        return s;
    }

    private static Drawable layers(Context c, Tone t, int r, int depth, boolean pressed) {
        GradientDrawable shadow = new GradientDrawable();
        shadow.setColor(0x77000000);
        shadow.setCornerRadius(r + dp(c, 1));
        GradientDrawable edge = new GradientDrawable();
        edge.setColor(t.edge);
        edge.setCornerRadius(r);
        GradientDrawable face = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            pressed ? new int[] { t.bottom, t.top } : new int[] { t.top, t.bottom });
        face.setCornerRadius(r);
        face.setStroke(dp(c, 1), 0x30FFFFFF);
        // Brushed-metal sheen across the top half of the face.
        GradientDrawable shine = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[] { pressed ? 0x0CFFFFFF : 0x38FFFFFF, 0x08FFFFFF, pressed ? 0x00FFFFFF : 0x18FFFFFF });
        shine.setCornerRadii(new float[] { r, r, r, r, 0, 0, 0, 0 });
        LayerDrawable ld = new LayerDrawable(new Drawable[] { shadow, edge, face, shine });
        int sink = pressed ? depth - dp(c, 1) : 0;
        ld.setLayerInset(0, 0, dp(c, 2), 0, 0);
        ld.setLayerInset(1, 0, dp(c, 1), 0, dp(c, 1));
        ld.setLayerInset(2, 0, sink, 0, depth - sink);
        ld.setLayerInset(3, dp(c, 2), sink + dp(c, 1), dp(c, 2), depth - sink + (int) (r * 0.9f));
        return ld;
    }

    /** Style a TextView as a 3D button. */
    static void style(TextView v, Tone t, float textSp, float radiusDp) {
        Context c = v.getContext();
        v.setBackground(button3d(c, t, radiusDp));
        v.setTextColor(t.text);
        v.setTextSize(textSp);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setLetterSpacing(0.03f);
        v.setGravity(Gravity.CENTER);
        v.setAllCaps(false);
        v.setPadding(dp(c, 8), 0, dp(c, 8), dp(c, 4));
        v.setShadowLayer(t.text == Color.WHITE ? 2.5f : 1f, 0f, t.text == Color.WHITE ? 1.5f : 1f, t.text == Color.WHITE ? 0x88000000 : 0x66FFF3C4);
        v.setClickable(true);
        v.setFocusable(true);
    }

    /** Screen background: deep teal fading to dark, with a warm sandstone tint at the bottom. */
    static Drawable screen() {
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] { BG_TOP, BG_MID, BG_BOTTOM });
    }

    /** Dark stone panel with a thin gold line along the top. */
    static Drawable card(Context c, float radiusDp, int alpha) {
        int r = dp(c, radiusDp);
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] { withAlpha(0xFF1D3A3D, alpha), withAlpha(0xFF0E1C1E, alpha) });
        base.setCornerRadius(r);
        base.setStroke(dp(c, 1), STONE_EDGE);
        GradientDrawable sheen = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[] { 0x16FFFFFF, 0x00FFFFFF, 0x0AFFFFFF, 0x00FFFFFF });
        sheen.setCornerRadius(r);
        GradientDrawable gold = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            new int[] { 0x00D9A441, GOLD_LINE, 0xFFFFE08A, GOLD_LINE, 0x00D9A441 });
        LayerDrawable ld = new LayerDrawable(new Drawable[] { base, sheen, gold });
        ld.setLayerGravity(2, Gravity.TOP | Gravity.FILL_HORIZONTAL);
        ld.setLayerHeight(2, dp(c, 2));
        ld.setLayerInset(2, r, dp(c, 1), r, 0);
        return ld;
    }

    static GradientDrawable pill(Context c, int fill, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(c, 50));
        d.setStroke(dp(c, 1), stroke);
        return d;
    }

    static int withAlpha(int color, int alpha) { return (alpha << 24) | (color & 0x00FFFFFF); }
}
