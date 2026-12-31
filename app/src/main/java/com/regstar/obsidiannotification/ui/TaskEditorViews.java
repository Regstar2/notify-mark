package com.regstar.obsidiannotification.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.regstar.obsidiannotification.R;

final class TaskEditorViews extends ScreenViews {

    TaskEditorViews(Context context) {
        super(context);
    }

    LinearLayout createCardContainer() {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(createRoundedBackground(
                context.getColor(R.color.card_background),
                context.getColor(R.color.card_stroke),
                8
        ));
        return card;
    }

    ImageButton createIconButton(int iconRes, String description) {
        ImageButton button = createPlainIconButton(iconRes, description);
        button.setBackground(createRoundedBackground(
                context.getColor(R.color.icon_button_background),
                0,
                18
        ));
        RegstarUi.feedback(button);
        return button;
    }

    ImageButton createPlainIconButton(int iconRes, String description) {
        ImageButton button = new ImageButton(context);
        button.setImageResource(iconRes);
        button.setContentDescription(description);
        button.setColorFilter(context.getColor(R.color.text_primary));
        button.setPadding(dp(9), dp(9), dp(9), dp(9));
        button.setBackgroundColor(Color.TRANSPARENT);
        return button;
    }

    ImageButton createPrimaryIconButton(int iconRes, String description) {
        ImageButton button = createPlainIconButton(iconRes, description);
        button.setColorFilter(context.getColor(R.color.primary_button_text));
        button.setBackground(createRoundedBackground(
                context.getColor(R.color.primary_button_background),
                0,
                10
        ));
        RegstarUi.feedback(button);
        return button;
    }

    Button createPrimaryButton(String text) {
        Button button = createButton(text);
        button.setTextColor(context.getColor(R.color.primary_button_text));
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setBackground(createRoundedBackground(
                context.getColor(R.color.primary_button_background),
                0,
                8
        ));
        RegstarUi.feedback(button);
        return button;
    }

    Button createSecondaryButton(String text) {
        Button button = createButton(text);
        button.setTextColor(context.getColor(R.color.secondary_button_text));
        button.setBackground(createRoundedBackground(
                context.getColor(R.color.secondary_button_background),
                context.getColor(R.color.card_stroke),
                8
        ));
        RegstarUi.feedback(button);
        return button;
    }

    Button createSegmentButton(String text, boolean selected) {
        Button button = createButton(text);
        RegstarUi.type(button, 12);
        button.setTextColor(context.getColor(selected ? R.color.chip_selected_text : R.color.chip_text));
        button.setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
        button.setBackground(createRoundedBackground(
                context.getColor(selected ? R.color.chip_selected_background : R.color.chip_background),
                context.getColor(selected ? R.color.chip_selected_stroke : R.color.chip_stroke),
                8
        ));
        RegstarUi.feedback(button);
        return button;
    }

    Button createButton(String text) {
        Button button = new Button(context);
        button.setText(text);
        button.setAllCaps(false);
        button.setMinHeight(dp(48));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        return button;
    }

    GradientDrawable createSheetBackground() {
        GradientDrawable drawable = createRoundedBackground(
                context.getColor(R.color.background),
                context.getColor(R.color.card_stroke),
                22
        );
        float radius = dp(12);
        drawable.setCornerRadii(new float[]{
                radius, radius,
                radius, radius,
                0f, 0f,
                0f, 0f
        });
        return drawable;
    }

    TextView createLabel(String text) {
        return createText(text, 12, R.color.text_secondary, false);
    }
}
