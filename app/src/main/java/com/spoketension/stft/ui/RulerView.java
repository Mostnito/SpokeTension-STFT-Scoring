package com.spoketension.stft.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.OverScroller;
import android.widget.SeekBar;

import androidx.annotation.NonNull;

import com.spoketension.stft.R;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/** A ruler that slides under a fixed marker. Drag or fling to change the value, tap left or right of the marker for one step. */
public final class RulerView extends View {
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final OverScroller scroller;
    private final GestureDetector gestures;
    private final float dp;

    private CharSequence name = "";
    private int min, max = 1, majorEvery = 1, value;
    private IntFunction<String> label = String::valueOf, spoken = String::valueOf;
    private IntConsumer listener = v -> { };

    private float position;       // the exact place under the marker, in steps
    private boolean dragging;     // the finger is moving the ruler
    private boolean caughtFling;  // the finger came down on a moving ruler

    public RulerView(Context context, AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        text.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13, getResources().getDisplayMetrics()));
        text.setTextAlign(Paint.Align.CENTER);
        text.setColor(context.getColor(R.color.ink_soft));
        scroller = new OverScroller(context);
        gestures = new GestureDetector(context, new Gestures());
        gestures.setIsLongpressEnabled(false);
        setFocusable(true);
    }

    /**
     * Values are whole steps from min to max.
     *
     * @param label  text under a major tick
     * @param spoken the value with its unit, for screen readers
     */
    public void setup(CharSequence name, int min, int max, int majorEvery, int value,
                      IntFunction<String> label, IntFunction<String> spoken, IntConsumer listener) {
        this.name = name;
        this.min = min;
        this.max = max;
        this.majorEvery = majorEvery;
        this.value = Math.max(min, Math.min(max, value));
        this.label = label;
        this.spoken = spoken;
        this.listener = listener;
        position = this.value;
        describe();
        invalidate();
    }

    public int value() {
        return value;
    }

    private void moveTo(float target) {
        position = Math.max(min, Math.min(max, target));
        invalidate();
        int now = Math.round(position);
        if (now == value) return;
        value = now;
        describe();
        listener.accept(value);
    }

    private void step(int by) {
        scroller.forceFinished(true);
        moveTo(value + by);
    }

    private void describe() {
        setContentDescription(name + ", " + spoken.apply(value));
    }

    private float stepWidth() {
        return 10 * dp;
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int height = (int) Math.max(48 * dp, 34 * dp + text.getFontSpacing());
        setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), widthSpec), resolveSize(height, heightSpec));
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        float middle = getWidth() / 2f;
        int reach = (int) Math.ceil(middle / stepWidth()) + 2, centre = Math.round(position);
        for (int v = Math.max(min, centre - reach); v <= Math.min(max, centre + reach); v++) {
            float x = middle + (v - position) * stepWidth();
            boolean major = v % majorEvery == 0;
            tick.setColor(getContext().getColor(major ? R.color.ink : R.color.ink_soft));
            tick.setStrokeWidth((major ? 2 : 1) * dp);
            c.drawLine(x, 0, x, (major ? 20 : 11) * dp, tick);
            if (major) c.drawText(label.apply(v), x, 28 * dp - text.ascent(), text);
        }
        tick.setColor(getContext().getColor(R.color.accent));
        tick.setStrokeWidth(4 * dp);
        c.drawLine(middle, 0, middle, 26 * dp, tick);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        gestures.onTouchEvent(e);
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            if (scroller.isFinished()) moveTo(value);  // snap to the nearest tick
        }
        return true;
    }

    @Override public void computeScroll() {
        if (!scroller.computeScrollOffset()) return;
        moveTo(scroller.getCurrX() / stepWidth());
        if (scroller.isFinished()) moveTo(value);
        else postInvalidateOnAnimation();
    }

    private final class Gestures extends GestureDetector.SimpleOnGestureListener {
        @Override public boolean onDown(@NonNull MotionEvent e) {
            caughtFling = !scroller.isFinished();
            scroller.forceFinished(true);
            return true;
        }

        @Override public boolean onScroll(MotionEvent from, @NonNull MotionEvent to, float dx, float dy) {
            if (!dragging) {
                if (Math.abs(dx) < Math.abs(dy)) return false;  // a vertical swipe scrolls the page
                dragging = true;
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            moveTo(position + dx / stepWidth());
            return true;
        }

        @Override public boolean onFling(MotionEvent from, @NonNull MotionEvent to, float vx, float vy) {
            if (!dragging) return false;
            scroller.fling(Math.round(position * stepWidth()), 0, Math.round(-vx), 0,
                    Math.round(min * stepWidth()), Math.round(max * stepWidth()), 0, 0);
            postInvalidateOnAnimation();
            return true;
        }

        @Override public boolean onSingleTapUp(@NonNull MotionEvent e) {
            if (!caughtFling) step(e.getX() < getWidth() / 2f ? -1 : 1);
            return true;
        }
    }

    // ---- screen readers treat it as a slider

    @Override public CharSequence getAccessibilityClassName() {
        return SeekBar.class.getName();
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, min, max, value));
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
        if (value < max) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        if (value > min) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) step(1);
        else if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) step(-1);
        else if (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId() && args != null)
            step(Math.round(args.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, value)) - value);
        else return super.performAccessibilityAction(action, args);
        return true;
    }
}
