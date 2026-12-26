package dev.instrument.embracestudy;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewGroup.MarginLayoutParams;

/**
 * A left-to-right flow row that wraps to the next line when a child no longer fits. Used for the
 * theme notice so the description, live media status and traffic note stay on ONE line when they
 * fit and flow onto a SECOND line when they do not — no horizontal scrolling, no truncation of
 * information. Children marked {@link LayoutParams#joinNext} are grouped with the following child
 * so a trailing separator never gets stranded at the end of a line. Pure view-layer layout, no
 * data or state of its own.
 */
final class WrapRowLayout extends ViewGroup {

    /** LayoutParams that can glue a separator to the segment after it. */
    static class LayoutParams extends MarginLayoutParams {
        boolean joinNext;

        LayoutParams(int width, int height) {
            super(width, height);
        }

        LayoutParams(LayoutParams source) {
            super(source);
            joinNext = source.joinNext;
        }

        LayoutParams(ViewGroup.LayoutParams source) {
            super(source);
        }
    }

    WrapRowLayout(Context context) {
        super(context);
    }

    @Override protected LayoutParams generateDefaultLayoutParams() {
        return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }

    @Override protected boolean checkLayoutParams(ViewGroup.LayoutParams params) {
        return params instanceof LayoutParams;
    }

    @Override protected LayoutParams generateLayoutParams(ViewGroup.LayoutParams params) {
        if (params instanceof LayoutParams) return new LayoutParams((LayoutParams) params);
        return new LayoutParams(params);
    }

    /** Width a child consumes, including its margins. */
    private int span(View child) {
        LayoutParams p = (LayoutParams) child.getLayoutParams();
        return p.leftMargin + child.getMeasuredWidth() + p.rightMargin;
    }

    /**
     * Walks children in logical groups (a child with joinNext is grouped with the one after it),
     * calling {@code visit} once per group with the group's first index, end index and total
     * width. Layout decisions (wrap) are made at group boundaries so separators travel with text.
     */
    private void forEachGroup(int width, GroupVisitor visitor) {
        int paddingLeft = getPaddingLeft();
        int available = width - paddingLeft - getPaddingRight();
        int x = paddingLeft;
        int lineHeight = 0;
        int count = getChildCount();
        int i = 0;
        while (i < count) {
            int start = i;
            int groupWidth = 0;
            int groupHeight = 0;
            int end = i;
            while (end < count) {
                View child = getChildAt(end);
                if (child.getVisibility() != GONE) {
                    LayoutParams p = (LayoutParams) child.getLayoutParams();
                    groupWidth += p.leftMargin + child.getMeasuredWidth() + p.rightMargin;
                    groupHeight = Math.max(groupHeight,
                            p.topMargin + child.getMeasuredHeight() + p.bottomMargin);
                }
                boolean join = child.getVisibility() != GONE
                        && ((LayoutParams) child.getLayoutParams()).joinNext;
                end++;
                if (!join) break;
            }
            if (groupWidth <= 0) {
                i = end;
                continue;
            }
            if (x > paddingLeft && x + groupWidth > paddingLeft + available) {
                x = paddingLeft;
                visitor.onWrap(lineHeight);
                lineHeight = 0;
            }
            visitor.onGroup(start, end, x);
            x += groupWidth;
            lineHeight = Math.max(lineHeight, groupHeight);
            i = end;
        }
        visitor.onFinish(lineHeight);
    }

    private interface GroupVisitor {
        void onWrap(int lineHeight);
        void onGroup(int start, int end, int x);
        void onFinish(int lineHeight);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int paddingLeft = getPaddingLeft();
        int paddingRight = getPaddingRight();
        int available = Math.max(0, width - paddingLeft - paddingRight);

        int childWidthSpec = MeasureSpec.makeMeasureSpec(available, MeasureSpec.AT_MOST);
        int childHeightSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            measureChild(child, childWidthSpec, childHeightSpec);
        }

        final int[] totalHeight = {0};
        forEachGroup(width, new GroupVisitor() {
            @Override public void onWrap(int lineHeight) { totalHeight[0] += lineHeight; }
            @Override public void onGroup(int start, int end, int x) { }
            @Override public void onFinish(int lineHeight) { totalHeight[0] += lineHeight; }
        });

        int measuredWidth = width;
        if (MeasureSpec.getMode(widthSpec) != MeasureSpec.EXACTLY) {
            int maxSpan = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() != GONE) maxSpan += span(child);
            }
            measuredWidth = Math.min(width, maxSpan + paddingLeft + paddingRight);
        }
        int measuredHeight = totalHeight[0] + getPaddingTop() + getPaddingBottom();
        if (MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY) {
            measuredHeight = MeasureSpec.getSize(heightSpec);
        }
        setMeasuredDimension(measuredWidth, measuredHeight);
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        final int[] y = {getPaddingTop()};
        final int[] lineHeight = {0};
        forEachGroup(right - left, new GroupVisitor() {
            @Override public void onWrap(int height) {
                y[0] += height;
                lineHeight[0] = 0;
            }
            @Override public void onGroup(int start, int end, int x) {
                for (int i = start; i < end; i++) {
                    View child = getChildAt(i);
                    if (child.getVisibility() == GONE) continue;
                    LayoutParams p = (LayoutParams) child.getLayoutParams();
                    int childLeft = x + p.leftMargin;
                    int childTop = y[0] + p.topMargin;
                    child.layout(childLeft, childTop,
                            childLeft + child.getMeasuredWidth(),
                            childTop + child.getMeasuredHeight());
                    x += p.leftMargin + child.getMeasuredWidth() + p.rightMargin;
                    lineHeight[0] = Math.max(lineHeight[0],
                            p.topMargin + child.getMeasuredHeight() + p.bottomMargin);
                }
            }
            @Override public void onFinish(int height) { }
        });
    }

    /** Number of visual rows currently occupied by children (for regression tests). */
    int rowCount() {
        final int[] rows = {0};
        forEachGroup(getMeasuredWidth(), new GroupVisitor() {
            @Override public void onWrap(int lineHeight) { rows[0]++; }
            @Override public void onGroup(int start, int end, int x) {
                if (rows[0] == 0) rows[0] = 1;
            }
            @Override public void onFinish(int lineHeight) { }
        });
        return rows[0];
    }
}
