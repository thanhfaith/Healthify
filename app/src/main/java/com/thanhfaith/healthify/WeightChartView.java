package com.thanhfaith.healthify;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import com.thanhfaith.healthify.JournalDatabase.WeightEntry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class WeightChartView extends View {
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint goalLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private List<WeightEntry> entries = Collections.emptyList();
    private List<String> ticks = Collections.emptyList();
    private Integer goal;
    private long start;
    private long end;
    private long bottomGrams;
    private long topGrams;
    private long tickStep;
    private String startLabel;
    private String endLabel;

    public WeightChartView(Context context, AttributeSet attributes) {
        super(context, attributes);
        grid.setColor(context.getColor(R.color.border));
        grid.setStrokeWidth(dp(1));
        text.setColor(context.getColor(R.color.muted));
        text.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11,
                getResources().getDisplayMetrics()));
        goalLine.setColor(context.getColor(R.color.muted));
        goalLine.setStrokeWidth(dp(1.5f));
        goalLine.setPathEffect(new DashPathEffect(new float[]{dp(5), dp(4)}, 0));
        dot.setColor(context.getColor(R.color.primary));
        line.setColor(dot.getColor());
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeWidth(dp(2));
    }

    void setSeries(List<WeightEntry> entries, Integer goal, long start, long end) {
        this.entries = entries;
        this.goal = goal;
        this.start = start;
        this.end = end;
        String pattern = end - start > 90L * 24 * 60 * 60 * 1000 ? "dd/MM/yy" : "dd/MM";
        startLabel = WeightActivity.formatDate(pattern, start);
        endLabel = WeightActivity.formatDate(pattern, end - 1);

        long low = goal == null ? entries.get(0).grams : goal;
        long high = low;
        for (WeightEntry entry : entries) {
            low = Math.min(low, entry.grams);
            high = Math.max(high, entry.grams);
        }
        long minimum = Math.max(0, low - 100L);
        long maximum = high + 100L;
        tickStep = niceStep((maximum - minimum) / 4.0);
        bottomGrams = minimum / tickStep * tickStep;
        topGrams = (maximum + tickStep - 1) / tickStep * tickStep;
        ticks = new ArrayList<>();
        for (long tick = bottomGrams; tick <= topGrams; tick += tickStep) {
            ticks.add(WeightActivity.kilograms(tick));
        }
        invalidate();
    }

    private static long niceStep(double target) {
        long unit = (long) Math.pow(10, Math.floor(Math.log10(Math.max(100, target))));
        if (target <= unit) {
            return unit;
        }
        if (target <= 2 * unit) {
            return 2 * unit;
        }
        return target <= 5 * unit ? 5 * unit : 10 * unit;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (entries.isEmpty()) {
            return;
        }
        float top = text.getTextSize() + dp(9);
        float bottom = getHeight() - text.getTextSize() - dp(11);
        float textWidth = text.measureText("kg");
        for (String tick : ticks) {
            textWidth = Math.max(textWidth, text.measureText(tick));
        }
        float left = textWidth + dp(9);
        float right = getWidth() - dp(5);
        if (right <= left || bottom <= top) {
            return;
        }

        canvas.drawText("kg", 0, text.getTextSize(), text);
        for (int index = 0; index < ticks.size(); index++) {
            float y = y(bottomGrams + index * tickStep, top, bottom);
            String tick = ticks.get(index);
            canvas.drawLine(left, y, right, y, grid);
            canvas.drawText(tick, textWidth - text.measureText(tick),
                    y - (text.ascent() + text.descent()) / 2, text);
        }
        float dateY = getHeight() - dp(5);
        canvas.drawText(startLabel, left, dateY, text);
        if (!startLabel.equals(endLabel)
                && right - left > text.measureText(startLabel) + text.measureText(endLabel) + dp(8)) {
            canvas.drawText(endLabel, right - text.measureText(endLabel), dateY, text);
        }
        if (goal != null) {
            float y = y(goal, top, bottom);
            canvas.drawLine(left, y, right, y, goalLine);
        }

        float dataLeft = left + dp(4);
        float dataRight = Math.max(dataLeft, right - dp(4));
        WeightEntry oldest = entries.get(entries.size() - 1);
        path.rewind();
        path.moveTo(x(oldest, dataLeft, dataRight), y(oldest.grams, top, bottom));
        for (int index = entries.size() - 2; index >= 0; index--) {
            WeightEntry entry = entries.get(index);
            path.lineTo(x(entry, dataLeft, dataRight), y(entry.grams, top, bottom));
        }
        canvas.drawPath(path, line);
        for (WeightEntry entry : entries) {
            canvas.drawCircle(x(entry, dataLeft, dataRight), y(entry.grams, top, bottom), dp(3.5f), dot);
        }
    }

    private float x(WeightEntry entry, float left, float right) {
        double fraction = (entry.measuredAt - start) / (double) (end - start);
        return left + (right - left) * (float) Math.max(0, Math.min(1, fraction));
    }

    private float y(long grams, float top, float bottom) {
        return bottom - (bottom - top) * (grams - bottomGrams) / (topGrams - bottomGrams);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
