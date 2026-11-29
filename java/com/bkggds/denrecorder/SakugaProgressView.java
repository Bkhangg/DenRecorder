package com.bkggds.denrecorder;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

/** Indeterminate trim progress with a moving storm front and lifted pebbles. */
final class SakugaProgressView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final int ink;
    private final int lavender;
    private final int pink;
    private final int track;
    private final long startedAt = SystemClock.uptimeMillis();
    private long finishedAt;
    private boolean finished;

    SakugaProgressView(Context context, int ink, int lavender, int pink, int track) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        this.ink = ink;
        this.lavender = lavender;
        this.pink = pink;
        this.track = track;
        paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        setAccessibilityDelegate(null);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void finish() {
        finished = true;
        finishedAt = SystemClock.uptimeMillis();
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        float left = density * 4f;
        float right = w - density * 4f;
        float cy = h * 0.64f;
        float radius = density * 4f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(track);
        canvas.drawRoundRect(left, cy - radius, right, cy + radius, radius, radius, paint);

        long now = SystemClock.uptimeMillis();
        float x;
        if (!finished) {
            float phase = ((now - startedAt) % 1550L) / 1550f;
            float segment = Math.min(density * 48f, Math.max(0f, right - left));
            float segmentStart = left + phase * Math.max(0f, right - left - segment);
            x = segmentStart + segment;
            paint.setColor(lavender);
            canvas.drawRoundRect(segmentStart, cy - radius, x, cy + radius, radius, radius, paint);
            drawStorm(canvas, x, cy, now - startedAt);
            postInvalidateOnAnimation();
            return;
        }

        x = right - density * 10f;
        paint.setColor(lavender);
        canvas.drawRoundRect(left, cy - radius, right, cy + radius, radius, radius, paint);
        long age = now - finishedAt;
        if (age < 300L) {
            float t = age / 300f;
            float pulse = density * (2f + 4f * t);
            paint.setColor(pink);
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4d;
                float dx = (float) Math.cos(a);
                float dy = (float) Math.sin(a);
                paint.setStrokeWidth(density * 1.8f);
                canvas.drawLine(x + dx * pulse, cy + dy * pulse,
                        x + dx * (pulse + density * 4f), cy + dy * (pulse + density * 4f), paint);
            }
            paint.setColor(ink);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(density * 2.6f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawLine(x - density * 4f, cy, x - density, cy + density * 3f, paint);
            canvas.drawLine(x - density, cy + density * 3f, x + density * 5f, cy - density * 4f, paint);
            paint.setStyle(Paint.Style.FILL);
            if (age < 280L) postInvalidateOnAnimation();
        }
    }

    private void drawStorm(Canvas canvas, float x, float cy, long elapsed) {
        paint.setColor(ink);
        float cloud = density * 6.2f;
        canvas.drawCircle(x - cloud * 0.7f, cy - cloud * 0.8f, cloud * 0.72f, paint);
        canvas.drawCircle(x, cy - cloud * 1.25f, cloud, paint);
        canvas.drawCircle(x + cloud * 0.8f, cy - cloud * 0.68f, cloud * 0.7f, paint);
        canvas.drawRoundRect(x - cloud * 1.3f, cy - cloud * 0.7f,
                x + cloud * 1.3f, cy + cloud * 0.12f, cloud * 0.38f, cloud * 0.38f, paint);

        paint.setColor(pink);
        float phase = (elapsed % 520L) / 520f;
        for (int i = 0; i < 3; i++) {
            float f = (phase + i / 3f) % 1f;
            float px = x - density * (8f + f * (19f + i * 3f));
            float py = cy - density * (4f + (float) Math.sin(f * Math.PI) * (9f + i));
            canvas.drawCircle(px, py, density * (1.8f + (i % 2) * 0.7f), paint);
        }

        paint.setColor(ink);
        paint.setTextSize(density * 11f);
        String rumble = "ゴゴゴゴ";
        float textWidth = paint.measureText(rumble);
        float textX = x - textWidth - cloud * 1.7f;
        if (textX < density * 4f) textX = x + cloud * 1.7f;
        if (textX + textWidth < getWidth() - density * 4f) {
            paint.setAlpha(170);
            canvas.drawText(rumble, textX, cy - cloud * 1.5f, paint);
            paint.setAlpha(255);
        }
    }
}
