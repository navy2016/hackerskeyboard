package org.pocketworkstation.pckeyboard;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.List;

import lu.knaff.alain.son_of_hacker.R;

public class QuickTextActivity extends Activity {
    public static final String EXTRA_RECORD_ID = "quick_text_record_id";
    public static final String EXTRA_RETURN_TOKEN = "quick_text_return_token";
    private boolean returnToPanel;
    private String originalText = "";
    private static final String STATE_EDITING = "editing";
    private static final String STATE_ID = "record_id";
    private static final String STATE_TEXT = "draft";
    private QuickTextStore store;
    private LinearLayout root;
    private EditText editor;
    private long editingId = -1;
    private int foreground;
    private int background;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        setTitle(R.string.text_tools_phrases);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::returnToPanel);
        }
        store = new QuickTextStore(new File(getNoBackupFilesDir(), "quick-text"));
        int theme = KeyboardTheme.current(this);
        foreground = KeyboardTheme.text(this, theme);
        background = KeyboardTheme.background(this, theme);
        if (state != null) {
            if (state.getBoolean(STATE_EDITING)) {
                showEditor(state.getLong(STATE_ID, -1), state.getString(STATE_TEXT, ""));
            } else {
                showList();
            }
        } else {
            showEditor(getIntent().getLongExtra(EXTRA_RECORD_ID, -1), null);
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean(STATE_EDITING, editor != null);
        if (editor != null) {
            state.putLong(STATE_ID, editingId);
            if (editor.length() <= QuickTextStore.MAX_TEXT_LENGTH) {
                state.putString(STATE_TEXT, editor.getText().toString());
            }
        }
        super.onSaveInstanceState(state);
    }

    private void createRoot() {
        editor = null;
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(12));
        root.setBackgroundColor(background);
        if (Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets bars = insets.getInsets(
                        android.view.WindowInsets.Type.systemBars()
                                | android.view.WindowInsets.Type.displayCutout());
                view.setPadding(dp(16) + bars.left, dp(12) + bars.top,
                        dp(16) + bars.right, dp(12) + bars.bottom);
                return insets;
            });
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(root);
        setContentView(scroll);
        root.addView(button(R.string.text_tools_return_panel, this::returnToPanel));
        TextView note = label(getString(R.string.text_tools_insert_only), 15);
        note.setPadding(0, 0, 0, dp(12));
        root.addView(note);
    }

    private void showEditor(long id, String draft) {
        List<QuickTextStore.Entry> entries;
        try {
            entries = store.list();
        } catch (IOException e) {
            showFailure();
            return;
        }
        String text = "";
        if (id > 0) {
            QuickTextStore.Entry found = null;
            for (QuickTextStore.Entry entry : entries) {
                if (entry.id == id) found = entry;
            }
            if (found == null) {
                Toast.makeText(this, R.string.text_tools_missing, Toast.LENGTH_LONG).show();
                showList();
                return;
            }
            text = found.text;
        }
        createRoot();
        editingId = id;
        root.addView(label(getString(id > 0 ? R.string.text_tools_edit
                : R.string.text_tools_add), 22));
        root.addView(label(getString(R.string.text_tools_limits,
                QuickTextStore.MAX_ENTRIES, QuickTextStore.MAX_TEXT_LENGTH), 14));
        editor = new EditText(this);
        editor.setId(android.R.id.edit);
        editor.setSaveEnabled(false);
        editor.setTextColor(foreground);
        editor.setHintTextColor(foreground);
        editor.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                KeyboardTheme.accent(this, KeyboardTheme.current(this))));
        editor.setHint(R.string.text_tools_phrase_hint);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        if (Build.VERSION.SDK_INT >= 26) {
            editor.setImeOptions(editor.getImeOptions() | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
            editor.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        }
        editor.setMinLines(4);
        editor.setMaxLines(10);
        editor.setFilters(new android.text.InputFilter[] {
                (source, start, end, dest, dstart, dend) -> {
                    if (dest.length() - (dend - dstart) + end - start
                            > QuickTextStore.MAX_TEXT_LENGTH) {
                        editor.setError(getString(R.string.text_tools_invalid));
                        return dest.subSequence(dstart, dend);
                    }
                    return null;
                }
        });
        originalText = text;
        editor.setText(draft == null ? text : draft);
        root.addView(editor, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(button(R.string.text_tools_save, this::save));
        root.addView(button(R.string.text_tools_cancel, this::showList));
        root.addView(button(R.string.text_tools_done, this::returnToPanel));
    }

    private void save() {
        String text = editor.getText().toString();
        try {
            QuickTextStore.validateText(text);
        } catch (IOException e) {
            editor.setError(getString(R.string.text_tools_invalid));
            return;
        }
        try {
            if (editingId > 0) store.update(editingId, text);
            else store.add(text);
            Toast.makeText(this, R.string.text_tools_saved, Toast.LENGTH_SHORT).show();
            hideKeyboard();
            showList();
        } catch (IOException e) {
            new AlertDialog.Builder(this).setMessage(R.string.text_tools_store_error)
                    .setPositiveButton(android.R.string.ok, null).show();
        }
    }

    private void showList() {
        hideKeyboard();
        createRoot();
        root.addView(label(getString(R.string.text_tools_phrases), 22));
        root.addView(button(R.string.text_tools_add, () -> showEditor(-1, null)));
        root.addView(button(R.string.text_tools_done, this::returnToPanel));
        try {
            List<QuickTextStore.Entry> entries = store.list();
            if (entries.isEmpty()) root.addView(label(getString(R.string.text_tools_phrases_empty), 16));
            else root.addView(button(R.string.text_tools_clear, this::confirmClear));
            for (QuickTextStore.Entry entry : entries) {
                TextView text = label(entry.text, 17);
                text.setPadding(0, dp(16), 0, dp(8));
                text.setMaxLines(4);
                text.setEllipsize(android.text.TextUtils.TruncateAt.END);
                root.addView(text);
                LinearLayout actions = new LinearLayout(this);
                actions.addView(button(R.string.text_tools_edit,
                        () -> showEditor(entry.id, null)), weighted());
                actions.addView(button(R.string.text_tools_delete, () -> {
                    try {
                        store.delete(entry.id);
                        showList();
                    } catch (IOException e) {
                        showFailure();
                    }
                }), weighted());
                root.addView(actions);
            }
        } catch (IOException e) {
            showFailure();
        }
    }

    private void confirmClear() {
        new AlertDialog.Builder(this).setMessage(R.string.text_tools_clear_phrases_confirm)
                .setNegativeButton(R.string.text_tools_cancel, null)
                .setPositiveButton(R.string.text_tools_confirm_clear, (dialog, which) -> {
                    try {
                        store.clear();
                        showList();
                    } catch (IOException e) {
                        showFailure();
                    }
                }).show();
    }

    private void showFailure() {
        createRoot();
        root.addView(label(getString(R.string.text_tools_store_error), 17));
        root.addView(button(R.string.text_tools_done, this::returnToPanel));
    }

    private void returnToPanel() {
        if (editor != null && !originalText.equals(editor.getText().toString())) {
            new AlertDialog.Builder(this)
                    .setMessage(R.string.text_tools_discard_return)
                    .setNegativeButton(R.string.text_tools_cancel, null)
                    .setPositiveButton(R.string.text_tools_return_panel, (dialog, which) -> finishToPanel())
                    .show();
        } else {
            finishToPanel();
        }
    }

    private void finishToPanel() {
        returnToPanel = true;
        if (getIntent().getStringExtra(EXTRA_RETURN_TOKEN) == null || LatinIME.sInstance == null) {
            Toast.makeText(this, R.string.text_tools_return_manual, Toast.LENGTH_LONG).show();
        }
        hideKeyboard();
        finish();
    }

    @Override public void onBackPressed() { returnToPanel(); }

    @Override protected void onDestroy() {
        if (isFinishing() && LatinIME.sInstance != null) {
            String token = getIntent().getStringExtra(EXTRA_RETURN_TOKEN);
            if (returnToPanel) LatinIME.sInstance.requestTextToolsReturn(token);
            else LatinIME.sInstance.cancelTextToolsReturn(token);
        }
        super.onDestroy();
    }

    private void hideKeyboard() {
        if (editor == null) return;
        android.view.inputmethod.InputMethodManager manager =
                (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (manager != null) manager.hideSoftInputFromWindow(editor.getWindowToken(), 0);
    }

    private TextView label(String text, int size) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(foreground);
        return view;
    }

    private Button button(int text, Runnable action) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextColor(foreground);
        button.setMinHeight(dp(48));
        android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
        shape.setColor(background);
        shape.setCornerRadius(dp(12));
        shape.setStroke(dp(1), KeyboardTheme.accent(this, KeyboardTheme.current(this)));
        button.setBackground(shape);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, dp(4), 0, dp(4));
        button.setLayoutParams(params);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private LinearLayout.LayoutParams weighted() {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
