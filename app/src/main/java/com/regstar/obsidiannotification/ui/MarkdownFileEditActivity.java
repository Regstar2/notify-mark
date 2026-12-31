package com.regstar.obsidiannotification.ui;

import com.regstar.obsidiannotification.R;

import com.regstar.obsidiannotification.core.source.NoteChangeMonitor;
import com.regstar.obsidiannotification.core.source.NoteStore;
import com.regstar.obsidiannotification.core.tasks.TaskEditResult;
import com.regstar.obsidiannotification.prefs.ThemePreferences;
import com.regstar.obsidiannotification.support.ErrorLog;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public final class MarkdownFileEditActivity extends Activity {
    public static final String EXTRA_TASK_KEY = "task_key";

    private static final DateTimeFormatter DUE_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private String taskKey;
    private NoteStore.MarkdownDocument document;
    private String originalMarkdown = "";
    private String loadError;
    private EditText editor;
    private TextView statusText;
    private TextView dirtyText;
    private ImageButton saveButton;
    private boolean dirty;
    private boolean suppressTextChange;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemePreferences.apply(this);
        super.onCreate(savedInstanceState);

        taskKey = getIntent().getStringExtra(EXTRA_TASK_KEY);
        loadDocument();
        buildUi();
    }

    private void loadDocument() {
        try {
            document = NoteStore.findMarkdownDocument(this, taskKey);
            originalMarkdown = document.getMarkdown();
        } catch (IOException | RuntimeException exception) {
            loadError = exception.getMessage();
            ErrorLog.record(this, getString(R.string.markdown_editor_open_error), exception);
        }
    }

    private void buildUi() {
        ScrollView scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(14), dp(16), dp(20));
        root.setBackgroundColor(getColor(R.color.background));
        scrollView.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        root.addView(createTopBar(), fullWidthWithBottomMargin());
        root.addView(createSourceCard(), fullWidthWithBottomMargin());

        if (loadError != null || document == null) {
            root.addView(createErrorState(), fullWidthWithBottomMargin());
            setContentView(scrollView);
            return;
        }

        TextView hint = createText(
                getString(R.string.markdown_editor_hint),
                13,
                R.color.text_secondary,
                false
        );
        root.addView(hint, fullWidthWithBottomMargin());

        editor = new EditText(this);
        editor.setSingleLine(false);
        editor.setMinLines(18);
        editor.setGravity(android.view.Gravity.START | android.view.Gravity.TOP);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setTextColor(getColor(R.color.text_primary));
        RegstarUi.type(editor, 14);
        editor.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setPadding(dp(12), dp(12), dp(12), dp(12));
        editor.setBackground(createRoundedBackground(
                getColor(R.color.card_background),
                getColor(R.color.card_stroke),
                8
        ));
        setEditorTextWithLineHighlight(document.getMarkdown());
        editor.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
                if (!suppressTextChange) {
                    setDirty(!text.toString().equals(originalMarkdown));
                }
            }

            @Override
            public void afterTextChanged(Editable editable) {
            }
        });
        root.addView(editor, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(520)
        ));

        statusText = createText("", 13, R.color.text_secondary, false);
        statusText.setPadding(0, dp(10), 0, 0);
        root.addView(statusText, fullWidth());

        setContentView(scrollView);

        scrollView.post(() -> {
            int targetY = Math.max(0, (document.getTargetLineNumber() - 1) * editor.getLineHeight());
            scrollView.smoothScrollTo(0, targetY);
        });
    }

    private LinearLayout createTopBar() {
        LinearLayout appBar = new LinearLayout(this);
        appBar.setOrientation(LinearLayout.HORIZONTAL);
        appBar.setGravity(android.view.Gravity.CENTER_VERTICAL);

        ImageButton back = createIconButton(R.drawable.ic_arrow_back, getString(R.string.common_back));
        back.setOnClickListener(view -> closeOrConfirm());
        appBar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout titleColumn = new LinearLayout(this);
        titleColumn.setOrientation(LinearLayout.VERTICAL);
        titleColumn.addView(createText(getString(R.string.markdown_editor_title), 21, R.color.text_primary, true), fullWidth());
        String subtitle = document == null
                ? getString(R.string.markdown_editor_source_unavailable)
                : compactName(document.getDisplayName());
        TextView subtitleView = createText(subtitle, 13, R.color.text_secondary, false);
        subtitleView.setSingleLine(true);
        subtitleView.setEllipsize(TextUtils.TruncateAt.END);
        titleColumn.addView(subtitleView, fullWidth());
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        );
        titleParams.setMargins(dp(10), 0, dp(8), 0);
        appBar.addView(titleColumn, titleParams);

        saveButton = createIconButton(R.drawable.ic_check, getString(R.string.common_save));
        saveButton.setEnabled(document != null);
        saveButton.setOnClickListener(view -> saveMarkdown(false));
        appBar.addView(saveButton, new LinearLayout.LayoutParams(dp(48), dp(48)));

        TextView overflow = createOverflowButton();
        LinearLayout.LayoutParams overflowParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        overflowParams.setMargins(dp(6), 0, 0, 0);
        appBar.addView(overflow, overflowParams);
        return appBar;
    }

    private LinearLayout createSourceCard() {
        LinearLayout card = createCardContainer();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_file);
        icon.setColorFilter(getColor(R.color.text_secondary));
        row.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(createText(
                document == null ? getString(R.string.markdown_editor_file_closed) : compactName(document.getDisplayName()),
                15,
                R.color.text_primary,
                true
        ), fullWidth());
        String meta = document == null
                ? getString(R.string.markdown_editor_check_source_access)
                : getString(R.string.markdown_editor_full_markdown_line, document.getTargetLineNumber());
        texts.addView(createText(meta, 13, R.color.text_secondary, false), fullWidth());
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        );
        textParams.setMargins(dp(12), 0, 0, 0);
        row.addView(texts, textParams);

        dirtyText = createText("", 12, R.color.text_secondary, false);
        dirtyText.setGravity(android.view.Gravity.CENTER);
        row.addView(dirtyText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        card.addView(row, fullWidth());
        setDirty(false);
        return card;
    }

    private TextView createErrorState() {
        String details = loadError == null ? getString(R.string.common_unknown_error) : loadError;
        TextView error = createText(
                getString(R.string.markdown_editor_open_error_prefix, details),
                14,
                R.color.error_text,
                false
        );
        error.setPadding(dp(12), dp(12), dp(12), dp(12));
        error.setBackground(createRoundedBackground(
                getColor(R.color.card_background),
                getColor(R.color.card_stroke),
                8
        ));
        return error;
    }

    private TextView createOverflowButton() {
        TextView button = new TextView(this);
        button.setText("⋮");
        button.setTextSize(22);
        button.setTextColor(getColor(R.color.text_primary));
        button.setGravity(android.view.Gravity.CENTER);
        button.setBackground(createRoundedBackground(
                getColor(R.color.icon_button_background),
                0,
                18
        ));
        RegstarUi.feedback(button);
        button.setOnClickListener(view -> showInsertMenu(button));
        return button;
    }

    private void showInsertMenu(View anchor) {
        if (editor == null) {
            return;
        }
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, getString(R.string.markdown_editor_insert_due));
        menu.getMenu().add(0, 2, 1, getString(R.string.markdown_editor_insert_repeat));
        menu.getMenu().add(0, 3, 2, getString(R.string.markdown_editor_insert_repeat_until_done));
        menu.getMenu().add(0, 4, 3, getString(R.string.markdown_editor_insert_tag));
        menu.getMenu().add(0, 5, 4, getString(R.string.markdown_editor_insert_priority));
        menu.getMenu().add(0, 6, 5, getString(R.string.markdown_editor_insert_group));
        menu.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == 1) {
                insertAtCursor("@due(" + DUE_FORMAT.format(LocalDateTime.now().plusMinutes(10)) + ")");
            } else if (id == 2) {
                insertAtCursor("@repeat(15m)");
            } else if (id == 3) {
                insertAtCursor("@repeatUntilDone(15m)");
            } else if (id == 4) {
                insertAtCursor("@tag(work)");
            } else if (id == 5) {
                insertAtCursor("@priority(medium)");
            } else if (id == 6) {
                insertAtCursor("@group(default)");
            }
            return true;
        });
        menu.show();
    }

    private void insertAtCursor(String token) {
        Editable editable = editor.getText();
        int start = Math.max(0, editor.getSelectionStart());
        int end = Math.max(0, editor.getSelectionEnd());
        int from = Math.min(start, end);
        int to = Math.max(start, end);
        String prefix = from > 0 && !Character.isWhitespace(editable.charAt(from - 1)) ? " " : "";
        editable.replace(from, to, prefix + token);
    }

    private void setEditorTextWithLineHighlight(String markdown) {
        suppressTextChange = true;
        SpannableString text = new SpannableString(markdown == null ? "" : markdown);
        int[] range = lineRange(text.toString(), document.getTargetLineNumber());
        if (range[0] < range[1]) {
            text.setSpan(
                    new BackgroundColorSpan(getColor(R.color.status_waiting_background)),
                    range[0],
                    range[1],
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            );
        }
        editor.setText(text);
        editor.setSelection(Math.min(range[0], editor.length()));
        suppressTextChange = false;
        setDirty(false);
    }

    private int[] lineRange(String text, int lineNumber) {
        int targetLine = Math.max(1, lineNumber);
        int currentLine = 1;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            if (currentLine == targetLine) {
                start = i;
                break;
            }
            if (text.charAt(i) == '\n') {
                currentLine++;
                start = i + 1;
            }
        }

        int end = text.length();
        for (int i = start; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                end = i;
                break;
            }
        }
        return new int[]{start, end};
    }

    private void saveMarkdown(boolean force) {
        if (document == null || editor == null) {
            return;
        }

        TaskEditResult result = NoteStore.replaceMarkdownDocument(
                this,
                document.getUri(),
                originalMarkdown,
                editor.getText().toString(),
                force
        );

        if (result.isUpdated()) {
            originalMarkdown = editor.getText().toString();
            setDirty(false);
            NoteChangeMonitor.syncNow(this, true);
            setResult(RESULT_OK);
            String message = result.getMessage() == null
                    ? getString(R.string.markdown_editor_saved)
                    : result.getMessage();
            statusText.setText(message);
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
            return;
        }

        if (result.getStatus() == TaskEditResult.Status.CONFLICT) {
            showConflictDialog(result.getMessage());
            return;
        }

        String message = result.getMessage() == null
                ? getString(R.string.markdown_editor_save_failed)
                : result.getMessage();
        statusText.setText(message);
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void showConflictDialog(String message) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.markdown_editor_conflict_title)
                .setMessage((message == null ? getString(R.string.markdown_editor_conflict_message) : message)
                        + "\n\n" + getString(R.string.markdown_editor_conflict_prompt))
                .setPositiveButton(R.string.common_overwrite, (dialog, which) -> saveMarkdown(true))
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void setDirty(boolean dirty) {
        this.dirty = dirty;
        if (dirtyText != null) {
            dirtyText.setText(dirty
                    ? getString(R.string.markdown_editor_dirty)
                    : getString(R.string.markdown_editor_clean));
            dirtyText.setTextColor(getColor(dirty ? R.color.error_text : R.color.text_secondary));
        }
        if (saveButton != null) {
            saveButton.setEnabled(document != null && (dirty || originalMarkdown.isEmpty()));
        }
    }

    private void closeOrConfirm() {
        if (!dirty) {
            finish();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.markdown_editor_discard_title)
                .setMessage(R.string.markdown_editor_discard_message)
                .setPositiveButton(R.string.common_exit, (dialog, which) -> finish())
                .setNegativeButton(R.string.common_stay, null)
                .setNeutralButton(R.string.common_save, (dialog, which) -> saveMarkdown(false))
                .show();
    }

    @Override
    public void onBackPressed() {
        closeOrConfirm();
    }

    private LinearLayout createCardContainer() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(createRoundedBackground(
                getColor(R.color.card_background),
                getColor(R.color.card_stroke),
                8
        ));
        return card;
    }

    private ImageButton createIconButton(int iconRes, String description) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(iconRes);
        button.setContentDescription(description);
        button.setColorFilter(getColor(R.color.text_primary));
        button.setPadding(dp(10), dp(10), dp(10), dp(10));
        button.setBackground(createRoundedBackground(
                getColor(R.color.icon_button_background),
                0,
                18
        ));
        RegstarUi.feedback(button);
        return button;
    }

    private TextView createText(String text, int sizeSp, int colorRes, boolean bold) {
        TextView textView = new TextView(this);
        textView.setText(text);
        RegstarUi.type(textView, sizeSp);
        textView.setTextColor(getColor(colorRes));
        textView.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
        return textView;
    }

    private GradientDrawable createRoundedBackground(int color, int strokeColor, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(RegstarUi.radius(radiusDp)));
        if (strokeColor != 0) {
            drawable.setStroke(dp(1), strokeColor);
        }
        return drawable;
    }

    private String compactName(String rawName) {
        if (rawName == null || rawName.trim().isEmpty()) {
            return getString(R.string.markdown_editor_not_selected);
        }
        String value = rawName.trim();
        int queryIndex = value.indexOf('?');
        if (queryIndex >= 0) {
            value = value.substring(0, queryIndex);
        }
        int encodedSlash = Math.max(value.lastIndexOf("%2F"), value.lastIndexOf("%2f"));
        if (encodedSlash >= 0 && encodedSlash + 3 < value.length()) {
            value = value.substring(encodedSlash + 3);
        }
        int slash = Math.max(value.lastIndexOf('/'), value.lastIndexOf('\\'));
        if (slash >= 0 && slash + 1 < value.length()) {
            value = value.substring(slash + 1);
        }
        int colon = value.lastIndexOf(':');
        if (colon >= 0 && colon + 1 < value.length()) {
            value = value.substring(colon + 1);
        }
        return value.isEmpty() ? rawName : value;
    }

    private LinearLayout.LayoutParams fullWidth() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
    }

    private LinearLayout.LayoutParams fullWidthWithBottomMargin() {
        LinearLayout.LayoutParams params = fullWidth();
        params.setMargins(0, 0, 0, dp(12));
        return params;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
