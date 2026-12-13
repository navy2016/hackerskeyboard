package org.pocketworkstation.pckeyboard;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableString;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.PopupMenu;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import lu.knaff.alain.son_of_hacker.R;

public class QuickTextActivity extends Activity {
    public static final String EXTRA_RECORD_ID = "quick_text_record_id";
    public static final String EXTRA_RETURN_TOKEN = "quick_text_return_token";
    public static final String EXTRA_SEARCH = "search_text_tools";
    public static final String EXTRA_SEARCH_CLIPBOARD = "search_clipboard";
    public static final String EXTRA_QUERIES = "search_queries";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long SEARCH_DEBOUNCE_MS = 120;
    private static final int RESULTS = 0, PREVIEW = 1, EDITOR = 2;

    private static final class Session {
        QuickTextActivity owner;
        final TextSearchModel model = new TextSearchModel();
        String[] queries = {"", ""};
        int[] positions = new int[2], offsets = new int[2];
        boolean clipboard, management, selecting, busy, readError, loading;
        int page, generation;
        long editingId = -1;
        String draft = "", original = "";
        TextSearchModel.Record preview;
        Consumer<QuickTextActivity> completion;
    }

    private Session session;
    private QuickTextStore store;
    private LinearLayout root, selectionBar;
    private EditText editor, search;
    private ListView list;
    private TextView status;
    private ResultAdapter adapter;
    private List<TextSearchModel.Record> visible = Collections.emptyList();
    private int foreground, background, muted, accent;
    private boolean returning;
    private int searchGeneration;
    private int pendingSearchGeneration;
    private final Runnable applySearchFilter = () -> {
        int generation = searchGeneration;
        if (generation == pendingSearchGeneration && session != null && session.page == RESULTS) {
            updateResults(true);
        }
    };

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT >= 33) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        store = new QuickTextStore(new File(getNoBackupFilesDir(), "quick-text"), TextToolsPreferences.phraseLimit(this));
        int theme = KeyboardTheme.current(this);
        background = KeyboardTheme.background(this, theme);
        foreground = KeyboardTheme.text(this, theme);
        accent = KeyboardTheme.accent(this, theme);
        boolean light = Color.red(background) + Color.green(background) + Color.blue(background) > 450;
        muted = light ? Color.rgb(105, 111, 117) : Color.rgb(160, 166, 172);
        session = (Session) getLastNonConfigurationInstance();
        if (session == null) {
            session = new Session();
            session.management = getIntent().getBooleanExtra(EXTRA_SEARCH, false);
            session.clipboard = getIntent().getBooleanExtra(EXTRA_SEARCH_CLIPBOARD, false);
            String[] queries = getIntent().getStringArrayExtra(EXTRA_QUERIES);
            if (queries != null && queries.length == 2) session.queries = queries.clone();
            session.page = session.management ? RESULTS : EDITOR;
            session.editingId = getIntent().getLongExtra(EXTRA_RECORD_ID, -1);
            if (saved != null) {
                session.clipboard = saved.getBoolean("clipboard");
                session.page = saved.getInt("page");
                session.queries = saved.getStringArray("queries");
                session.positions = saved.getIntArray("positions");
                session.offsets = saved.getIntArray("offsets");
                session.editingId = saved.getLong("record_id", -1);
                session.draft = saved.getString("draft", "");
                session.original = saved.getString("original", "");
                String text = saved.getString("preview_text");
                if (text != null) session.preview = new TextSearchModel.Record(
                        saved.getLong("preview_id"), text, saved.getBoolean("preview_clipboard"));
            }
        }
        session.owner = this;
        if (session.completion != null) {
            Consumer<QuickTextActivity> completion = session.completion;
            session.completion = null;
            render();
            completion.accept(this);
        } else if (session.page == EDITOR && saved == null && getLastNonConfigurationInstance() == null) {
            openEditor(session.editingId, null);
        } else render();
    }

    @Override protected void onResume() {
        super.onResume();
        if (session.page == RESULTS && !session.busy) reload();
    }

    @Override public Object onRetainNonConfigurationInstance() { rememberView(); return session; }

    @Override protected void onSaveInstanceState(Bundle state) {
        rememberView();
        state.putBoolean("clipboard", session.clipboard);
        state.putInt("page", session.page);
        state.putStringArray("queries", session.queries);
        state.putIntArray("positions", session.positions);
        state.putIntArray("offsets", session.offsets);
        state.putLong("record_id", session.editingId);
        state.putString("draft", session.draft);
        state.putString("original", session.original);
        if (session.preview != null) {
            state.putString("preview_text", session.preview.text);
            state.putLong("preview_id", session.preview.id);
            state.putBoolean("preview_clipboard", session.preview.clipboard);
        }
        super.onSaveInstanceState(state);
    }

    private void rememberView() {
        if (editor != null) session.draft = editor.getText().toString();
        if (list != null && !visible.isEmpty()) {
            int tab = tab();
            session.positions[tab] = list.getFirstVisiblePosition();
            View first = list.getChildAt(0);
            session.offsets[tab] = first == null ? 0 : first.getTop();
        }
    }

    private int tab() { return session.clipboard ? 0 : 1; }

    private void createRoot(int title, int actionLabel, String glyph, Runnable action) {
        hideKeyboard();
        editor = null; search = null; list = null; status = null; adapter = null;
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);
        root.setPadding(dp(12), dp(8), dp(12), dp(12));
        if (Build.VERSION.SDK_INT >= 35) root.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                    | android.view.WindowInsets.Type.displayCutout());
            view.setPadding(dp(12) + bars.left, dp(8) + bars.top, dp(12) + bars.right, dp(12) + bars.bottom);
            return insets;
        });
        setContentView(root);
        if (title == 0) return;
        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.addView(icon("‹", R.string.text_tools_back, this::back));
        TextView heading = label(getString(title), 19, foreground);
        heading.setSingleLine(true);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        toolbar.addView(heading, new LinearLayout.LayoutParams(0, dp(52), 1));
        toolbar.addView(icon(glyph, actionLabel, action));
        root.addView(toolbar);
    }

    private void render() {
        if (session.page == EDITOR) showEditor();
        else if (session.page == PREVIEW && session.preview != null) showPreview();
        else showSearch();
    }

    private void showSearch() {
        session.page = RESULTS;
        createRoot(0, 0, "", () -> { });
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(icon("‹", R.string.text_tools_back, this::back));
        search = input();
        search.setSingleLine(true);
        search.setTextSize(17);
        search.setHint(R.string.text_tools_search);
        search.setText(session.queries[tab()]);
        bar.addView(search, new LinearLayout.LayoutParams(0, dp(48), 1));
        TextView clear = icon("×", R.string.text_tools_search_clear, () -> search.setText(""));
        clear.setVisibility(search.length() == 0 ? View.GONE : View.VISIBLE);
        bar.addView(clear);
        TextView more = icon("⋮", R.string.text_tools_more, () -> { });
        more.setOnClickListener(view -> { if (!session.busy) showSearchMenu(view); });
        bar.addView(more);
        root.addView(bar);
        LinearLayout tabs = new LinearLayout(this);
        for (int i = 0; i < 2; i++) {
            final int target = i;
            TextView button = label(getString(i == 0 ? R.string.text_tools_clipboard : R.string.text_tools_phrases), 16,
                    i == tab() ? accent : muted);
            button.setGravity(Gravity.CENTER);
            button.setSelected(i == tab());
            button.setOnClickListener(view -> {
                if (session.busy || target == tab()) return;
                rememberView();
                session.clipboard = target == 0;
                session.selecting = false;
                session.model.clearSelection();
                showSearch(); reload();
            });
            tabs.addView(button, new LinearLayout.LayoutParams(0, dp(48), 1));
        }
        root.addView(tabs);
        status = label("", 13, muted);
        status.setMinHeight(dp(32));
        status.setOnClickListener(view -> { if (!session.busy) reload(); });
        root.addView(status);
        list = new ListView(this);
        list.setDivider(null);
        list.setCacheColorHint(Color.TRANSPARENT);
        list.setSaveEnabled(false);
        adapter = new ResultAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (session.busy) return;
            TextSearchModel.Record record = visible.get(position);
            if (session.selecting) { session.model.toggle(record); updateResults(false); }
            else insertRecord(record);
        });
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            if (session.busy) return true;
            session.selecting = true;
            session.model.toggle(visible.get(position));
            updateResults(false);
            return true;
        });
        list.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            boolean swiping;
            View touched;
            TextSearchModel.Record target;
            final int slop = ViewConfiguration.get(QuickTextActivity.this).getScaledTouchSlop();

            @Override public boolean onTouch(View view, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    downX = event.getX(); downY = event.getY(); swiping = false;
                    int position = list.pointToPosition((int) downX, (int) downY);
                    target = position >= 0 && position < visible.size() ? visible.get(position) : null;
                    touched = target == null ? null : list.getChildAt(position - list.getFirstVisiblePosition());
                } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    float dx = event.getX() - downX, dy = event.getY() - downY;
                    if (!swiping && Math.abs(dy) > slop && Math.abs(dy) >= Math.abs(dx)) target = null;
                    if (!session.busy && !session.selecting && target != null
                            && dx < -slop && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                        if (!swiping) {
                            MotionEvent cancel = MotionEvent.obtain(event);
                            cancel.setAction(MotionEvent.ACTION_CANCEL);
                            list.onTouchEvent(cancel);
                            cancel.recycle();
                            swiping = true;
                            list.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                    }
                    if (swiping && touched != null) touched.setTranslationX(Math.max(-dp(64), Math.min(0, dx)));
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    if (touched != null) touched.setTranslationX(0);
                    if (swiping) {
                        list.getParent().requestDisallowInterceptTouchEvent(false);
                        boolean preview = event.getActionMasked() == MotionEvent.ACTION_UP
                                && downX - event.getX() >= dp(48) && !session.busy && !session.selecting;
                        swiping = false;
                        if (preview && target != null && visible.contains(target)) previewRecord(target);
                        return true;
                    }
                }
                return swiping;
            }
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        selectionBar = new LinearLayout(this);
        root.addView(selectionBar);
        search.addTextChangedListener(watcher(() -> {
            session.queries[tab()] = search.getText().toString();
            clear.setVisibility(search.length() == 0 ? View.GONE : View.VISIBLE);
            session.model.clearSelection();
            session.positions[tab()] = 0; session.offsets[tab()] = 0;
            visible = Collections.emptyList();
            adapter.notifyDataSetChanged();
            status.setText(R.string.text_tools_working);
            status.setVisibility(View.VISIBLE);
            pendingSearchGeneration = ++searchGeneration;
            MAIN.removeCallbacks(applySearchFilter);
            MAIN.postDelayed(applySearchFilter, SEARCH_DEBOUNCE_MS);
        }));
        search.setOnEditorActionListener((view, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH) { hideKeyboard(); return true; }
            return false;
        });
        updateResults(true);
    }

    private void showSearchMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, R.string.text_tools_manage);
        if (!session.clipboard) menu.getMenu().add(0, 2, 1, R.string.text_tools_add_phrase);
        menu.getMenu().add(0, 3, 2, R.string.text_tools_search_apply);
        menu.getMenu().add(0, 4, 3, R.string.text_tools_help);
        menu.setOnMenuItemClickListener(item -> {
            if (session.busy) return true;
            if (item.getItemId() == 1) {
                session.selecting = !session.selecting; session.model.clearSelection(); updateResults(false);
            } else if (item.getItemId() == 2) openEditor(-1, null);
            else if (item.getItemId() == 3) applySearch();
            else new AlertDialog.Builder(this).setMessage(R.string.text_tools_search_gestures)
                    .setPositiveButton(android.R.string.ok, null).show();
            return true;
        });
        menu.show();
    }

    private void previewRecord(TextSearchModel.Record record) {
        rememberView(); session.preview = record; session.page = PREVIEW; render();
    }

    private void insertRecord(TextSearchModel.Record record) {
        if (returning || isFinishing()) return;
        String token = getIntent().getStringExtra(EXTRA_RETURN_TOKEN);
        if (LatinIME.sInstance == null || !LatinIME.sInstance.stageTextToolsInsert(token, record.text)) {
            toast(R.string.text_tools_insert_unavailable);
            return;
        }
        TextToolsPanel.setSearchFilter(!session.clipboard, session.queries[tab()]);
        finishToPanel();
    }

    private void updateResults(boolean restorePosition) {
        if (session.page != RESULTS || adapter == null) return;
        MAIN.removeCallbacks(applySearchFilter);
        pendingSearchGeneration = ++searchGeneration;
        session.model.filter(session.clipboard, session.queries[tab()]);
        visible = session.model.matches();
        adapter.notifyDataSetChanged();
        status.setText(session.readError ? getString(R.string.text_tools_read_error_retry)
                : session.busy || session.loading ? getString(R.string.text_tools_working)
                : session.selecting ? getString(R.string.text_tools_selected_count, session.model.selectedCount(), visible.size())
                : visible.isEmpty() ? getString(session.queries[tab()].isEmpty()
                        ? session.clipboard ? R.string.text_tools_clipboard_empty : R.string.text_tools_phrases_empty
                        : R.string.text_tools_search_empty) : "");
        status.setVisibility(status.length() == 0 ? View.GONE : View.VISIBLE);
        selectionBar.removeAllViews();
        if (session.selecting) {
            selectionBar.addView(action(R.string.text_tools_cancel, () -> {
                session.selecting = false; session.model.clearSelection(); updateResults(false);
            }));
            selectionBar.addView(action(R.string.text_tools_select_all, () -> {
                session.model.selectAll(); updateResults(false);
            }));
            selectionBar.addView(action(R.string.text_tools_delete, () -> confirmDelete(session.model.selection())));
            if (session.clipboard) {
                TextView save = action(R.string.text_tools_save_common, () -> savePhrases(session.model.selection()));
                save.setSingleLine(true);
                save.setEllipsize(android.text.TextUtils.TruncateAt.END);
                selectionBar.addView(save);
            }
        }
        if (restorePosition) list.setSelectionFromTop(Math.min(session.positions[tab()], Math.max(0, visible.size() - 1)), session.offsets[tab()]);
    }

    private void reload() {
        final Session state = session;
        final int generation = ++state.generation;
        final boolean clipboard = state.clipboard;
        final QuickTextStore phrases = store;
        final android.content.Context context = getApplicationContext();
        state.readError = false;
        state.loading = true;
        MAIN.postDelayed(() -> { if (state.owner != null && state.loading) state.owner.updateResults(false); }, 250);
        IO.execute(() -> {
            List<TextSearchModel.Record> records = new ArrayList<>();
            boolean failed = false;
            try {
                if (clipboard) for (String text : ClipboardAccess.list(context)) records.add(new TextSearchModel.Record(-1, text, true));
                else for (QuickTextStore.Entry entry : phrases.list()) records.add(new TextSearchModel.Record(entry.id, entry.text, false));
            } catch (IOException e) { failed = true; }
            final boolean error = failed;
            MAIN.post(() -> {
                if (generation != state.generation) return;
                state.model.replace(records);
                state.loading = false;
                state.readError = error;
                QuickTextActivity owner = state.owner;
                if (owner == null || state.page != RESULTS) return;
                owner.rememberView();
                owner.updateResults(true);
            });
        });
    }

    private void showPreview() {
        TextSearchModel.Record record = session.preview;
        createRoot(R.string.text_tools_preview, R.string.text_tools_copy, "⧉", () -> copy(record));
        ScrollView scroll = new ScrollView(this);
        TextView text = label(record.text, 18, foreground);
        text.setTextIsSelectable(true);
        text.setPadding(dp(8), dp(16), dp(8), dp(16));
        scroll.addView(text);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout actions = new LinearLayout(this);
        actions.addView(action(record.clipboard ? R.string.text_tools_save_phrase : R.string.text_tools_edit,
                () -> { if (record.clipboard) savePhrases(Collections.singletonList(record)); else openEditor(record.id, record.text); }));
        actions.addView(action(R.string.text_tools_delete, () -> confirmDelete(Collections.singletonList(record))));
        root.addView(actions);
    }

    private void copy(TextSearchModel.Record record) {
        try {
            ClipboardManager manager = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (manager == null) { toast(R.string.text_tools_copy_failed); return; }
            manager.setPrimaryClip(ClipData.newPlainText(getString(R.string.text_tools_title), record.text));
            toast(R.string.text_tools_copied);
        } catch (RuntimeException e) { toast(R.string.text_tools_copy_failed); }
    }

    private void openEditor(long id, String known) {
        if (session.busy) return;
        rememberView();
        session.page = EDITOR;
        session.editingId = id;
        session.original = known == null ? "" : known;
        session.draft = session.original;
        if (id <= 0 || known != null) { render(); return; }
        render();
        final QuickTextStore phrases = store;
        work(() -> {
            for (QuickTextStore.Entry entry : phrases.list()) if (entry.id == id) {
                return owner -> {
                    owner.session.original = entry.text; owner.session.draft = entry.text; owner.render();
                };
            }
            return owner -> { owner.toast(R.string.text_tools_missing); owner.results(); };
        });
    }

    private void showEditor() {
        createRoot(session.editingId > 0 ? R.string.text_tools_edit : R.string.text_tools_add_phrase,
                R.string.text_tools_save, "✓", this::save);
        editor = input();
        editor.setHint(R.string.text_tools_phrase_hint);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        editor.setPadding(dp(8), dp(18), dp(8), dp(12));
        editor.setFilters(new android.text.InputFilter[]{(source, start, end, dest, dstart, dend) -> {
            if (dest.length() - (dend - dstart) + end - start > QuickTextStore.MAX_TEXT_LENGTH) {
                editor.setError(getString(R.string.text_tools_invalid));
                return dest.subSequence(dstart, dend);
            }
            return null;
        }});
        editor.setText(session.draft);
        editor.setEnabled(!session.busy);
        root.addView(editor, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView count = label("", 12, muted);
        root.addView(count, new LinearLayout.LayoutParams(-1, dp(28)));
        Runnable update = () -> {
            session.draft = editor.getText().toString();
            count.setText(getString(R.string.text_tools_char_count, editor.length(), QuickTextStore.MAX_TEXT_LENGTH));
        };
        editor.addTextChangedListener(watcher(update)); update.run();
    }

    private void save() {
        if (session.busy || editor == null) return;
        final String text = editor.getText().toString();
        try { QuickTextStore.validateText(text); }
        catch (IOException e) { editor.setError(getString(R.string.text_tools_invalid)); return; }
        final long id = session.editingId;
        final QuickTextStore phrases = store;
        work(() -> {
            if (id > 0) phrases.update(id, text); else phrases.add(text);
            return owner -> {
                owner.session.original = text;
                owner.toast(R.string.text_tools_saved);
                if (owner.session.management) owner.results(); else owner.finishToPanel();
            };
        });
    }

    private void confirmDelete(List<TextSearchModel.Record> records) {
        if (session.busy || records.isEmpty()) return;
        final List<TextSearchModel.Record> targets = new ArrayList<>(records);
        new AlertDialog.Builder(this).setMessage(getString(R.string.text_tools_delete_count, targets.size()))
                .setNegativeButton(R.string.text_tools_cancel, null)
                .setPositiveButton(R.string.text_tools_delete, (dialog, which) -> {
                    Set<Long> ids = new HashSet<>(); Set<String> texts = new HashSet<>();
                    for (TextSearchModel.Record record : targets) {
                        if (record.clipboard) texts.add(record.text); else ids.add(record.id);
                    }
                    final QuickTextStore phrases = store;
                    final android.content.Context context = getApplicationContext();
                    work(() -> {
                        if (!ids.isEmpty()) phrases.deleteAll(ids);
                        if (!texts.isEmpty()) ClipboardAccess.deleteAll(context, texts);
                        return owner -> { owner.toast(R.string.text_tools_deleted); owner.results(); };
                    });
                }).show();
    }

    private void savePhrases(List<TextSearchModel.Record> records) {
        if (session.busy || records.isEmpty()) return;
        List<String> texts = new ArrayList<>();
        for (TextSearchModel.Record record : records) texts.add(record.text);
        final QuickTextStore phrases = store;
        work(() -> {
            QuickTextStore.BatchResult result = phrases.addAll(texts);
            return owner -> {
                owner.toast(owner.getString(R.string.text_tools_batch_saved, result.added, result.duplicates));
                owner.session.model.clearSelection();
                owner.updateResults(false);
            };
        });
    }

    private interface Job { Consumer<QuickTextActivity> run() throws IOException; }

    private void work(Job job) {
        if (session.busy) return;
        final Session state = session;
        rememberView();
        state.busy = true;
        state.loading = false;
        state.generation++;
        if (editor != null) editor.setEnabled(false);
        updateResults(false);
        IO.execute(() -> {
            Consumer<QuickTextActivity> done;
            try { done = job.run(); }
            catch (QuickTextStore.CapacityException e) { done = owner -> owner.toast(R.string.text_tools_batch_capacity); }
            catch (IOException e) { done = owner -> owner.toast(R.string.text_tools_store_error); }
            final Consumer<QuickTextActivity> completion = done;
            MAIN.post(() -> {
                state.busy = false;
                if (state.owner == null) { state.completion = completion; return; }
                QuickTextActivity owner = state.owner;
                if (owner.editor != null) owner.editor.setEnabled(true);
                completion.accept(owner);
                owner.updateResults(false);
            });
        });
    }

    private void results() {
        session.selecting = false;
        session.model.clearSelection();
        session.preview = null;
        session.page = RESULTS;
        render(); reload();
    }

    private void back() {
        if (session.busy) { toast(R.string.text_tools_working); return; }
        if (session.page == EDITOR) {
            Runnable leave = () -> { if (session.management) results(); else finishToPanel(); };
            if (!session.original.equals(editor.getText().toString())) {
                new AlertDialog.Builder(this).setMessage(R.string.text_tools_discard_changes)
                        .setNegativeButton(R.string.text_tools_cancel, null)
                        .setPositiveButton(R.string.text_tools_done, (dialog, which) -> leave.run()).show();
            } else leave.run();
        } else if (session.page == PREVIEW) results();
        else if (session.selecting) {
            session.selecting = false; session.model.clearSelection(); updateResults(false);
        } else finishToPanel();
    }

    private void applySearch() {
        if (session.busy) return;
        TextToolsPanel.setSearchFilter(!session.clipboard, session.queries[tab()]);
        finishToPanel();
    }

    private void finishToPanel() {
        returning = true;
        if (getIntent().getStringExtra(EXTRA_RETURN_TOKEN) == null || LatinIME.sInstance == null) toast(R.string.text_tools_return_manual);
        hideKeyboard(); finish();
    }

    @Override public void onBackPressed() { back(); }
    @Override protected void onDestroy() {
        if (session.owner == this) session.owner = null;
        if (isFinishing() && LatinIME.sInstance != null) {
            String token = getIntent().getStringExtra(EXTRA_RETURN_TOKEN);
            if (returning) {
                if (!LatinIME.sInstance.requestTextToolsReturn(token) && token != null) toast(R.string.text_tools_return_manual);
            }
            else LatinIME.sInstance.cancelTextToolsReturn(token);
        }
        super.onDestroy();
    }

    private final class ResultAdapter extends BaseAdapter {
        @Override public int getCount() { return visible.size(); }
        @Override public Object getItem(int position) { return visible.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public View getView(int position, View recycled, ViewGroup parent) {
            TextView row = recycled instanceof TextView ? (TextView) recycled : label("", 17, foreground);
            TextSearchModel.Record record = visible.get(position);
            String prefix = session.selecting ? session.model.selected(record) ? "✓  " : "○  " : "";
            SpannableString text = new SpannableString(prefix + record.text);
            String query = TextSearch.query(session.queries[tab()]);
            if (!query.isEmpty()) {
                for (int at = 0; at + query.length() <= record.text.length(); at++) {
                    if (record.text.regionMatches(true, at, query, 0, query.length())) {
                        text.setSpan(new ForegroundColorSpan(accent), prefix.length() + at,
                                prefix.length() + at + query.length(), 0);
                        at += query.length() - 1;
                    }
                }
            }
            row.setText(text);
            row.setMaxLines(3);
            row.setMinHeight(dp(64));
            row.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.setPadding(dp(8), dp(12), dp(8), dp(12));
            row.setActivated(session.model.selected(record));
            row.setTranslationX(0);
            row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                            R.id.text_search_preview_action, getString(R.string.text_tools_preview)));
                }
                @Override public boolean performAccessibilityAction(View host, int action, Bundle args) {
                    if (action == R.id.text_search_preview_action && !session.busy) { previewRecord(record); return true; }
                    return super.performAccessibilityAction(host, action, args);
                }
            });
            return row;
        }
    }

    private void hideKeyboard() {
        View field = editor != null ? editor : search;
        if (field == null) return;
        android.view.inputmethod.InputMethodManager manager = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (manager != null) manager.hideSoftInputFromWindow(field.getWindowToken(), 0);
    }
    private EditText input() {
        EditText field = new EditText(this);
        field.setTextColor(foreground); field.setHintTextColor(muted); field.setTextSize(18);
        field.setBackgroundColor(Color.TRANSPARENT); field.setSaveEnabled(false);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(256)});
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        if (Build.VERSION.SDK_INT >= 26) field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        return field;
    }
    private TextView label(String text, int size, int color) {
        TextView label = new TextView(this);
        label.setText(text); label.setTextSize(size); label.setTextColor(color);
        label.setGravity(Gravity.CENTER_VERTICAL); return label;
    }
    private TextView icon(String glyph, int description, Runnable action) {
        TextView icon = label(glyph, 26, accent);
        icon.setGravity(Gravity.CENTER); icon.setContentDescription(getString(description));
        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(52)));
        icon.setOnClickListener(view -> { if (!session.busy) action.run(); }); return icon;
    }
    private TextView action(int text, Runnable action) {
        TextView button = label(getString(text), 14, accent);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(48));
        button.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        button.setOnClickListener(view -> { if (!session.busy) action.run(); }); return button;
    }
    private TextWatcher watcher(Runnable changed) {
        return new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            public void onTextChanged(CharSequence s, int start, int before, int count) { changed.run(); }
            public void afterTextChanged(Editable text) { }
        };
    }
    private void toast(int resource) { toast(getString(resource)); }
    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
