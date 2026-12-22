package com.nusantara.injector.ui;

import com.nusantara.injector.util.AceUi;

import vpn.aceinjector.by.toxicdeemodder.R;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.CornerPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.animation.DecelerateInterpolator;

import com.nusantara.injector.util.UsageStore;

import java.util.List;

/**
 * Custom bar chart for the usage screen: bars grow in with animation, tap a
 * bar for a tooltip (date, down, up), today is highlighted gold.
 * Dependency-free, sized to its parent width.
 */
public class BarChartView extends android.view.View {

    public static class Bar {
        public String day;       // yyyy-MM-dd
        public long rx, tx;      // bytes
        public boolean today;
    }

    private List<Bar> bars;
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint downPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint upPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tooltipPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tooltipBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private long maxValue = 1;
    private float progress = 0f;           // grow-in animation 0..1
    private long animStart;
    private boolean animating;
    private int tappedIndex = -1;
    private final DecelerateInterpolator ease = new DecelerateInterpolator(1.6f);
    private Runnable redraw;

    public BarChartView(Context context) {
        super(context);
        init();
    }

    public BarChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        downPaint.setColor(colorOf(R.color.ace_chart_down));
        upPaint.setColor(colorOf(R.color.ace_chart_up));
        barPaint.setColor(AceUi.strk(getContext()));
        tooltipBg.setColor(colorOf(R.color.ace_tooltip_bg));
        tooltipPaint.setColor(colorOf(R.color.ace_tooltip_text));
        tooltipPaint.setTextSize(dip(11));
        axisPaint.setColor(AceUi.mut(getContext()));
        axisPaint.setTextSize(dip(9));

        final GestureDetector tap = new GestureDetector(getContext(),
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onSingleTapConfirmed(MotionEvent e) {
                        onTap(e.getX());
                        return true;
                    }
                });
        setOnTouchListener((v, event) -> {
            tap.onTouchEvent(event);
            return true;
        });
    }

    /** Sets data and starts the grow-in animation. */
    public void setData(List<Bar> data) {
        bars = data;
        maxValue = 1;
        if (bars != null) {
            for (Bar b : bars) {
                maxValue = Math.max(maxValue, b.rx + b.tx);
            }
        }
        tappedIndex = -1;
        animStart = System.currentTimeMillis();
        animating = true;
        tickAnimation();
    }

    private void tickAnimation() {
        long t = System.currentTimeMillis() - animStart;
        progress = Math.min(1f, t / 620f);
        invalidate();
        if (progress < 1f && animating) {
            postDelayed(() -> tickAnimation(), 16L);
        } else {
            animating = false;
        }
    }

    private void onTap(float x) {
        if (bars == null || bars.isEmpty()) return;
        float slot = getWidth() / (float) bars.size();
        int idx = (int) (x / slot);
        if (idx < 0 || idx >= bars.size()) return;
        tappedIndex = (tappedIndex == idx) ? -1 : idx;
        invalidate();
        if (redraw != null) redraw.run();
    }

    /** Register a callback fired after a bar tap (to show the tooltip text). */
    public void setOnBarTap(Runnable r) {
        redraw = r;
    }

    /** Day label for the currently tapped bar, or null. */
    public String tappedTooltip() {
        if (tappedIndex < 0 || bars == null || tappedIndex >= bars.size()) return null;
        Bar b = bars.get(tappedIndex);
        return b.day.substring(5) + "  ↓ " + UsageStore.bytes(b.rx)
                + "  ↑ " + UsageStore.bytes(b.tx);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (bars == null || bars.isEmpty()) return;
        float w = getWidth();
        float h = getHeight() - dip(16);
        float slot = w / bars.size();
        float barW = Math.max(dip(4), slot * 0.62f);
        float eased = ease.getInterpolation(progress);

        for (int i = 0; i < bars.size(); i++) {
            Bar b = bars.get(i);
            float full = (b.rx + b.tx) / (float) maxValue * h;
            float cur = full * eased;
            float left = i * slot + (slot - barW) / 2f;
            float bottom = h;

            if (full < 0.5f) {
                // empty day: faint baseline so the row never looks blank
                barPaint.setColor(AceUi.strk(getContext()));
                canvas.drawRoundRect(left, bottom - dip(2), left + barW, bottom,
                        dip(2), dip(2), barPaint);
                barPaint.setColor(AceUi.strk(getContext()));
            }

            if (b.today) {
                downPaint.setColor(AceUi.accent(getContext()));
                upPaint.setColor(AceUi.accent(getContext()));
            } else {
                downPaint.setColor(colorOf(R.color.ace_chart_down));
                upPaint.setColor(colorOf(R.color.ace_chart_up));
            }
            // down portion (bottom), up portion (top) of the stacked bar
            float downH = full <= 0 ? 0 : cur * (b.rx / (float) Math.max(1, b.rx + b.tx));
            float upH = cur - downH;
            if (downH > 0.5f) {
                canvas.drawRoundRect(left, bottom - downH, left + barW, bottom, dip(3), dip(3), downPaint);
            }
            if (upH > 0.5f) {
                canvas.drawRoundRect(left, bottom - downH - upH, left + barW, bottom - downH,
                        dip(3), dip(3), upPaint);
            }
            if (downH + upH < 0.5f && full > 0.5f) {
                barPaint.setColor(b.today ? colorOf(R.color.ace_chart_baseline)
                        : AceUi.strk(getContext()));
                canvas.drawRoundRect(left, bottom - dip(2), left + barW, bottom, dip(2), dip(2), barPaint);
            }
            // date label every ~5 bars on 30-day mode
            if (bars.size() > 14) {
                if (i % 7 == 0) {
                    canvas.drawText(b.day.substring(8), i * slot, h + dip(12), axisPaint);
                }
            } else {
                canvas.drawText(b.day.substring(8), i * slot + slot / 4f, h + dip(12), axisPaint);
            }
        }

        // tooltip bubble
        if (tappedIndex >= 0 && tappedIndex < bars.size()) {
            String text = tappedTooltip();
            float tw = tooltipPaint.measureText(text) + dip(16);
            float tx = Math.min(Math.max(0, tappedIndex * slot + slot / 2f - tw / 2f),
                    w - tw);
            float ty = dip(2);
            canvas.drawRoundRect(tx, ty, tx + tw, ty + dip(22), dip(8), dip(8), tooltipBg);
            canvas.drawText(text, tx + dip(8), ty + dip(15), tooltipPaint);
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int desiredH = dip(160);
        int hMode = MeasureSpec.getMode(heightSpec);
        int hSize = MeasureSpec.getSize(heightSpec);
        int height = hMode == MeasureSpec.EXACTLY ? hSize
                : MeasureSpec.makeMeasureSpec(desiredH, MeasureSpec.EXACTLY);
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), height);
    }

    /** Empty days keep a faint baseline bar so the chart never looks empty. */
    private int colorOf(int res) {
        try {
            return androidx.core.content.ContextCompat.getColor(getContext(), res);
        } catch (Throwable e) {
            return colorOf(R.color.ace_chart_down);
        }
    }

    private int dip(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
