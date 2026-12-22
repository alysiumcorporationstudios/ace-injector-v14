package com.nusantara.injector.util;

import android.content.Context;
import android.view.View;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.TranslateAnimation;

/**
 * Small shared UI effects for the new ACE screens: shimmer skeleton loaders,
 * staggered fade + slide-up enter animations and count-up numbers.
 */
public final class AceUi {
    private AceUi() {}

    /** Pulsing shimmer: attach to skeleton placeholder views. */
    public static void shimmer(View v) {
        if (v == null) return;
        Animation a = new AlphaAnimation(0.45f, 1f);
        a.setDuration(700);
        a.setRepeatMode(Animation.REVERSE);
        a.setRepeatCount(Animation.INFINITE);
        a.setInterpolator(new DecelerateInterpolator());
        v.clearAnimation();
        v.startAnimation(a);
    }

    public static void stopShimmer(View v) {
        if (v != null) v.clearAnimation();
    }

    /** Fade + slide-up, staggered by index. */
    public static void enter(View v, int index) {
        if (v == null) return;
        TranslateAnimation slide = new TranslateAnimation(0, 0, dp(v, 26), 0);
        AlphaAnimation fade = new AlphaAnimation(0f, 1f);
        slide.setDuration(300);
        fade.setDuration(300);
        slide.setStartOffset(index * 55L);
        fade.setStartOffset(index * 55L);
        slide.setInterpolator(new DecelerateInterpolator());
        v.clearAnimation();
        v.startAnimation(slide);
        v.startAnimation(fade);
        v.setAlpha(1f);
    }

    /** Animates a TextView from 0 to the target (used for usage totals). */
    public static void countUp(final android.widget.TextView view, final long target,
                               final Format format) {
        if (view == null) return;
        long start = System.currentTimeMillis();
        final long duration = 700L;
        view.post(new Runnable() {
            @Override
            public void run() {
                long t = System.currentTimeMillis() - start;
                float frac = Math.min(1f, t / (float) duration);
                // ease-out cubic
                float eased = 1f - (float) Math.pow(1f - frac, 3.0);
                view.setText(format.render((long) (target * eased)));
                if (frac < 1f) {
                    view.postDelayed(this, 16L);
                }
            }
        });
    }

    public interface Format {
        String render(long value);
    }

    // ---------- semantic theme tokens ----------
    // Every colour on the new ACE screens resolves from the ACTIVE theme
    // (attr -> @color -> values vs values-night). The in-app Theme setting
    // (Light / Dark / System) drives AppCompatDelegate.setDefaultNightMode,
    // so these helpers follow it automatically — in both phone orientations
    // of the system dark mode. No hardcoded colours anywhere.

    private static int col(Context c, int res) {
        try {
            return androidx.core.content.ContextCompat.getColor(c, res);
        } catch (Throwable ignored) {
            return res;
        }
    }

