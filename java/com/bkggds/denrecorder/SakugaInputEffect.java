package com.bkggds.denrecorder;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

/** Small caret dust reaction inspired by Sakuga VFX's sakuga-input control. */
final class SakugaInputEffect extends View {
    private static final int PARTICLES = 8;
    private static final long DURATION_MS = 270L;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] originX = new float[PARTICLES];
    private final float[] originY = new float[PARTICLES];
    private final float[] speedX = new float[PARTICLES];
    private final float[] speedY = new float[PARTICLES];
    private final float[] radius = new float[PARTICLES];
    private final int[] colors = new int[3];
    private long startedAt;
    private boolean active;

    SakugaInputEffect(Context context, int ink, int lavender, int pink) {
        super(context);
        colors[0] = lavender;
        colors[1] = pink;
        colors[2] = ink;
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void kick(float x, float y) {
        startedAt = SystemClock.uptimeMillis();
        for (int i = 0; i < PARTICLES; i++) {
            double angle = (Math.PI * 2.0 * i / PARTICLES) - Math.PI * 0.82;
            float speed = getResources().getDisplayMetrics().density * (18f + (i % 3) * 4f);
            originX[i] = x;
            originY[i] = y;
            speedX[i] = (float) Math.cos(angle) * speed;
            speedY[i] = (float) Math.sin(angle) * speed - speed * 0.16f;
            radius[i] = getResources().getDisplayMetrics().density * (1.6f + (i % 3) * 0.65f);
        }
        active = true;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!active) return;
        float density = getResources().getDisplayMetrics().density;
        float t = Math.min(1f, (SystemClock.uptimeMillis() - startedAt) / (float) DURATION_MS);
        float travel = t * (0.74f + t * 0.26f);
        int alpha = Math.round(215f * (1f - t));
        for (int i = 0; i < PARTICLES; i++) {
            float x = originX[i] + speedX[i] * travel;
            float y = originY[i] + speedY[i] * travel + density * 14f * t * t;
            paint.setColor(colors[i % colors.length]);
            paint.setAlpha(alpha);
            canvas.drawCircle(x, y, radius[i] * (0.75f + t * 0.5f), paint);
        }
        if (t < 1f) {
            postInvalidateOnAnimation();
        } else {
            active = false;
        }
    }
}
