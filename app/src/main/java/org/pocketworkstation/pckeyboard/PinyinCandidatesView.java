package org.pocketworkstation.pckeyboard;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.view.Gravity;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;
import java.util.function.IntConsumer;
import lu.knaff.alain.son_of_hacker.R;

final class PinyinCandidatesView extends ScrollView {
    PinyinCandidatesView(Context context, List<PinyinEngine.Candidate> candidates,
            IntConsumer choose, Runnable delete) {
        super(context);
        int theme = KeyboardTheme.current(context);
        setBackgroundColor(KeyboardTheme.background(context, theme));
        setFillViewport(false);
        Flow rows = new Flow(context);
        for (int i = 0; i < candidates.size(); i++) {
            final int index = i;
            TextView item = cell(candidates.get(i).text, theme);
            item.setTextColor(i == 0 ? KeyboardTheme.accent(context, theme) : KeyboardTheme.text(context, theme));
            item.setOnClickListener(view -> choose.accept(index));
            rows.addView(item);
        }
        TextView backspace = cell("⌫", theme);
        backspace.setContentDescription(context.getString(R.string.pinyin_delete_key));
        backspace.setOnClickListener(view -> delete.run());
        rows.addView(backspace);
        addView(rows, new ScrollView.LayoutParams(-1, -2));
    }

    private TextView cell(String text, int theme) {
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setTextSize(20 * LatinIME.sKeyboardSettings.candidateScalePref);
        view.setTextColor(KeyboardTheme.text(getContext(), theme));
        view.setGravity(Gravity.CENTER);
        view.setMinWidth(dp(64));
        view.setMinHeight(dp(48));
        view.setPadding(dp(12), dp(8), dp(12), dp(8));
        android.util.TypedValue background = new android.util.TypedValue();
        getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, background, true);
        if (background.resourceId != 0) view.setBackgroundResource(background.resourceId);
        return view;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private static final class Flow extends ViewGroup {
        Flow(Context context) { super(context); }

        @Override protected LayoutParams generateDefaultLayoutParams() {
            return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int x = 0, y = 0, rowHeight = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                child.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                if (x > 0 && x + child.getMeasuredWidth() > width) { y += rowHeight; x = 0; rowHeight = 0; }
                x += child.getMeasuredWidth();
                rowHeight = Math.max(rowHeight, child.getMeasuredHeight());
            }
            setMeasuredDimension(width, resolveSize(y + rowHeight, heightSpec));
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int width = right - left, x = 0, y = 0, rowHeight = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                int w = child.getMeasuredWidth(), h = child.getMeasuredHeight();
                if (x > 0 && x + w > width) { y += rowHeight; x = 0; rowHeight = 0; }
                child.layout(x, y, x + w, y + h);
                x += w; rowHeight = Math.max(rowHeight, h);
            }
        }
    }
}
