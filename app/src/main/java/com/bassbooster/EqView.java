package com.bassbooster;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;
import java.util.function.BiConsumer;

/** Equalizer curve with a draggable point per band. */
@SuppressLint("ViewConstructor")
final class EqView extends View {
    private static final String[] NAMES = {"31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k"};
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] values;
    private final int accent;
    private final BiConsumer<Integer, Integer> changed;
    private int active = -1;

    EqView(Context c, int[] values, int accent, BiConsumer<Integer, Integer> changed) {
        super(c); this.values = values; this.accent = accent; this.changed = changed;
        setContentDescription("Equalizer graph with ten bands");
    }
    private float dp() { return getResources().getDisplayMetrics().density; }
    private float x(int i) { return getWidth() * (i + 0.5f) / values.length; }
    private float top() { return 26 * dp(); }
    private float bottom() { return getHeight() - 28 * dp(); }
    private float y(int v) { return top() + (12 - v) / 24f * (bottom() - top()); }

    @Override protected void onDraw(Canvas c) {
        float d = dp();
        p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(11 * getResources().getDisplayMetrics().scaledDensity);
        Path line = new Path();
        for (int i = 0; i < values.length; i++) {
            p.setColor(0xFF3A2E42); p.setStrokeWidth(2 * d);
            c.drawLine(x(i), top(), x(i), bottom(), p);
            p.setColor(0xFFB8AEBE);
            c.drawText(NAMES[i], x(i), getHeight() - 6 * d, p);
            if (i == 0) line.moveTo(x(0), y(values[0])); else line.lineTo(x(i), y(values[i]));
        }
        p.setColor(0xFF5A4A64); c.drawLine(0, y(0), getWidth(), y(0), p);
        p.setColor(accent); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * d); c.drawPath(line, p);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < values.length; i++) {
            c.drawCircle(x(i), y(values[i]), (i == active ? 11 : 8) * d, p);
            if (values[i] != 0 || i == active) c.drawText((values[i] > 0 ? "+" : "") + values[i], x(i), 14 * d, p);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                active = Math.max(0, Math.min(values.length - 1, (int) (e.getX() / getWidth() * values.length)));
                if (Math.abs(e.getY() - y(values[active])) > 44 * dp()) { active = -1; return false; }   // leave the gesture to the ScrollView
                getParent().requestDisallowInterceptTouchEvent(true);
                break;
            case MotionEvent.ACTION_MOVE:
                int v = Math.max(-12, Math.min(12, Math.round(12 - (e.getY() - top()) / (bottom() - top()) * 24)));
                if (active >= 0 && v != values[active]) { values[active] = v; changed.accept(active, v); }
                break;
            default: active = -1;
        }
        invalidate();
        return true;
    }
}
