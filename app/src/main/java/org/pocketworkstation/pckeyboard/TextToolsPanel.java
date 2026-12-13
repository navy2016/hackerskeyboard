package org.pocketworkstation.pckeyboard;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import lu.knaff.alain.son_of_hacker.R;

public class TextToolsPanel extends LinearLayout {
    public interface Listener {
        void onInsert(String text);
        void onClose();
        boolean onBeginSelection();
        boolean onSelectionChanged(String text);
        void onEndSelection();
    }

    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean lastPhrases;
    private static final String[] SEARCH = {"", ""};
    private TextView selectionDone;

    static void setSearchFilter(boolean phrases, String query) {
        int tab = phrases ? 1 : 0;
        String normalized = TextSearch.query(query);
        if (!SEARCH[tab].equals(normalized)) {
            LAST_POSITION[tab] = 0;
            LAST_OFFSET[tab] = 0;
        }
        SEARCH[tab] = normalized;
        lastPhrases = phrases;
    }
    private static final int[] LAST_POSITION = new int[2];
    private static final int[] LAST_OFFSET = new int[2];
    private Listener listener;
    private final QuickTextStore store;
    private final boolean allowClipboardPersistence;
    private final int foreground;
    private final int background;
    private final int surface;
    private final int muted;
    private final int chipColor;
    private final int accent;
    private final int selectionColor;
    private final List<CardData> cards = new ArrayList<>();
    private ListView list;
    private CardsAdapter cardsAdapter;
    private TextView clipboardTab;
    private TextView phrasesTab;
    private PopupWindow popup;
    private CardRow openedRow;
    private boolean phrases = lastPhrases;
    private boolean released;
    private boolean attachedOnce;
    private boolean selecting;
    private boolean listScrolling;
    private boolean pendingClipboardRefresh;
    private final Runnable refreshClipboardWhenIdle = () -> {
        if (pendingClipboardRefresh && !listScrolling && active() && !selecting && !phrases) {
            pendingClipboardRefresh = false;
            refresh();
        }
    };
    private int captureNotice;
    private int renderGeneration;
    private String selectionSource;
    private List<TextSegments.Segment> segments;
    private boolean[] selected;
    private FlowChips flow;
    private ScrollView selectionScroll;
    private boolean[] appliedSelection;
    private boolean selectionLocked;

