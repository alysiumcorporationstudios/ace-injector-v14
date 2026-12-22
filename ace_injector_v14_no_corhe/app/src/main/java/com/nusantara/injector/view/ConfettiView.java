package com.nusantara.injector.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.View;

import java.util.Random;

/**
 * Lightweight confetti animation for the New Year card.
 *
 * Deliberately dependency free: a small particle array drawn on a Canvas, driven
 * by a 30 fps Handler tick. It stops itself when detached so it never keeps a
 * wakelock or burns battery in the background.
 */
public class ConfettiView extends View {

    private static final int[] PALETTE = {
            0xFFFFC93C, 0xFFE63946, 0xFF2A9D8F, 0xFF4CC9F0, 0xFFF72585, 0xFFFFFFFF
    };
    private static final int PARTICLE_COUNT = 70;
    private static final long FRAME_MS = 33L;

    private final Random random = new Random();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Handler handler = new Handler(Looper.getMainLooper());

    private float[] x, y, vx, vy, size, spin, angle;
    private int[] color;
    private boolean running;
    private boolean celebrated;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!running) {
                return;
            }
            step();
            invalidate();
            handler.postDelayed(this, FRAME_MS);
        }
    };

    public ConfettiView(Context context) {
        super(context);
        init();
    }

    public ConfettiView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ConfettiView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        x = new float[PARTICLE_COUNT];
        y = new float[PARTICLE_COUNT];
        vx = new float[PARTICLE_COUNT];
        vy = new float[PARTICLE_COUNT];
        size = new float[PARTICLE_COUNT];
        spin = new float[PARTICLE_COUNT];
        angle = new float[PARTICLE_COUNT];
        color = new int[PARTICLE_COUNT];
        paint.setStyle(Paint.Style.FILL);
    }

    /** Seeds a burst. Safe to call before layout: coordinates are fixed on first draw. */
    public void burst() {
        int width = Math.max(getWidth(), 1);
        int height = Math.max(getHeight(), 1);
        for (int i = 0; i < PARTICLE_COUNT; i++) {
            x[i] = random.nextFloat() * width;
            y[i] = -random.nextFloat() * height;
            vx[i] = (random.nextFloat() - 0.5f) * 1.6f;
            vy[i] = 1.2f + random.nextFloat() * 2.4f;
            size[i] = 5f + random.nextFloat() * 7f;
            spin[i] = (random.nextFloat() - 0.5f) * 12f;
            angle[i] = random.nextFloat() * 360f;
            color[i] = PALETTE[random.nextInt(PALETTE.length)];
        }
        celebrated = false;
    }

    public void start() {
        if (running) {
            return;
        }
        if (x[0] == 0f && y[0] == 0f) {
            burst();
        }
        running = true;
        handler.postDelayed(ticker, FRAME_MS);
    }

    public void stop() {
        running = false;
        handler.removeCallbacks(ticker);
    }

    public boolean isCelebrating() {
        return celebrated;
    }

    private void step() {
        int width = Math.max(getWidth(), 1);
        int height = Math.max(getHeight(), 1);
        for (int i = 0; i < PARTICLE_COUNT; i++) {
            x[i] += vx[i];
            y[i] += vy[i];
            angle[i] += spin[i];
            if (y[i] > height + 12f) {
                y[i] = -12f;
                x[i] = random.nextFloat() * width;
                vy[i] = 1.2f + random.nextFloat() * 2.4f;
            }
            if (x[i] < -12f) {
                x[i] = width + 12f;
            } else if (x[i] > width + 12f) {
                x[i] = -12f;
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        for (int i = 0; i < PARTICLE_COUNT; i++) {
            paint.setColor(color[i]);
            canvas.save();
            canvas.rotate(angle[i], x[i], y[i]);
            canvas.drawRect(x[i], y[i], x[i] + size[i], y[i] + size[i] * 0.55f, paint);
            canvas.restore();
        }
        if (!celebrated && running) {
            celebrated = true;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility != VISIBLE) {
            stop();
        }
    }

    /** Exposed for tests and for the settings preview. */
    public static int paletteColorAt(int index) {
        return PALETTE[Math.abs(index) % PALETTE.length];
    }
}
