package org.pocketworkstation.pckeyboard;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.MotionEvent;
import android.widget.HorizontalScrollView;
import android.widget.TextView;
import java.util.ArrayDeque;
import java.util.List;
import java.util.function.Consumer;

final class TextChipStrip extends HorizontalScrollView {
    private final Content content;
    private final ArrayDeque<TextView> recycled = new ArrayDeque<>();
    private final int foreground, chipColor;
    private final Consumer<String> insert;
    private final Runnable select;
    private final TextView measuring;
    private String source = "";
    private List<TextSegments.Segment> segments = java.util.Collections.emptyList();
    private TextStripLayout layout = new TextStripLayout(new int[0], 0, 0);
    private int viewport;
    private float downX, downY;
    private boolean horizontal, vertical;
    private final int slop;

    TextChipStrip(Context context, int foreground, int chipColor, Consumer<String> insert, Runnable select) {
        super(context);
        this.foreground = foreground;
        this.chipColor = chipColor;
        this.insert = insert;
        this.select = select;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setHorizontalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        measuring = newChip();
        content = new Content(context);
        addView(content, new HorizontalScrollView.LayoutParams(-2, dp(50)));
    }

    void bind(String source, List<TextSegments.Segment> segments) {
        this.source = source;
        this.segments = segments;
        int[] widths = new int[segments.size()];
        for (int i = 0; i < widths.length; i++) {
            TextSegments.Segment part = segments.get(i);
            widths[i] = Math.min(dp(260), Math.max(dp(40),
                    (int) Math.ceil(measuring.getPaint().measureText(source, part.start, part.end)) + dp(16)));
        }
        layout = new TextStripLayout(widths, dp(6), dp(4));
        content.first = -1;
        content.clearFocus();
        fling(0);
        scrollTo(0, 0);
        content.requestLayout();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        viewport = MeasureSpec.getSize(widthSpec);
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override protected void onScrollChanged(int x, int y, int oldX, int oldY) {
        super.onScrollChanged(x, y, oldX, oldY);
        if (content != null && (content.first != layout.first(Math.max(0, x - dp(48)))
                || content.end != layout.end(x + viewport + dp(48)))) content.requestLayout();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = event.getX(); downY = event.getY(); horizontal = false; vertical = false;
        } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE && !horizontal && !vertical) {
            float dx = Math.abs(event.getX() - downX), dy = Math.abs(event.getY() - downY);
            if (dy > slop && dy >= dx) {
                vertical = true;
                getParent().requestDisallowInterceptTouchEvent(false);
            } else if (dx > slop && dx > dy) horizontal = true;
        }
        return !vertical && super.onInterceptTouchEvent(event);
    }

    private TextView newChip() {
        TextView chip = new TextView(getContext());
        chip.setTextColor(foreground);
        chip.setTextSize(16);
        chip.setIncludeFontPadding(false);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(8), dp(4), dp(8), dp(4));
        GradientDrawable background = new GradientDrawable();
        background.setColor(chipColor);
        background.setCornerRadius(dp(12));
        chip.setBackground(new InsetDrawable(background, 0, dp(2), 0, dp(2)));
        chip.setFocusable(true);
        chip.setOnClickListener(view -> {
            int index = (Integer) view.getTag();
            insert.accept(segments.get(index).text(source));
        });
        chip.setOnLongClickListener(view -> { select.run(); return true; });
        return chip;
    }

    private final class Content extends ViewGroup {
        int first = -1, end;
        Content(Context context) { super(context); }
        @Override protected LayoutParams generateDefaultLayoutParams() { return new LayoutParams(-2, dp(48)); }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int nextFirst = layout.first(Math.max(0, TextChipStrip.this.getScrollX() - dp(48)));
            int nextEnd = layout.end(TextChipStrip.this.getScrollX() + viewport + dp(48));
            if (nextFirst != first || nextEnd != end) {
                while (getChildCount() > 0) {
                    TextView child = (TextView) getChildAt(0);
                    removeViewInLayout(child);
                    recycled.add(child);
                }
                first = nextFirst; end = nextEnd;
                for (int index = first; index < end; index++) {
                    TextView child = recycled.poll();
                    if (child == null) child = newChip();
                    child.setText(segments.get(index).text(source));
                    child.setTag(index);
                    addViewInLayout(child, -1, generateDefaultLayoutParams(), true);
                }
            }
            for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(
                    MeasureSpec.makeMeasureSpec(layout.ends[first + i] - layout.starts[first + i], MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(dp(48), MeasureSpec.EXACTLY));
            setMeasuredDimension(Math.max(viewport, layout.width), dp(50));
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).layout(layout.starts[first + i], dp(2), layout.ends[first + i], dp(50));
            }
        }
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