    public TextToolsPanel(Context context, Listener listener, boolean allowClipboardPersistence) {
        super(context);
        this.listener = listener;
        this.allowClipboardPersistence = allowClipboardPersistence;
        store = new QuickTextStore(new File(context.getNoBackupFilesDir(), "quick-text"),
                TextToolsPreferences.phraseLimit(context));
        int theme = KeyboardTheme.current(context);
        int base = KeyboardTheme.background(context, theme);
        boolean light = Color.red(base) * 0.299 + Color.green(base) * 0.587
                + Color.blue(base) * 0.114 > 150;
        background = light ? Color.rgb(239, 240, 242)
                : blend(base, Color.WHITE, 0.07f);
        foreground = light ? Color.rgb(36, 39, 42) : Color.rgb(241, 243, 245);
        surface = light ? Color.WHITE : blend(background, Color.WHITE, 0.065f);
        muted = light ? Color.rgb(97, 103, 109) : Color.rgb(181, 188, 195);
        chipColor = light ? Color.rgb(241, 242, 244) : blend(surface, Color.WHITE, 0.07f);
        accent = light ? Color.rgb(17, 117, 76) : Color.rgb(114, 225, 172);
        selectionColor = light ? Color.rgb(210, 241, 223) : Color.rgb(39, 77, 60);
        setOrientation(VERTICAL);
        setBackgroundColor(background);
        setPadding(dp(8), 0, dp(8), dp(4));
        if (Build.VERSION.SDK_INT >= 26) {
            setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        }
        render();
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            int notice = ClipboardAccess.capture(app, false, this.allowClipboardPersistence);
            MAIN.post(() -> {
                if (released) return;
                captureNotice = notice;
                if (!phrases) refresh();
            });
        });
    }

    public void release() {
        if (released) return;
        saveScroll();
        released = true;
        removeCallbacks(refreshClipboardWhenIdle);
        endSelection();
        listener = null;
        dismissPopup();
        closeReveal();
        selectionSource = null;
        segments = null;
        selected = null;
        appliedSelection = null;
        flow = null;
        selectionScroll = null;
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

    private void render() {
        if (released) return;
        dismissPopup();
        closeReveal();
        endSelection();
        selectionSource = null;
        segments = null;
        selected = null;
        appliedSelection = null;
        flow = null;
        selectionScroll = null;
        removeAllViews();
        listScrolling = false;
        pendingClipboardRefresh = false;
        removeCallbacks(refreshClipboardWhenIdle);
        int generation = ++renderGeneration;
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(icon(0, R.string.text_tools_return_keyboard, this::close), square());
        FrameLayout center = new FrameLayout(getContext()) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                if (getChildCount() > 0) {
                    getChildAt(0).getLayoutParams().width = Math.min(dp(216), MeasureSpec.getSize(widthSpec));
                }
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        LinearLayout tabs = row();
        tabs.setPadding(dp(3), dp(3), dp(3), dp(3));
        tabs.setBackground(shape(chipColor, 20));
        clipboardTab = tab(R.string.text_tools_clipboard, false);
        phrasesTab = tab(R.string.text_tools_phrases, true);
        tabs.addView(clipboardTab, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
        tabs.addView(phrasesTab, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
        FrameLayout.LayoutParams tabParams = new FrameLayout.LayoutParams(dp(216), dp(38), Gravity.CENTER);
        center.addView(tabs, tabParams);
        header.addView(center, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
        header.addView(icon(8, R.string.text_tools_search, this::search), square());
        header.addView(icon(1, R.string.text_tools_more, this::showTopMenu), square());
        addView(header, new LayoutParams(LayoutParams.MATCH_PARENT, dp(52)));

        String query = SEARCH[phrases ? 1 : 0];
        if (!query.isEmpty()) {
            LinearLayout filter = row();
            TextView text = label(getContext().getString(R.string.text_tools_search_filter, query), 13);
            text.setSingleLine(true);
            text.setEllipsize(TextUtils.TruncateAt.END);
            filter.addView(text, new LayoutParams(0, dp(40), 1));
            filter.addView(action(R.string.text_tools_search_clear, () -> {
                setSearchFilter(phrases, ""); render();
            }));
            addView(filter);
        }
        cards.clear();
        int emptyMessage = R.string.text_tools_working;
        FrameLayout container = new FrameLayout(getContext());
        list = new ListView(getContext());
        list.setDivider(null);
        list.setCacheColorHint(Color.TRANSPARENT);
        list.setSelector(android.R.color.transparent);
        list.setClipToPadding(false);
        list.setPadding(dp(2), dp(2), dp(2), dp(4));
        cardsAdapter = new CardsAdapter();
        list.setAdapter(cardsAdapter);
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int state) {
                listScrolling = state != SCROLL_STATE_IDLE;
                if (listScrolling) closeReveal();
                else if (pendingClipboardRefresh) post(refreshClipboardWhenIdle);
            }
            @Override public void onScroll(AbsListView view, int first, int visible, int total) {
            }
        });
        container.addView(list, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        TextView empty = label(getContext().getString(emptyMessage), 15);
        empty.setGravity(Gravity.CENTER);
        empty.setTextColor(muted);
        empty.setPadding(dp(24), dp(16), dp(24), dp(16));
        container.addView(empty, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        list.setEmptyView(empty);
        addView(container, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        int tab = phrases ? 1 : 0;
        list.setSelectionFromTop(LAST_POSITION[tab], LAST_OFFSET[tab]);
        final boolean requestedPhrases = phrases;
        final Context app = getContext().getApplicationContext();
        IO.execute(() -> {
            List<CardData> loaded = new ArrayList<>();
            int failure = 0;
            try {
                if (requestedPhrases) {
                    for (QuickTextStore.Entry entry : store.list()) {
                        if (TextSearch.matches(entry.text, query)) loaded.add(new CardData(entry.text, entry.id));
                    }
                } else {
                    for (String text : ClipboardAccess.list(app)) {
                        if (TextSearch.matches(text, query)) loaded.add(new CardData(text, -1));
                    }
                }
            } catch (IOException e) {
                failure = R.string.text_tools_store_error;
            }
            final int error = failure;
            MAIN.post(() -> {
                if (released || generation != renderGeneration || phrases != requestedPhrases
                        || !SEARCH[requestedPhrases ? 1 : 0].equals(query)) return;
                cards.clear();
                cards.addAll(loaded);
                empty.setText(getContext().getString(error != 0 ? error
                        : !query.isEmpty() && cards.isEmpty() ? R.string.text_tools_search_empty
                        : requestedPhrases ? R.string.text_tools_phrases_empty : R.string.text_tools_clipboard_empty));
                cardsAdapter.notifyDataSetChanged();
                if (active() && !requestedPhrases && captureNotice != 0 && !cards.isEmpty()) {
                    Toast.makeText(getContext(), captureNotice, Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private TextView tab(int resource, boolean target) {
        TextView view = action(resource, () -> switchTab(target));
        view.setTextSize(14);
        view.setMinHeight(0);
        view.setPadding(dp(4), 0, dp(4), 0);
        boolean checked = phrases == target;
        view.setSelected(checked);
        view.setTextColor(checked ? foreground : muted);
        view.setBackground(shape(checked ? surface : chipColor, 17));
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host,
                    android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.RadioButton");
                info.setCheckable(true);
                info.setChecked(checked);
            }
        });
        return view;
    }

    private void switchTab(boolean target) {
        if (phrases == target) return;
        saveScroll();
        phrases = target;
        lastPhrases = target;
        render();
    }

    private void saveScroll() {
        if (list == null || selecting) return;
        int tab = phrases ? 1 : 0;
        LAST_POSITION[tab] = list.getFirstVisiblePosition();
        View first = list.getChildAt(0);
        LAST_OFFSET[tab] = first == null ? 0 : first.getTop() - list.getPaddingTop();
        lastPhrases = phrases;
    }

    void clipboardChanged() {
        if (!active() || selecting || phrases) return;
        if (listScrolling) pendingClipboardRefresh = true;
        else refresh();
    }

    private void refresh() {
        saveScroll();
        render();
    }

    private void showTopMenu() {
        LinearLayout menu = menu();
        menu.addView(menuAction(R.string.text_tools_add_phrase, () -> edit(-1)));
        menu.addView(menuAction(R.string.text_tools_clear_tab, this::confirmClear));
        menu.addView(menuAction(R.string.text_tools_help, this::showHelp));
        showPopup(menu, false);
    }

    private void showHelp() {
        LinearLayout menu = menu();
        TextView help = label(getContext().getString(R.string.text_tools_help_body), 15);
        help.setPadding(dp(12), dp(8), dp(12), dp(8));
        menu.addView(help);
        menu.addView(menuAction(R.string.text_tools_done, this::dismissPopup));
        showPopup(menu, true);
    }

    private void showCardMenu(CardData data) {
        closeReveal();
        LinearLayout menu = menu();
        menu.setOrientation(HORIZONTAL);
        menu.setPadding(dp(4), dp(4), dp(4), dp(4));
        menu.addView(menuIcon(data.id > 0 ? 5 : 4, data.id > 0 ? R.string.text_tools_edit
                : R.string.text_tools_add_to_phrases, () -> primaryAction(data)), square());
        menu.addView(menuIcon(6, R.string.text_tools_select_words, () -> showSelection(data.text)), square());
        menu.addView(menuIcon(7, R.string.text_tools_delete, () -> delete(data)), square());
        showPopup(menu, false);
    }

    private void primaryAction(CardData data) {
        if (data.id > 0) {
            edit(data.id);
        } else {
            closeReveal();
            IO.execute(() -> {
                boolean failed = false;
                try { store.add(data.text); } catch (IOException e) { failed = true; }
                final boolean failure = failed;
                MAIN.post(() -> {
                    if (!active()) return;
                    if (failure) error();
                    else {
                        Toast.makeText(getContext(), R.string.text_tools_saved, Toast.LENGTH_SHORT).show();
                        refresh();
                    }
                });
            });
        }
    }

    private void delete(CardData data) {
        Context app = getContext().getApplicationContext();
        IO.execute(() -> {
            boolean failed = false;
            try {
                if (data.id > 0) store.delete(data.id);
                else ClipboardAccess.delete(app, data.text);
            } catch (IOException e) { failed = true; }
            final boolean failure = failed;
            MAIN.post(() -> {
                if (!active()) return;
                if (failure) error(); else refresh();
            });
        });
    }

    private void confirmClear() {
        boolean clearPhrases = phrases;
        LinearLayout menu = menu();
        TextView warning = label(getContext().getString(clearPhrases
                ? R.string.text_tools_clear_phrases_confirm : R.string.text_tools_clear_clipboard_confirm), 16);
        warning.setPadding(dp(12), dp(12), dp(12), dp(12));
        menu.addView(warning);
        LinearLayout buttons = row();
        buttons.addView(menuAction(R.string.text_tools_cancel, this::dismissPopup), weighted());
        buttons.addView(menuAction(R.string.text_tools_confirm_clear, () -> {
            Context app = getContext().getApplicationContext();
            IO.execute(() -> {
                boolean failed = false;
                try {
                    if (clearPhrases) store.clear();
                    else ClipboardAccess.clear(app);
                } catch (IOException e) { failed = true; }
                final boolean failure = failed;
                MAIN.post(() -> {
                    if (!active()) return;
                    if (failure) { error(); return; }
                    LAST_POSITION[clearPhrases ? 1 : 0] = 0;
                    LAST_OFFSET[clearPhrases ? 1 : 0] = 0;
                    render();
                });
            });
        }), weighted());
        menu.addView(buttons);
        showPopup(menu, true);
    }

    private LinearLayout menu() {
        LinearLayout menu = new LinearLayout(getContext());
        menu.setOrientation(VERTICAL);
        menu.setPadding(dp(8), dp(8), dp(8), dp(8));
        menu.setBackground(shape(surface, 20));
        return menu;
    }

    private TextView menuAction(int resource, Runnable runnable) {
        TextView item = action(resource, () -> {
            dismissPopup();
            runnable.run();
        });
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(12), 0, dp(12), 0);
        item.setSingleLine(true);
        item.setEllipsize(TextUtils.TruncateAt.END);
        item.setHeight(dp(48));
        return item;
    }

    private View menuIcon(int type, int resource, Runnable runnable) {
        return icon(type, resource, () -> {
            dismissPopup();
            runnable.run();
        });
    }

    private void showPopup(LinearLayout content, boolean centered) {
        dismissPopup();
        if (!active()) return;
        ScrollView scroll = new ScrollView(getContext());
        scroll.setFillViewport(false);
        scroll.addView(content);
        content.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int desiredWidth = centered ? dp(344) : content.getOrientation() == HORIZONTAL
                ? content.getMeasuredWidth() : Math.max(dp(176), content.getMeasuredWidth());
        if (!centered) desiredWidth = Math.min(dp(240), desiredWidth);
        int width = Math.min(desiredWidth, Math.max(dp(48), getWidth() - dp(24)));
        content.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int height = Math.min(content.getMeasuredHeight(), Math.max(dp(48), getHeight() - dp(16)));
        PopupWindow window = new PopupWindow(scroll, width, height, true);
        popup = window;
        window.setBackgroundDrawable(shape(surface, 20));
        window.setElevation(dp(8));
        window.setOutsideTouchable(true);
        window.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        window.setWindowLayoutType(WindowManager.LayoutParams.TYPE_APPLICATION_PANEL);
        window.setOnDismissListener(() -> {
            if (popup == window) popup = null;
        });
        int[] location = new int[2];
        getLocationInWindow(location);
        int x = location[0] + (centered ? (getWidth() - width) / 2 : getWidth() - width - dp(8));
        int y = location[1] + (centered ? (getHeight() - height) / 2 : Math.min(dp(48), getHeight() - height));
        try {
            window.showAtLocation(this, Gravity.TOP | Gravity.LEFT, x, y);
        } catch (WindowManager.BadTokenException | IllegalArgumentException e) {
            dismissPopup();
        }
    }

    private void dismissPopup() {
        PopupWindow window = popup;
        popup = null;
        if (window != null) window.dismiss();
    }

    private void endSelection() {
        if (!selecting) return;
        selecting = false;
        if (listener != null) listener.onEndSelection();
    }

    private void showSelection(String source) {
        if (!active() || selecting) return;
        if (!listener.onBeginSelection()) {
            Toast.makeText(getContext(), R.string.text_tools_selection_unavailable, Toast.LENGTH_SHORT).show();
            return;
        }
        saveScroll();
        closeReveal();
        dismissPopup();
        selecting = true;
        renderGeneration++;
        selectionSource = source;
        segments = TextSegments.split(source);
        selected = new boolean[segments.size()];
        appliedSelection = selected.clone();
        selectionLocked = false;
        removeAllViews();
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(icon(3, R.string.text_tools_back_to_cards, this::render), square());
        TextView title = label(getContext().getString(R.string.text_tools_slide_select), 17);
        title.setGravity(Gravity.CENTER);
        header.addView(title, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
        selectionDone = action(R.string.text_tools_done, this::close);
        selectionDone.setVisibility(View.INVISIBLE);
        header.addView(selectionDone, new LayoutParams(dp(64), dp(48)));
        addView(header, new LayoutParams(LayoutParams.MATCH_PARENT, dp(48)));
        selectionScroll = new ScrollView(getContext());
        selectionScroll.setFillViewport(true);
        selectionScroll.setBackground(shape(surface, 20));
        flow = new FlowChips();
        flow.setPadding(dp(6), dp(4), dp(6), dp(4));
        for (int i = 0; i < segments.size(); i++) {
            final int index = i;
            TextView chip = chip(segments.get(i).text(source));
            chip.setOnClickListener(view -> {
                if (!active() || selected == null || selectionLocked) return;
                selected[index] = !selected[index];
                updateSelection();
            });
            chip.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View host,
                        android.view.accessibility.AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setClassName("android.widget.CheckBox");
                    info.setCheckable(true);
                    info.setChecked(selected != null && selected[index]);
                }
            });
            flow.addView(chip, new ViewGroup.LayoutParams(LayoutParams.WRAP_CONTENT, dp(48)));
        }
        selectionScroll.addView(flow, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        LayoutParams selectParams = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1);
        selectParams.setMargins(dp(2), 0, dp(2), 0);
        addView(selectionScroll, selectParams);
        updateSelection();
    }

    private void updateSelection() {
        if (selected == null || flow == null || selectionLocked || !active()) return;
        if (!Arrays.equals(selected, appliedSelection)) {
            boolean applied = listener.onSelectionChanged(
                    TextSegments.selectedText(selectionSource, segments, selected));
            if (released || selected == null || flow == null) return;
            if (applied) {
                appliedSelection = selected.clone();
            } else {
                selected = appliedSelection.clone();
                selectionLocked = true;
                Toast.makeText(getContext(), R.string.text_tools_selection_changed, Toast.LENGTH_LONG).show();
            }
        }
        boolean hasSelection = false;
        for (boolean value : selected) hasSelection |= value;
        if (selectionDone != null) selectionDone.setVisibility(hasSelection ? View.VISIBLE : View.INVISIBLE);
        for (int i = 0; i < selected.length; i++) {
            TextView chip = (TextView) flow.getChildAt(i);
            chip.setSelected(selected[i]);
            chip.setTextColor(selected[i] ? accent : foreground);
            GradientDrawable drawable = shape(selected[i] ? selectionColor : chipColor, 12);
            if (selected[i]) drawable.setStroke(dp(1), accent);
            chip.setBackground(new InsetDrawable(drawable, 0, dp(2), 0, dp(2)));
            chip.setEnabled(!selectionLocked);
        }
    }

    private void search() {
        saveScroll();
        Context context = getContext();
        Intent intent = new Intent(context, QuickTextActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(QuickTextActivity.EXTRA_SEARCH, true)
                .putExtra(QuickTextActivity.EXTRA_SEARCH_CLIPBOARD, !phrases)
                .putExtra(QuickTextActivity.EXTRA_QUERIES, SEARCH.clone());
        String token = context instanceof LatinIME ? ((LatinIME) context).prepareTextToolsReturn() : null;
        if (token != null) intent.putExtra(QuickTextActivity.EXTRA_RETURN_TOKEN, token);
        try { context.startActivity(intent); dismissPopup(); close(); }
        catch (RuntimeException e) {
            if (context instanceof LatinIME) ((LatinIME) context).cancelTextToolsReturn(token);
            Toast.makeText(context, R.string.text_tools_open_error, Toast.LENGTH_LONG).show();
        }
    }

    private void edit(long id) {
        saveScroll();
        Context context = getContext();
        Intent intent = new Intent(context, QuickTextActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (id > 0) intent.putExtra(QuickTextActivity.EXTRA_RECORD_ID, id);
        String returnToken = context instanceof LatinIME ? ((LatinIME) context).prepareTextToolsReturn() : null;
        if (returnToken != null) intent.putExtra(QuickTextActivity.EXTRA_RETURN_TOKEN, returnToken);
        try {
            context.startActivity(intent);
            close();
        } catch (RuntimeException e) {
            if (context instanceof LatinIME) ((LatinIME) context).cancelTextToolsReturn(returnToken);
            Toast.makeText(context, R.string.text_tools_open_error, Toast.LENGTH_LONG).show();
        }
    }

    private void close() {
        Listener current = listener;
        release();
        if (current != null) current.onClose();
    }

    private void closeReveal() {
        if (openedRow == null) return;
        CardRow row = openedRow;
        openedRow = null;
        row.reveal(false);
    }

    private void error() {
        Toast.makeText(getContext(), R.string.text_tools_store_error, Toast.LENGTH_LONG).show();
    }

    private TextView label(String text, int size) {
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setTextColor(foreground);
        view.setTextSize(size);
        view.setIncludeFontPadding(false);
        return view;
    }

    private TextView action(int resource, Runnable runnable) {
        TextView view = label(getContext().getString(resource), 15);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(48));
        view.setPadding(dp(8), dp(4), dp(8), dp(4));
        view.setFocusable(true);
        view.setBackgroundResource(android.R.drawable.list_selector_background);
        view.setOnClickListener(ignored -> {
            if (active()) runnable.run();
        });
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host,
                    android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.Button");
            }
        });
        return view;
    }

    private View icon(int type, int description, Runnable runnable) {
        IconView icon = new IconView(type);
        icon.setContentDescription(getContext().getString(description));
        icon.setFocusable(true);
        if (Build.VERSION.SDK_INT >= 26) {
            icon.setTooltipText(getContext().getString(description));
        } else {
            icon.setOnLongClickListener(view -> {
                if (active()) Toast.makeText(getContext(), description, Toast.LENGTH_SHORT).show();
                return true;
            });
        }
        icon.setOnClickListener(view -> {
            if (active()) runnable.run();
        });
        return icon;
    }

    private TextView chip(String text) {
        TextView chip = label(text, 16);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setMaxWidth(dp(260));
        chip.setMinWidth(dp(40));
        chip.setMinHeight(dp(48));
        chip.setPadding(dp(8), dp(4), dp(8), dp(4));
        chip.setBackground(new InsetDrawable(shape(chipColor, 12), 0, dp(2), 0, dp(2)));
        chip.setContentDescription(text);
        chip.setFocusable(true);
        return chip;
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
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
        return new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
    }

    private LayoutParams square() {
        return new LayoutParams(dp(48), dp(48));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static final class CardData {
        final String text;
        final long id;
        private List<TextSegments.Segment> pieces;

        List<TextSegments.Segment> pieces() {
            if (pieces == null) pieces = TextSegments.split(text);
            return pieces;
        }

        CardData(String text, long id) {
            this.text = text;
            this.id = id;
        }
    }

    private final class CardsAdapter extends BaseAdapter {
        @Override public int getCount() { return cards.size(); }
        @Override public Object getItem(int position) { return cards.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int position) { return false; }
        @Override public View getView(int position, View convertView, ViewGroup parent) {
            CardRow row = convertView instanceof CardRow ? (CardRow) convertView : new CardRow();
            row.bind(cards.get(position));
            return row;
        }
    }

    private final class CardRow extends FrameLayout {
        private final LinearLayout front;
        private final LinearLayout operations;
        private final TextView body;
        private final TextChipStrip chips;
        private View primary;
        private CardData data;
        private float downX;
        private float downY;
        private boolean eligible;
        private boolean dragging;
        private boolean opened;
        private float startTranslation;
        private boolean startedOpened;
        private final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();

        CardRow() {
            super(TextToolsPanel.this.getContext());
            setPadding(0, 0, 0, dp(8));
            setClipChildren(true);
            operations = row();
            operations.setGravity(Gravity.CENTER_VERTICAL);
            operations.setBackground(shape(chipColor, 18));
            FrameLayout.LayoutParams operationParams = new FrameLayout.LayoutParams(dp(144), LayoutParams.MATCH_PARENT, Gravity.RIGHT);
            addView(operations, operationParams);
            front = new LinearLayout(getContext());
            front.setOrientation(VERTICAL);
            front.setBackground(shape(surface, 18));
            front.setPadding(dp(10), dp(2), dp(4), dp(10));
            LinearLayout headline = row();
            headline.setGravity(Gravity.CENTER_VERTICAL);
            body = label("", 18);
            body.setSingleLine(true);
            body.setEllipsize(TextUtils.TruncateAt.END);
            body.setGravity(Gravity.CENTER_VERTICAL);
            body.setPadding(dp(6), 0, dp(6), 0);
            body.setFocusable(true);
            body.setOnClickListener(view -> {
                if (!active()) return;
                if (opened) closeReveal();
                else listener.onInsert(data.text);
            });
            body.setOnLongClickListener(view -> {
                if (active()) showSelection(data.text);
                return true;
            });
            headline.addView(body, new LinearLayout.LayoutParams(0, dp(48), 1));
            headline.addView(icon(2, R.string.text_tools_card_more, () -> showCardMenu(data)), square());
            front.addView(headline);
            chips = new TextChipStrip(getContext(), foreground, chipColor,
                    text -> { if (active()) listener.onInsert(text); },
                    () -> { if (active()) showSelection(data.text); });
            front.addView(chips, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(50)));
            operations.addView(icon(6, R.string.text_tools_select_words,
                    () -> showSelection(data.text)), square());
            operations.addView(icon(7, R.string.text_tools_delete, () -> delete(data)), square());
            addView(front, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }

        void bind(CardData card) {
            if (data == card) return;
            if (openedRow == this) openedRow = null;
            reveal(false);
            data = card;
            int previewEnd = Math.min(256, card.text.length());
            if (previewEnd < card.text.length() && Character.isHighSurrogate(card.text.charAt(previewEnd - 1))) previewEnd--;
            body.setText(card.text.substring(0, previewEnd));
            body.setContentDescription(getContext().getString(R.string.text_tools_insert_card, card.text));
            if (primary == null) {
                primary = icon(card.id > 0 ? 5 : 4,
                        card.id > 0 ? R.string.text_tools_edit : R.string.text_tools_add_to_phrases,
                        () -> primaryAction(data));
                operations.addView(primary, 0, square());
            }
            List<TextSegments.Segment> pieces = card.pieces();
            boolean showChips = pieces.size() > 1;
            chips.setVisibility(showChips ? VISIBLE : GONE);
            front.setPadding(dp(10), dp(showChips ? 2 : 6), dp(4), dp(10));
            chips.bind(card.text, showChips ? pieces : java.util.Collections.emptyList());
        }

        void reveal(boolean value) {
            opened = value;
            front.animate().cancel();
            front.setTranslationX(value ? -revealWidth() : 0);
            operations.setVisibility(value ? VISIBLE : INVISIBLE);
            if (value) openedRow = this;
        }

        private int revealWidth() {
            return dp(144);
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            ViewGroup.LayoutParams params = operations.getLayoutParams();
            if (params.width != revealWidth()) {
                params.width = revealWidth();
                operations.setLayoutParams(params);
            }
            if (opened) front.setTranslationX(-revealWidth());
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            if (!active()) return false;
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                downX = event.getX();
                downY = event.getY();
                dragging = false;
                startedOpened = opened;
                startTranslation = front.getTranslationX();
                eligible = opened ? downY < dp(52) || downX >= getWidth() - revealWidth()
                        : downY < dp(52) && downX < getWidth() - dp(52);
            } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE && eligible) {
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                if (Math.abs(dy) > slop && Math.abs(dy) >= Math.abs(dx)) eligible = false;
                if ((startedOpened ? Math.abs(dx) > slop : dx < -slop)
                        && Math.abs(dx) > Math.abs(dy) * 1.4f) {
                    if (openedRow != this) closeReveal();
                    dragging = true;
                    operations.setVisibility(VISIBLE);
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
            }
            return false;
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (!dragging || !active()) return false;
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                front.setTranslationX(Math.max(-revealWidth(), Math.min(0,
                        startTranslation + event.getX() - downX)));
            } else if (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                float delta = event.getX() - downX;
                boolean show = event.getActionMasked() == MotionEvent.ACTION_CANCEL ? startedOpened
                        : startedOpened ? delta < dp(40) : delta < -dp(40);
                if (openedRow == this && !show) openedRow = null;
                reveal(show);
                dragging = false;
                getParent().requestDisallowInterceptTouchEvent(false);
            }
            return true;
        }
    }

    private final class FlowChips extends ViewGroup {
        private int anchor = -1;
        private int focus = -1;
        private boolean dragging;
        private boolean[] beforeDrag;
        private float downX;
        private float downY;
        private float dragX;
        private float viewportY;
        private final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        private final Runnable autoScroll = new Runnable() {
            @Override public void run() {
                if (!dragging || !canDrag()) return;
                float visibleY = viewportY - selectionScroll.getScrollY();
                int delta = visibleY < dp(24) ? -dp(12)
                        : visibleY > selectionScroll.getHeight() - dp(24) ? dp(12) : 0;
                if (delta == 0) return;
                int previous = selectionScroll.getScrollY();
                selectionScroll.scrollBy(0, delta);
                if (selectionScroll.getScrollY() == previous) return;
                viewportY += selectionScroll.getScrollY() - previous;
                applyDrag();
                if (canDrag()) postOnAnimation(this);
            }
        };

        FlowChips() {
            super(TextToolsPanel.this.getContext());
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int usable = Math.max(0, width - getPaddingLeft() - getPaddingRight());
            int x = 0;
            int y = getPaddingTop();
            int rowHeight = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                child.measure(MeasureSpec.makeMeasureSpec(usable, MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(dp(48), MeasureSpec.EXACTLY));
                if (x > 0 && x + child.getMeasuredWidth() > usable) {
                    y += rowHeight;
                    x = 0;
                    rowHeight = 0;
                }
                x += child.getMeasuredWidth() + dp(4);
                rowHeight = Math.max(rowHeight, child.getMeasuredHeight());
            }
            setMeasuredDimension(width, resolveSize(y + rowHeight + getPaddingBottom(), heightSpec));
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int x = getPaddingLeft();
            int y = getPaddingTop();
            int rowHeight = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (x > getPaddingLeft() && x + child.getMeasuredWidth() > getWidth() - getPaddingRight()) {
                    y += rowHeight;
                    x = getPaddingLeft();
                    rowHeight = 0;
                }
                child.layout(x, y, x + child.getMeasuredWidth(), y + child.getMeasuredHeight());
                x += child.getMeasuredWidth() + dp(4);
                rowHeight = Math.max(rowHeight, child.getMeasuredHeight());
            }
        }

        private int hit(float x, float y) {
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (x >= child.getLeft() && x <= child.getRight()
                        && y >= child.getTop() && y <= child.getBottom()) return i;
            }
            return -1;
        }

        private int nearestHit(float x, float y) {
            int nearest = -1;
            float bestY = Float.MAX_VALUE;
            float bestX = Float.MAX_VALUE;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                float dy = Math.max(0, Math.max(child.getTop() - y, y - child.getBottom()));
                float dx = Math.max(0, Math.max(child.getLeft() - x, x - child.getRight()));
                if (dy < bestY || dy == bestY && dx < bestX) {
                    nearest = i;
                    bestY = dy;
                    bestX = dx;
                }
            }
            return nearest;
        }

        private boolean canDrag() {
            return active() && flow == this && selected != null && !selectionLocked
                    && selectionScroll != null && beforeDrag != null && anchor >= 0;
        }

        private void applyDrag() {
            if (!canDrag()) return;
            int target = nearestHit(dragX, viewportY);
            if (target < 0 || target == focus) return;
            focus = target;
            selected = TextSegments.dragSelection(beforeDrag, anchor, focus);
            updateSelection();
        }

        private void finishDrag() {
            removeCallbacks(autoScroll);
            dragging = false;
            anchor = -1;
            focus = -1;
            beforeDrag = null;
            super.requestDisallowInterceptTouchEvent(false);
        }

        @Override public void requestDisallowInterceptTouchEvent(boolean disallowIntercept) {
            super.requestDisallowInterceptTouchEvent(anchor >= 0 || disallowIntercept);
        }

        @Override protected void onDetachedFromWindow() {
            finishDrag();
            super.onDetachedFromWindow();
        }

        @Override public boolean dispatchTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                finishDrag();
                if (active() && selected != null && !selectionLocked) {
                    anchor = hit(event.getX(), event.getY());
                    downX = event.getX();
                    downY = event.getY();
                    if (anchor >= 0) {
                        beforeDrag = selected.clone();
                        super.requestDisallowInterceptTouchEvent(true);
                    }
                }
            }
            if (action == MotionEvent.ACTION_MOVE && !dragging && canDrag()
                    && (Math.abs(event.getX() - downX) > slop
                    || Math.abs(event.getY() - downY) > slop)) {
                dragging = true;
                MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
            }
            if (dragging) {
                removeCallbacks(autoScroll);
                if (canDrag()) {
                    if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
                        dragX = event.getX();
                        viewportY = event.getY();
                        applyDrag();
                        if (action == MotionEvent.ACTION_MOVE && canDrag()) postOnAnimation(autoScroll);
                    } else if (action == MotionEvent.ACTION_CANCEL) {
                        selected = beforeDrag.clone();
                        updateSelection();
                    }
                }
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) finishDrag();
                return true;
            }
            boolean handled = super.dispatchTouchEvent(event);
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) finishDrag();
            return handled;
        }
    }

    private final class IconView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int type;

        IconView(int type) {
            super(TextToolsPanel.this.getContext());
            this.type = type;
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float x = getWidth() / 2f;
            float y = getHeight() / 2f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(type == 2 ? surface : chipColor);
            canvas.drawCircle(x, y, dp(16), paint);
            paint.setColor(foreground);
            paint.setStrokeWidth(dp(2));
            paint.setStrokeCap(Paint.Cap.ROUND);
            if (type == 0) {
                canvas.drawLine(x - dp(6), y + dp(2), x, y - dp(4), paint);
                canvas.drawLine(x, y - dp(4), x + dp(6), y + dp(2), paint);
            } else if (type == 3) {
                canvas.drawLine(x + dp(3), y - dp(6), x - dp(3), y, paint);
                canvas.drawLine(x - dp(3), y, x + dp(3), y + dp(6), paint);
            } else if (type == 4) {
                canvas.drawLine(x - dp(7), y, x + dp(7), y, paint);
                canvas.drawLine(x, y - dp(7), x, y + dp(7), paint);
            } else if (type == 5) {
                paint.setStyle(Paint.Style.STROKE);
                canvas.drawLine(x - dp(6), y + dp(5), x + dp(5), y - dp(6), paint);
                canvas.drawLine(x - dp(4), y + dp(7), x + dp(7), y - dp(4), paint);
                canvas.drawLine(x + dp(5), y - dp(6), x + dp(7), y - dp(4), paint);
                canvas.drawLine(x - dp(6), y + dp(5), x - dp(7), y + dp(8), paint);
                canvas.drawLine(x - dp(7), y + dp(8), x - dp(4), y + dp(7), paint);
            } else if (type == 6) {
                paint.setStyle(Paint.Style.STROKE);
                canvas.drawLine(x - dp(7), y - dp(7), x - dp(7), y + dp(7), paint);
                canvas.drawLine(x + dp(7), y - dp(7), x + dp(7), y + dp(7), paint);
                canvas.drawLine(x - dp(3), y - dp(4), x + dp(3), y - dp(4), paint);
                canvas.drawLine(x, y - dp(4), x, y + dp(4), paint);
                canvas.drawLine(x - dp(3), y + dp(4), x + dp(3), y + dp(4), paint);
            } else if (type == 8) {
                paint.setStyle(Paint.Style.STROKE);
                canvas.drawCircle(x - dp(2), y - dp(2), dp(5), paint);
                canvas.drawLine(x + dp(2), y + dp(2), x + dp(7), y + dp(7), paint);
            } else if (type == 7) {
                paint.setStyle(Paint.Style.STROKE);
                canvas.drawRect(x - dp(5), y - dp(4), x + dp(5), y + dp(7), paint);
                canvas.drawLine(x - dp(7), y - dp(6), x + dp(7), y - dp(6), paint);
                canvas.drawLine(x - dp(2), y - dp(8), x + dp(2), y - dp(8), paint);
            } else {
                for (int i = -1; i <= 1; i++) {
                    canvas.drawCircle(x + (type == 1 ? dp(5) * i : 0),
                            y + (type == 2 ? dp(5) * i : 0), dp(1), paint);
                }
            }
        }

        @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.Button");
        }
    }
}
