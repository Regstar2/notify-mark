package com.regstar.obsidiannotification.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import com.regstar.obsidiannotification.R;

final class DashboardViews extends ScreenViews {

    DashboardViews(Context context) {
        super(context);
    }

    GradientDrawable createCardBackground() {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(context.getColor(R.color.card_background));
        drawable.setCornerRadius(dp(8));
        drawable.setStroke(dp(1), context.getColor(R.color.card_stroke));
        return drawable;
    }

    LinearLayout createCardContainer() {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(createCardBackground());
        return card;
    }

    ImageButton createIconButton(int iconRes, String description) {
        ImageButton button = new ImageButton(context);
        button.setImageResource(iconRes);
        button.setContentDescription(description);
        button.setColorFilter(context.getColor(R.color.text_primary));
        button.setPadding(dp(10), dp(10), dp(10), dp(10));
        button.setBackground(createRoundedBackground(
                context.getColor(R.color.icon_button_background),
                0,
                8
        ));
        RegstarUi.feedback(button);
        return button;
    }

    ImageButton createPlainIconButton(int iconRes, String description) {
        ImageButton button = new ImageButton(context);
        button.setImageResource(iconRes);
        button.setContentDescription(description);
        button.setColorFilter(context.getColor(R.color.text_secondary));
        button.setPadding(dp(9), dp(9), dp(9), dp(9));
        button.setBackground(createRoundedBackground(Color.TRANSPARENT, 0, 8));
        RegstarUi.feedback(button);
        return button;
    }

    GradientDrawable createCircleBackground(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        return drawable;
    }

    GradientDrawable createTopRoundedBackground(int color, int strokeColor, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        float radius = dp(RegstarUi.radius(radiusDp));
        drawable.setCornerRadii(new float[]{
                radius, radius,
                radius, radius,
                0f, 0f,
                0f, 0f
        });
        if (strokeColor != 0) {
            drawable.setStroke(dp(1), strokeColor);
        }
        return drawable;
    }

    GradientDrawable createRightRoundedBackground(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        float radius = dp(RegstarUi.radius(radiusDp));
        drawable.setCornerRadii(new float[]{
                0f, 0f,
                radius, radius,
                radius, radius,
                0f, 0f
        });
        return drawable;
    }

    void wrapTaskTitle(android.widget.TextView title) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            title.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_HIGH_QUALITY);
        }
        title.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
    }
}
