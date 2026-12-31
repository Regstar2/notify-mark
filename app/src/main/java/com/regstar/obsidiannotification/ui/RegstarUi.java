package com.regstar.obsidiannotification.ui;

import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.widget.TextView;

import com.regstar.obsidiannotification.R;

/** Regstar 1.3.0 for platform Views. Uses the system sans-serif fallback. */
final class RegstarUi {
    private RegstarUi() {}

    static int radius(int requested) {
        if (requested <= 4) return requested;
        return requested <= 10 ? 8 : 12;
    }

    static void type(TextView view, int size) {
        int sp = size <= 12 ? 12 : size <= 15 ? 14 : size <= 17 ? 16
                : size <= 22 ? 20 : size <= 28 ? 28 : size <= 32 ? 32 : 40;
        view.setTextSize(sp);
        int height = sp == 12 ? 16 : sp == 14 ? 20 : sp + 8;
        float px = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,
                height, view.getResources().getDisplayMetrics());
        view.setLineSpacing(Math.max(0, px - view.getPaint().getFontSpacing()), 1f);
    }

    static void feedback(View view) {
        float dp = view.getResources().getDisplayMetrics().density;
        StateListDrawable states = new StateListDrawable();
        GradientDrawable focus = new GradientDrawable();
        focus.setCornerRadius(8 * dp);
        focus.setStroke(Math.round(2 * dp), view.getContext().getColor(R.color.accent));
        states.addState(new int[]{android.R.attr.state_focused}, focus);
        states.addState(new int[]{android.R.attr.state_pressed}, layer(view, R.color.control_pressed, dp));
        states.addState(new int[]{android.R.attr.state_hovered}, layer(view, R.color.control_hover, dp));
        view.setForeground(states);
        view.setStateListAnimator(null);
        view.setElevation(0);
    }

    private static GradientDrawable layer(View view, int color, float dp) {
        GradientDrawable layer = new GradientDrawable();
        layer.setCornerRadius(8 * dp);
        layer.setColor(view.getContext().getColor(color));
        return layer;
    }
}
