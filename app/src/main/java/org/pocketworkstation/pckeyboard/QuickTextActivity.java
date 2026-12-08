package org.pocketworkstation.pckeyboard;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import lu.knaff.alain.son_of_hacker.R;

public class QuickTextActivity extends Activity {
    public static final String EXTRA_RECORD_ID = "quick_text_record_id";
    public static final String EXTRA_RETURN_TOKEN = "quick_text_return_token";
    public static final String EXTRA_SEARCH = "search_text_tools";
    public static final String EXTRA_SEARCH_CLIPBOARD = "search_clipboard";
    private boolean returnToPanel;
    private boolean searching;
    private boolean searchClipboard;
    private String originalText = "";
    private QuickTextStore store;
    private LinearLayout root;
    private EditText editor;
    private EditText search;
    private long editingId = -1;
    private int foreground, background, muted, accent;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT >= 33) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::returnToPanel);
        store = new QuickTextStore(new File(getNoBackupFilesDir(), "quick-text"), TextToolsPreferences.phraseLimit(this));
        int theme = KeyboardTheme.current(this);
        background = KeyboardTheme.background(this, theme);
        foreground = KeyboardTheme.text(this, theme);
        accent = KeyboardTheme.accent(this, theme);
        boolean light = Color.red(background) + Color.green(background) + Color.blue(background) > 450;
        muted = light ? Color.rgb(105, 111, 117) : Color.rgb(160, 166, 172);
        searching = getIntent().getBooleanExtra(EXTRA_SEARCH, false);
        searchClipboard = getIntent().getBooleanExtra(EXTRA_SEARCH_CLIPBOARD, false);
        if (searching) showSearch();
        else if (state != null && !state.getBoolean("editing")) showList();
        else showEditor(state == null ? getIntent().getLongExtra(EXTRA_RECORD_ID, -1)
                : state.getLong("record_id", -1), state == null ? null : state.getString("draft"));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        if (!searching) {
            state.putBoolean("editing", editor != null);
            if (editor != null) {
                state.putLong("record_id", editingId);
                if (editor.length() <= QuickTextStore.MAX_TEXT_LENGTH) state.putString("draft", editor.getText().toString());
            }
        }
        super.onSaveInstanceState(state);
    }

    private void createRoot(int title, int actionLabel, String actionGlyph, Runnable action) {
        editor = null;
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);
        root.setPadding(dp(16), dp(8), dp(16), dp(12));
        if (Build.VERSION.SDK_INT >= 35) root.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                    | android.view.WindowInsets.Type.displayCutout());
            view.setPadding(dp(16) + bars.left, dp(8) + bars.top, dp(16) + bars.right, dp(12) + bars.bottom);
            return insets;
        });
        setContentView(root);
        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.addView(icon("‹", R.string.text_tools_return_panel, this::returnToPanel));
        TextView heading = label(getString(title), 19, foreground);
        heading.setSingleLine(true);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        toolbar.addView(heading, new LinearLayout.LayoutParams(0, dp(52), 1));
        toolbar.addView(icon(actionGlyph, actionLabel, action));
        root.addView(toolbar);
    }

    private void showEditor(long id, String draft) {
        String existing = "";
        try {
            if (id > 0) {
                QuickTextStore.Entry match = null;
                for (QuickTextStore.Entry entry : store.list()) if (entry.id == id) match = entry;
                if (match == null) { toast(R.string.text_tools_missing); showList(); return; }
                existing = match.text;
            }
        } catch (IOException e) { showFailure(); return; }
        createRoot(id > 0 ? R.string.text_tools_edit : R.string.text_tools_add_phrase,
                R.string.text_tools_save, "✓", this::save);
        editingId = id;
        originalText = existing;
        editor = input();
        editor.setHint(R.string.text_tools_phrase_hint);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        editor.setPadding(dp(8), dp(18), dp(8), dp(12));
        editor.setFilters(new android.text.InputFilter[]{(source, start, end, dest, dstart, dend) -> {
            if (dest.length() - (dend - dstart) + end - start > QuickTextStore.MAX_TEXT_LENGTH) {
                editor.setError(getString(R.string.text_tools_invalid));
                return dest.subSequence(dstart, dend);
            }
            return null;
        }});
        editor.setText(draft == null ? existing : draft);
        root.addView(editor, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView count = label("", 12, muted);
        root.addView(count, new LinearLayout.LayoutParams(-1, dp(28)));
        Runnable update = () -> count.setText(getString(R.string.text_tools_char_count, editor.length(), QuickTextStore.MAX_TEXT_LENGTH));
        editor.addTextChangedListener(watcher(update));
        update.run();
    }

    private void save() {
        String text = editor.getText().toString();
        try {
            QuickTextStore.validateText(text);
            if (editingId > 0) store.update(editingId, text); else store.add(text);
            originalText = text;
            toast(R.string.text_tools_saved);
            finishToPanel();
        } catch (IOException e) { editor.setError(getString(R.string.text_tools_store_error)); }
    }

    private void showList() {
        hideKeyboard();
        createRoot(R.string.text_tools_phrases, R.string.text_tools_add_phrase, "+", () -> showEditor(-1, null));
        EditText filter = input();
        filter.setSingleLine(true);
        filter.setHint(R.string.text_tools_search_hint);
        root.addView(filter, new LinearLayout.LayoutParams(-1, dp(48)));
        LinearLayout rows = rows();
        Runnable update = () -> {
            rows.removeAllViews();
            try {
                for (QuickTextStore.Entry entry : store.list()) {
                    if (!TextSearch.matches(entry.text, filter.getText().toString())) continue;
                    LinearLayout row = new LinearLayout(this);
                    TextView text = label(entry.text, 17, foreground);
                    text.setMaxLines(3);
                    text.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    text.setPadding(dp(6), dp(12), dp(8), dp(12));
                    text.setOnClickListener(view -> showEditor(entry.id, null));
                    row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
                    row.addView(icon("×", R.string.text_tools_delete, () -> confirmDelete(entry.id)));
                    rows.addView(row);
                }
                if (rows.getChildCount() == 0) rows.addView(label(getString(R.string.text_tools_search_empty), 15, muted));
            } catch (IOException e) { rows.addView(label(getString(R.string.text_tools_store_error), 15, muted)); }
        };
        filter.addTextChangedListener(watcher(update));
        update.run();
    }

    private void showSearch() {
        createRoot(searchClipboard ? R.string.text_tools_clipboard : R.string.text_tools_phrases,
                R.string.text_tools_search_apply, "✓", this::applySearch);
        LinearLayout bar = new LinearLayout(this);
        search = input();
        search.setSingleLine(true);
        search.setHint(R.string.text_tools_search_hint);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        bar.addView(search, new LinearLayout.LayoutParams(0, dp(52), 1));
        bar.addView(icon("×", R.string.text_tools_search_clear, () -> search.setText("")));
        root.addView(bar);
        LinearLayout rows = rows();
        List<String> texts = new ArrayList<>();
        try {
            if (searchClipboard) texts.addAll(ClipboardAccess.list(this));
            else for (QuickTextStore.Entry entry : store.list()) texts.add(entry.text);
        } catch (IOException e) { rows.addView(label(getString(R.string.text_tools_store_error), 15, muted)); return; }
        Runnable update = () -> {
            rows.removeAllViews();
            String query = search.getText().toString();
            int shown = 0;
            for (String text : texts) {
                if (!TextSearch.matches(text, query)) continue;
                TextView item = label(text, 17, foreground);
                item.setMaxLines(3);
                item.setEllipsize(android.text.TextUtils.TruncateAt.END);
                item.setPadding(dp(8), dp(14), dp(8), dp(14));
                item.setOnClickListener(view -> applySearch());
                rows.addView(item);
                if (++shown == 100) break;
            }
            if (shown == 0) rows.addView(label(getString(R.string.text_tools_search_empty), 15, muted));
        };
        search.addTextChangedListener(watcher(update));
        search.setOnEditorActionListener((view, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH) { applySearch(); return true; }
            return false;
        });
        update.run();
        search.requestFocus();
    }

    private void applySearch() {
        TextToolsPanel.setSearchFilter(!searchClipboard, search == null ? "" : search.getText().toString());
        finishToPanel();
    }

    private LinearLayout rows() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        return content;
    }

    private void confirmDelete(long id) {
        new AlertDialog.Builder(this).setMessage(R.string.text_tools_delete)
                .setNegativeButton(R.string.text_tools_cancel, null)
                .setPositiveButton(R.string.text_tools_delete, (dialog, which) -> {
                    try { store.delete(id); showList(); } catch (IOException e) { showFailure(); }
                }).show();
    }

    private void showFailure() {
        createRoot(R.string.text_tools_phrases, R.string.text_tools_return_panel, "‹", this::returnToPanel);
        root.addView(label(getString(R.string.text_tools_store_error), 16, muted));
    }

    private void returnToPanel() {
        if (searching) { applySearch(); return; }
        if (editor != null && !originalText.equals(editor.getText().toString())) {
            new AlertDialog.Builder(this).setMessage(R.string.text_tools_discard_return)
                    .setNegativeButton(R.string.text_tools_cancel, null)
                    .setPositiveButton(R.string.text_tools_return_panel, (dialog, which) -> finishToPanel()).show();
        } else finishToPanel();
    }

    private void finishToPanel() {
        returnToPanel = true;
        if (getIntent().getStringExtra(EXTRA_RETURN_TOKEN) == null || LatinIME.sInstance == null) toast(R.string.text_tools_return_manual);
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
        View field = editor != null ? editor : search;
        if (field == null) return;
        android.view.inputmethod.InputMethodManager manager = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (manager != null) manager.hideSoftInputFromWindow(field.getWindowToken(), 0);
    }
    private EditText input() {
        EditText field = new EditText(this);
        field.setTextColor(foreground);
        field.setHintTextColor(muted);
        field.setTextSize(18);
        field.setBackgroundColor(Color.TRANSPARENT);
        field.setSaveEnabled(false);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(256)});
        field.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        if (Build.VERSION.SDK_INT >= 26) field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        return field;
    }
    private TextView label(String text, int size, int color) {
        TextView label = new TextView(this);
        label.setText(text); label.setTextSize(size); label.setTextColor(color);
        label.setGravity(Gravity.CENTER_VERTICAL);
        return label;
    }
    private TextView icon(String glyph, int description, Runnable action) {
        TextView icon = label(glyph, 26, accent);
        icon.setGravity(Gravity.CENTER);
        icon.setContentDescription(getString(description));
        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(52)));
        icon.setOnClickListener(view -> action.run());
        return icon;
    }
    private TextWatcher watcher(Runnable changed) {
        return new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            public void onTextChanged(CharSequence s, int start, int before, int count) { changed.run(); }
            public void afterTextChanged(Editable text) { }
        };
    }
    private void toast(int resource) { Toast.makeText(this, resource, Toast.LENGTH_LONG).show(); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
