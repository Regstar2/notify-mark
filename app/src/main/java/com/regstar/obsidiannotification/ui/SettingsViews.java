package com.regstar.obsidiannotification.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.CheckBox;
import android.widget.TextView;
import com.regstar.obsidiannotification.R;

final class SettingsViews extends ScreenViews {

    SettingsViews(Context context) {
        super(context);
    }

    LinearLayout createSettingsCard() {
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

    LinearLayout createChoiceCard(
            String title,
            String subtitle,
            boolean selected,
            Runnable action
    ) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(android.view.Gravity.CENTER_VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(createRoundedBackground(
                context.getColor(selected ? R.color.chip_selected_background : R.color.card_background),
                context.getColor(selected ? R.color.chip_selected_stroke : R.color.card_stroke),
                8
        ));
        card.setOnClickListener(view -> action.run());
        RegstarUi.feedback(card);

        LinearLayout textColumn = new LinearLayout(context);
        textColumn.setOrientation(LinearLayout.VERTICAL);

        TextView titleView = new TextView(context);
        titleView.setText(title);
        RegstarUi.type(titleView, 14);
        titleView.setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
        titleView.setTextColor(context.getColor(R.color.text_primary));
        textColumn.addView(titleView, fullWidth());

        TextView subtitleView = new TextView(context);
        subtitleView.setText(subtitle);
        RegstarUi.type(subtitleView, 14);
        subtitleView.setTextColor(context.getColor(R.color.text_secondary));
        subtitleView.setPadding(0, dp(3), 0, 0);
        textColumn.addView(subtitleView, fullWidth());

        card.addView(textColumn, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        ));

        TextView state = new TextView(context);
        state.setText(selected ? context.getString(R.string.common_active) : "");
        RegstarUi.type(state, 12);
        state.setTextColor(context.getColor(R.color.chip_selected_text));
        state.setPadding(dp(10), 0, 0, 0);
        card.addView(state, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        return card;
    }

    LinearLayout createActionCard(String title, String subtitle, Runnable action) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(android.view.Gravity.CENTER_VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(createRoundedBackground(
                context.getColor(R.color.card_background),
                context.getColor(R.color.card_stroke),
                8
        ));
        card.setOnClickListener(view -> action.run());
        RegstarUi.feedback(card);

        LinearLayout textColumn = new LinearLayout(context);
        textColumn.setOrientation(LinearLayout.VERTICAL);

        TextView titleView = new TextView(context);
        titleView.setText(title);
        RegstarUi.type(titleView, 14);
        titleView.setTextColor(context.getColor(R.color.text_primary));
        titleView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        textColumn.addView(titleView, fullWidth());

        TextView subtitleView = new TextView(context);
        subtitleView.setText(subtitle);
        RegstarUi.type(subtitleView, 14);
        subtitleView.setTextColor(context.getColor(R.color.text_secondary));
        subtitleView.setPadding(0, dp(3), 0, 0);
        textColumn.addView(subtitleView, fullWidth());

        card.addView(textColumn, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        ));

        TextView chevron = new TextView(context);
        chevron.setText("›");
        chevron.setTextSize(24);
        chevron.setTextColor(context.getColor(R.color.text_secondary));
        chevron.setGravity(android.view.Gravity.CENTER);
        LinearLayout.LayoutParams chevronParams = new LinearLayout.LayoutParams(dp(32), dp(42));
        chevronParams.setMargins(dp(8), 0, 0, 0);
        card.addView(chevron, chevronParams);
        return card;
    }

    TextView createDescription(String text) {
        TextView description = new TextView(context);
        description.setText(text);
        RegstarUi.type(description, 14);
        description.setTextColor(context.getColor(R.color.text_secondary));
        description.setPadding(0, 0, 0, dp(2));
        return description;
    }

    Button createButton(String text) {
        Button button = new Button(context);
        button.setText(text);
        button.setAllCaps(false);
        button.setMinHeight(dp(48));
        button.setTextColor(context.getColor(R.color.secondary_button_text));
        button.setTypeface(Typeface.DEFAULT, Typeface.NORMAL);
        button.setBackground(createRoundedBackground(
                context.getColor(R.color.secondary_button_background),
                context.getColor(R.color.card_stroke),
                8
        ));
        RegstarUi.feedback(button);
        return button;
    }

    Button createSmallButton(String text) {
        Button button = createButton(text);
        button.setMinHeight(0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(0, 0, 0, 0);
        return button;
    }

    CheckBox createCheckBox(String text, boolean checked) {
        CheckBox checkBox = new CheckBox(context);
        checkBox.setText(text);
        RegstarUi.type(checkBox, 14);
        checkBox.setTextColor(context.getColor(R.color.text_secondary));
        checkBox.setChecked(checked);
        return checkBox;
    }

    TextView createSubsectionLabel(String text) {
        TextView label = new TextView(context);
        label.setText(text);
        RegstarUi.type(label, 14);
        label.setTextColor(context.getColor(R.color.text_secondary));
        label.setPadding(0, 0, 0, dp(6));
        return label;
    }
}
