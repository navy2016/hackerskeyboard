package org.pocketworkstation.pckeyboard;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.List;

import lu.knaff.alain.son_of_hacker.R;

public class TextToolsPanel extends LinearLayout {
    public interface Listener {
        void onInsert(String text);
        void onClose();
    }

    private Listener listener;
    private final QuickTextStore store;
    private final int foreground;
    private final int background;
    private final int accent;
    private final LinearLayout content;
    private final Button clipboardTab;
    private final Button phrasesTab;
    private final TextView status;
    private boolean phrases;
    private boolean released;
    private boolean attachedOnce;
    private int captureNotice;

    public TextToolsPanel(Context context, Listener listener, boolean allowClipboardCapture) {
        super(context);
        this.listener = listener;
        store = new QuickTextStore(new File(context.getNoBackupFilesDir(), "quick-text"));
        int theme = KeyboardTheme.current(context);
        background = KeyboardTheme.background(context, theme);
        foreground = KeyboardTheme.text(context, theme);
        accent = KeyboardTheme.accent(context, theme);
        setOrientation(VERTICAL);
        setBackgroundColor(background);
        setPadding(dp(8), dp(4), dp(8), dp(4));

        LinearLayout header = row();
        header.addView(button(R.string.text_tools_back, this::close), weighted());
        header.addView(button(R.string.text_tools_add, () -> edit(-1)), weighted());
        header.addView(button(R.string.text_tools_clear, this::confirmClear), weighted());
        addView(header);
        LinearLayout tabs = row();
        clipboardTab = button(R.string.text_tools_clipboard, () -> {
            phrases = false;
            render();
        });
        phrasesTab = button(R.string.text_tools_phrases, () -> {
            phrases = true;
            render();
        });
        tabs.addView(clipboardTab, weighted());
        tabs.addView(phrasesTab, weighted());
        addView(tabs);
        status = label(context.getString(R.string.text_tools_insert_only), 12);
        status.setPadding(dp(8), 0, dp(8), dp(4));
        addView(status);
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        content = new LinearLayout(context);
        content.setOrientation(VERTICAL);
        scroll.addView(content, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT));
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        if (allowClipboardCapture) captureClipboard();
        render();
    }

    public void release() {
        released = true;
        listener = null;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attachedOnce = true;
    }

    @Override protected void onDetachedFromWindow() {
        release();
        super.onDetachedFromWindow();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (attachedOnce && visibility != VISIBLE) release();
    }

    @Override protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (attachedOnce && visibility != VISIBLE) release();
    }

    private boolean active() {
        return !released && listener != null && isAttachedToWindow()
                && isShown() && getWindowVisibility() == VISIBLE;
    }

    private void captureClipboard() {
        try {
            ClipboardManager manager = (ClipboardManager) getContext()
                    .getSystemService(Context.CLIPBOARD_SERVICE);
            if (manager == null) return;
            ClipDescription description = manager.getPrimaryClipDescription();
            if (description == null) return;
            if (sensitive(description)) {
                captureNotice = R.string.text_tools_clipboard_sensitive;
                return;
            }
            if (!description.hasMimeType("text/plain")
                    && !description.hasMimeType("text/html")) return;
            ClipData clip = manager.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return;
            if (sensitive(clip.getDescription())) {
                captureNotice = R.string.text_tools_clipboard_sensitive;
                return;
            }
            CharSequence text = clip.getItemAt(0).getText();
            if (text == null || text.length() == 0) return;
            if (text.length() > QuickTextStore.MAX_TEXT_LENGTH) {
                captureNotice = R.string.text_tools_clipboard_too_long;
                return;
            }
            QuickTextStore.rememberClipboard(text.toString());
        } catch (IOException | RuntimeException e) {
            captureNotice = R.string.text_tools_clipboard_unavailable;
        }
    }

    private static boolean sensitive(ClipDescription description) {
        return description != null && description.getExtras() != null
                && description.getExtras().getBoolean("android.content.extra.IS_SENSITIVE", false);
    }

    private void render() {
        content.removeAllViews();
        clipboardTab.setSelected(!phrases);
        phrasesTab.setSelected(phrases);
        clipboardTab.setBackground(card(!phrases));
        phrasesTab.setBackground(card(phrases));
        status.setText(!phrases && captureNotice != 0 ? captureNotice
                : R.string.text_tools_insert_only);
        if (phrases) {
            try {
                List<QuickTextStore.Entry> entries = store.list();
                if (entries.isEmpty()) empty(R.string.text_tools_phrases_empty);
                for (QuickTextStore.Entry entry : entries) {
                    addCard(entry.text, () -> edit(entry.id), R.string.text_tools_edit,
                            () -> {
                                try {
                                    store.delete(entry.id);
                                    render();
                                } catch (IOException e) {
                                    error();
                                }
                            });
                }
            } catch (IOException e) {
                empty(R.string.text_tools_store_error);
            }
        } else {
            List<String> entries = QuickTextStore.clipboard();
            if (entries.isEmpty()) empty(R.string.text_tools_clipboard_empty);
            for (String text : entries) {
                addCard(text, () -> {
                    try {
                        store.add(text);
                        Toast.makeText(getContext(), R.string.text_tools_saved,
                                Toast.LENGTH_SHORT).show();
                    } catch (IOException e) {
                        error();
                    }
                }, R.string.text_tools_save_phrase, () -> {
                    QuickTextStore.deleteClipboard(text);
                    render();
                });
            }
        }
    }

    private void addCard(String text, Runnable action, int actionLabel, Runnable delete) {
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(VERTICAL);
        card.setPadding(dp(8), dp(4), dp(8), dp(4));
        card.setBackground(card(false));
        TextView body = label(text, 17);
        body.setMinHeight(dp(48));
        body.setMaxLines(4);
        body.setEllipsize(android.text.TextUtils.TruncateAt.END);
        body.setPadding(dp(8), dp(10), dp(8), dp(10));
        body.setFocusable(true);
        body.setBackgroundResource(android.R.drawable.list_selector_background);
        body.setOnClickListener(view -> {
            if (active()) listener.onInsert(text);
        });
        card.addView(body, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        LinearLayout actions = row();
        actions.addView(button(actionLabel, action), weighted());
        actions.addView(button(R.string.text_tools_delete, delete), weighted());
        card.addView(actions);
        LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        params.setMargins(0, dp(4), 0, dp(4));
        content.addView(card, params);
    }

    private void confirmClear() {
        content.removeAllViews();
        empty(phrases ? R.string.text_tools_clear_phrases_confirm
                : R.string.text_tools_clear_clipboard_confirm);
        content.addView(button(R.string.text_tools_confirm_clear, () -> {
            try {
                if (phrases) store.clear();
                else QuickTextStore.clearClipboard();
                render();
            } catch (IOException e) {
                error();
                render();
            }
        }));
        content.addView(button(R.string.text_tools_cancel, this::render));
    }

    private void edit(long id) {
        Context context = getContext();
        Intent intent = new Intent(context, QuickTextActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (id > 0) intent.putExtra(QuickTextActivity.EXTRA_RECORD_ID, id);
        close();
        try {
            context.startActivity(intent);
        } catch (RuntimeException e) {
            Toast.makeText(context, R.string.text_tools_open_error, Toast.LENGTH_LONG).show();
        }
    }

    private void close() {
        Listener current = listener;
        release();
        if (current != null) current.onClose();
    }

    private void error() {
        Toast.makeText(getContext(), R.string.text_tools_store_error, Toast.LENGTH_LONG).show();
    }

    private void empty(int resource) {
        TextView text = label(getContext().getString(resource), 15);
        text.setPadding(dp(12), dp(16), dp(12), dp(16));
        content.addView(text);
    }

    private TextView label(String text, int size) {
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setTextColor(foreground);
        view.setTextSize(size);
        return view;
    }

    private Button button(int label, Runnable action) {
        Button button = new Button(getContext());
        button.setText(label);
        button.setTextColor(foreground);
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(6), dp(4), dp(6), dp(4));
        button.setBackground(card(false));
        button.setOnClickListener(view -> {
            if (active()) action.run();
        });
        return button;
    }

    private GradientDrawable card(boolean selected) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(blend(background, foreground, selected ? 0.16f : 0.08f));
        drawable.setCornerRadius(dp(14));
        drawable.setStroke(dp(selected ? 2 : 1), selected ? accent
                : blend(background, foreground, 0.25f));
        return drawable;
    }

    private static int blend(int first, int second, float amount) {
        return Color.rgb((int) (Color.red(first) * (1 - amount) + Color.red(second) * amount),
                (int) (Color.green(first) * (1 - amount) + Color.green(second) * amount),
                (int) (Color.blue(first) * (1 - amount) + Color.blue(second) * amount));
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(HORIZONTAL);
        return row;
    }

    private LayoutParams weighted() {
        LayoutParams params = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
        params.setMargins(dp(2), dp(2), dp(2), dp(2));
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
