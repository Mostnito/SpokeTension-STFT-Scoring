package com.spoketension.stft.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.NonNull;

import com.spoketension.stft.R;
import com.spoketension.stft.dsp.PluckResult;

/** Loudness by frequency for one pluck, with the chosen tone marked. The table on the same screen holds the numbers. */
public final class SpectrumView extends View {
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), grid = new Paint(Paint.ANTI_ALIAS_FLAG),
            text = new Paint(Paint.ANTI_ALIAS_FLAG), mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float dp;
    private PluckResult result;

    public SpectrumView(Context context, AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeWidth(2 * dp);
        line.setColor(context.getColor(R.color.accent));
        grid.setStrokeWidth(dp);
        grid.setColor(context.getColor(R.color.line));
        text.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13, getResources().getDisplayMetrics()));
        text.setTextAlign(Paint.Align.CENTER);
    }

    public void show(PluckResult result) {
        this.result = result;
        setContentDescription(getContext().getString(R.string.spectrum_description, Texts.hz(result.hz)));
        invalidate();
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        if (result == null || result.spectrum.length < 2) return;
        double[] s = result.spectrum;
        double max = 0;
        for (double v : s) max = Math.max(max, v);
        if (max <= 0) return;

        float left = 12 * dp, right = getWidth() - 12 * dp;
        float top = text.getFontSpacing() + 12 * dp, bottom = getHeight() - text.getFontSpacing() - 6 * dp;
        double startHz = result.spectrumStartHz, endHz = startHz + (s.length - 1) * result.spectrumStepHz;
        double perHz = (right - left) / (endHz - startHz);

        text.setColor(getContext().getColor(R.color.ink_soft));
        c.drawLine(left, bottom, right, bottom, grid);
        int gap = endHz - startHz > 600 ? 200 : 100;
        for (int hz = (int) Math.ceil(startHz / gap) * gap; hz <= endHz; hz += gap) {
            float x = (float) (left + (hz - startHz) * perHz);
            c.drawLine(x, top, x, bottom, grid);
            drawCentred(c, String.valueOf(hz), x, getHeight() - text.descent());
        }

        path.rewind();
        for (int i = 0; i < s.length; i++) {
            float x = (float) (left + i * result.spectrumStepHz * perHz), y = (float) (bottom - s[i] / max * (bottom - top));
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        c.drawPath(path, line);

        int bin = (int) Math.round((result.hz - startHz) / result.spectrumStepHz);
        bin = Math.max(0, Math.min(s.length - 1, bin));
        float x = (float) (left + (result.hz - startHz) * perHz), y = (float) (bottom - s[bin] / max * (bottom - top));
        mark.setColor(getContext().getColor(R.color.accent));
        mark.setStrokeWidth(dp);
        c.drawLine(x, top - 4 * dp, x, y, mark);
        mark.setColor(getContext().getColor(R.color.surface));
        c.drawCircle(x, y, 7 * dp, mark);
        mark.setColor(getContext().getColor(R.color.accent));
        c.drawCircle(x, y, 5 * dp, mark);
        text.setColor(getContext().getColor(R.color.ink));
        drawCentred(c, getContext().getString(R.string.value_hz, Texts.hz(result.hz)), x, top - 8 * dp);
    }

    private void drawCentred(Canvas c, String s, float x, float y) {
        float half = text.measureText(s) / 2;
        c.drawText(s, Math.max(half, Math.min(getWidth() - half, x)), y, text);
    }
}