    /** Resolves a theme attribute to a colour int (attr -> @color chain). */
    public static int tok(Context c, int attr) {
        try {
            android.util.TypedValue tv = new android.util.TypedValue();
            if (c.getTheme().resolveAttribute(attr, tv, true)) {
                if (tv.type >= android.util.TypedValue.TYPE_FIRST_COLOR_INT
                        && tv.type <= android.util.TypedValue.TYPE_LAST_COLOR_INT) {
                    return tv.data;
                }
                if (tv.type == android.util.TypedValue.TYPE_REFERENCE
                        || tv.type == android.util.TypedValue.TYPE_STRING) {
                    try {
                        return androidx.core.content.ContextCompat.getColor(c, tv.data);
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return col(c, vpn.aceinjector.by.toxicdeemodder.R.color.tok_text_primary);
    }

    /** Main text colour (?attr/textPrimary). */
    public static int txt(Context c) {
        return tok(c, vpn.aceinjector.by.toxicdeemodder.R.attr.textPrimary);
    }

    /** Muted/secondary text (?attr/textSecondary). */
    public static int mut(Context c) {
        return tok(c, vpn.aceinjector.by.toxicdeemodder.R.attr.textSecondary);
    }

    /** Subtle stroke/track colour (?attr/outline). */
    public static int strk(Context c) {
        return tok(c, vpn.aceinjector.by.toxicdeemodder.R.attr.outline);
    }

    /** Card surface colour (?attr/surface). */
    public static int card(Context c) {
        return tok(c, vpn.aceinjector.by.toxicdeemodder.R.attr.surface);
    }

    /** Screen background (?attr/bg). */
    public static int bg(Context c) {
        return tok(c, vpn.aceinjector.by.toxicdeemodder.R.attr.bg);
    }

    /** Glass surface (?attr/surfaceGlass). */
    public static int glass(Context c) {
        return tok(c, vpn.aceinjector.by.toxicdeemodder.R.attr.surfaceGlass);
    }

    /** The accent colour of the active theme (?attr/accent = the app primary,
     *  retinted by the premium accent overlays). */
    public static int accent(Context c) {
        return tok(c, vpn.aceinjector.by.toxicdeemodder.R.attr.accent);
    }

    /** Text/icon colour on top of the accent (?attr/onAccent). */
    public static int onAccent(Context c) {
        return tok(c, vpn.aceinjector.by.toxicdeemodder.R.attr.onAccent);
    }

    /** Gold brand colour (?attr/premiumGold = #F5B93A in both modes). */
    public static int gold(Context c) {
        return tok(c, vpn.aceinjector.by.toxicdeemodder.R.attr.premiumGold);
    }

    /** Dark text used on top of premiumGold. */
    public static int onGold(Context c) {
        return col(c, vpn.aceinjector.by.toxicdeemodder.R.color.ace_on_gold);
    }

    public static int success(Context c) {
        return tok(c, vpn.aceinjector.by.toxicdeemodder.R.attr.success);
    }

    public static int warning(Context c) {
        return tok(c, vpn.aceinjector.by.toxicdeemodder.R.attr.warning);
    }

    public static int danger(Context c) {
        return tok(c, vpn.aceinjector.by.toxicdeemodder.R.attr.danger);
    }

    /** White text used on brand surfaces (hero gradient, dark tooltips) that
     *  keep the same look in light and dark mode. */
    public static int onWhite(Context c) {
        return col(c, vpn.aceinjector.by.toxicdeemodder.R.color.ace_tooltip_text);
    }

    /** Soft lavender subtitle on the brand hero gradient. */
    public static int onHeroSub(Context c) {
        return col(c, vpn.aceinjector.by.toxicdeemodder.R.color.ace_hero_sub);
    }

    /** Scrim over locked/blurred content (both modes). */
    public static int scrim(Context c) {
        return col(c, vpn.aceinjector.by.toxicdeemodder.R.color.tok_scrim);
    }

    /**
     * THE chip text selector as a ColorStateList built from the theme tokens:
     * activated = onAccent, disabled = textSecondary, default = textSecondary.
     * Pair with R.drawable.tok_chip_bg and chip.setActivated(selected).
     */
    public static android.content.res.ColorStateList chipText(Context c) {
        int on = onAccent(c);
        int off = mut(c);
        return new android.content.res.ColorStateList(
                new int[][]{
                        {-android.R.attr.state_enabled},
                        {android.R.attr.state_activated},
                        {}
                },
                new int[]{off, on, off});
    }

    /** THE button text selector: enabled = onAccent, disabled = textSecondary. */
    public static android.content.res.ColorStateList buttonText(Context c) {
        try {
            return android.content.res.ColorStateList.createFromXml(c.getResources(),
                    c.getResources().getXml(
                            vpn.aceinjector.by.toxicdeemodder.R.color.tok_button_text),
                    c.getTheme());
        } catch (Throwable ignored) {
            int on = onAccent(c);
            int off = mut(c);
            return new android.content.res.ColorStateList(
                    new int[][]{{-android.R.attr.state_enabled}, {}},
                    new int[]{off, on});
        }
    }

    private static int dp(View v, int d) {
        return (int) (d * v.getResources().getDisplayMetrics().density + 0.5f);
    }
}
