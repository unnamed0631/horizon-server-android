package dev.horizon.s9;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.TypedValue;
import android.view.View;

/** A small line chart: one or two series, a grid, and min/mid/max labels. No dependencies. */
final class Chart extends View {
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

    private long[] times = new long[0];
    private float[] first = new float[0];
    private float[] second;
    private int firstColour = Ui.ACCENT;
    private int secondColour = Ui.WARN;
    private float min = Float.NaN;
    private float max = Float.NaN;
    private String unit = "";

    Chart(Context c) {
        super(c);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Ui.dp(c, 2));
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        fill.setStyle(Paint.Style.FILL);
        grid.setColor(Ui.SURFACE2);
        grid.setStrokeWidth(Math.max(1, Ui.dp(c, 1)));
        text.setColor(Ui.MUTED);
        text.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10,
                c.getResources().getDisplayMetrics()));
        setMinimumHeight(Ui.dp(c, 150));
    }

    void setUnit(String unit) {
        this.unit = unit == null ? "" : unit;
    }

    void setData(long[] times, float[] first, float[] second,
                 int firstColour, int secondColour) {
        setData(times, first, second, firstColour, secondColour, Float.NaN, Float.NaN);
    }

    void setData(long[] times, float[] first, float[] second,
                 int firstColour, int secondColour, float min, float max) {
        this.times = times == null ? new long[0] : times;
        this.first = first == null ? new float[0] : first;
        this.second = second;
        this.firstColour = firstColour;
        this.secondColour = secondColour;
        this.min = min;
        this.max = max;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int left = Ui.dp(getContext(), 42);
        int right = getWidth() - Ui.dp(getContext(), 6);
        int top = Ui.dp(getContext(), 8);
        int bottom = getHeight() - Ui.dp(getContext(), 18);
        if (right <= left || bottom <= top) return;

        float lo = min;
        float hi = max;
        if (Float.isNaN(lo) || Float.isNaN(hi)) {
            float observedMin = Float.POSITIVE_INFINITY;
            float observedMax = Float.NEGATIVE_INFINITY;
            for (float value : first) {
                if (Float.isNaN(value)) continue;
                observedMin = Math.min(observedMin, value);
                observedMax = Math.max(observedMax, value);
            }
            if (second != null) {
                for (float value : second) {
                    if (Float.isNaN(value)) continue;
                    observedMin = Math.min(observedMin, value);
                    observedMax = Math.max(observedMax, value);
                }
            }
            if (observedMin == Float.POSITIVE_INFINITY) {
                observedMin = 0;
                observedMax = 1;
            }
            if (Float.isNaN(lo)) lo = observedMin;
            if (Float.isNaN(hi)) hi = observedMax;
            float span = hi - lo;
            if (span <= 0.0001f) {
                span = Math.max(1f, Math.abs(hi) * 0.2f);
                lo -= span / 2;
                hi += span / 2;
            } else {
                lo -= span * 0.05f;
                hi += span * 0.05f;
            }
            if (min == 0 && lo < 0) lo = 0;
        }
        if (hi <= lo) hi = lo + 1;

        text.setTextAlign(Paint.Align.RIGHT);
        for (int i = 0; i <= 2; i++) {
            float y = top + (bottom - top) * i / 2f;
            canvas.drawLine(left, y, right, y, grid);
            float value = hi - (hi - lo) * i / 2f;
            canvas.drawText(label(value), left - Ui.dp(getContext(), 5),
                    y + Ui.dp(getContext(), 3), text);
        }

        text.setTextAlign(Paint.Align.LEFT);
        canvas.drawText("-" + windowLabel(), left, getHeight() - Ui.dp(getContext(), 3), text);
        text.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("-" + halfLabel(), (left + right) / 2f,
                getHeight() - Ui.dp(getContext(), 3), text);
        text.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText("now", right, getHeight() - Ui.dp(getContext(), 3), text);

        if (first.length < 2) {
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(Ui.MUTED);
            canvas.drawText("collecting samples\u2026", (left + right) / 2f,
                    (top + bottom) / 2f, text);
            return;
        }

        drawSeries(canvas, first, firstColour, left, right, top, bottom, lo, hi, true);
        if (second != null && second.length == first.length) {
            drawSeries(canvas, second, secondColour, left, right, top, bottom, lo, hi, false);
        }
    }

    private void drawSeries(Canvas canvas, float[] values, int colour, int left, int right,
                            int top, int bottom, float lo, float hi, boolean shade) {
        int n = values.length;
        int width = Math.max(1, right - left);
        int step = Math.max(1, n / width);
        Path path = new Path();
        Path area = new Path();
        boolean started = false;
        float firstX = 0;
        float lastX = 0;
        for (int i = 0; i < n; i += step) {
            float value = values[i];
            if (Float.isNaN(value)) {
                started = false;
                continue;
            }
            float x = n == 1 ? left : left + width * (i / (float) (n - 1));
            float y = bottom - (Math.min(hi, Math.max(lo, value)) - lo) / (hi - lo) * (bottom - top);
            if (!started) {
                path.moveTo(x, y);
                if (shade) {
                    area.moveTo(x, bottom);
                    area.lineTo(x, y);
                    firstX = x;
                }
                started = true;
            } else {
                path.lineTo(x, y);
                if (shade) area.lineTo(x, y);
            }
            lastX = x;
        }
        if (!started) return;
        line.setColor(colour);
        canvas.drawPath(path, line);
        if (shade) {
            area.lineTo(lastX, bottom);
            area.lineTo(firstX, bottom);
            area.close();
            fill.setColor(withAlpha(colour, 28));
            canvas.drawPath(area, fill);
        }
    }

    private String halfLabel() {
        long span = 0;
        if (times.length >= 2) span = Math.max(0, times[times.length - 1] - times[0]);
        long minutes = Math.round(span / 120.0);
        return Math.max(1, minutes) + "m";
    }

    private String windowLabel() {
        long span = 0;
        if (times.length >= 2) span = Math.max(0, times[times.length - 1] - times[0]);
        if (span <= 0) return "0m";
        long minutes = Math.round(span / 60.0);
        return Math.max(1, minutes) + "m";
    }

    private String label(float value) {
        if (unit.trim().equals("MB") && Math.abs(value) >= 1024) {
            return String.format("%.1f GB", value / 1024f);
        }
        String text;
        if (Math.abs(value) >= 1000) text = String.format("%.1fk", value / 1000f);
        else if (Math.abs(value) >= 100) text = String.format("%.0f", value);
        else if (Math.abs(value) >= 10) text = String.format("%.1f", value);
        else text = String.format("%.1f", value);
        return unit.isEmpty() ? text : text + unit;
    }

    private static int withAlpha(int colour, int alpha) {
        return (colour & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }
}
