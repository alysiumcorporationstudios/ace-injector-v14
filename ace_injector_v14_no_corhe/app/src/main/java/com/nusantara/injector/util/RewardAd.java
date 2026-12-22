package com.nusantara.injector.util;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.VideoView;
import android.widget.Toast;

import com.nusantara.injector.account.ConnectionTimeManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import vpn.aceinjector.by.toxicdeemodder.R;

/**
 * In-app reward gate. Not AdMob: the creative comes from the Supabase "ads"
 * table. A row may carry either an image_url (poster card) or a video_url
 * (YouTube clip rendered in a WebView), and skip_seconds sets how long the
 * user has to watch before the reward unlocks.
 */
public final class RewardAd {

    public static final int WATCH_SECONDS = 25;
    private static final long UNLOCK_MS = 6L * 60L * 60L * 1000L;
    private static final String PREFS = "ace_reward_ad";
    private static final String K_UNTIL = "unlock_until";
    private static final String K_AD = "ad_";
    private static final String K_IMG = "img_";
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();

    private RewardAd() {
    }

    public static boolean isUnlocked(Context ctx) {
        try {
            SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            return p.getLong(K_UNTIL, 0L) > System.currentTimeMillis();
        } catch (Throwable t) {
            return false;
        }
    }

    public static long minutesLeft(Context ctx) {
        try {
            SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            long left = p.getLong(K_UNTIL, 0L) - System.currentTimeMillis();
            return left <= 0 ? 0 : Math.max(1, left / 60000L);
        } catch (Throwable t) {
            return 0;
        }
    }

    private static void unlock(Context ctx) {
        try {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putLong(K_UNTIL, System.currentTimeMillis() + UNLOCK_MS).commit();
        } catch (Throwable ignored) {
        }
    }

    private static JSONObject cachedRaw(Context ctx, String placement) {
        try {
            String raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(K_AD + placement, "");
            if (raw != null && raw.length() > 0) {
                return new JSONObject(raw);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static JSONObject cached(Context ctx, String placement) {
        try {
            String raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(K_AD + placement, "");
            if (raw != null && raw.length() > 0) {
                return new JSONObject(raw);
            }
        } catch (Throwable ignored) {
        }
        JSONObject o = new JSONObject();
        try {
            o.put("badge", "REWARD");
            o.put("title", "Unlock offline configs");
            o.put("body", "Watch the clip and every config is saved to this phone, so the app keeps working with no data.");
            o.put("cta", "Claim reward");
        } catch (Throwable ignored) {
        }
        return o;
    }

    private static void cacheAd(Context ctx, String placement, JSONObject ad) {
        try {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(K_AD + placement, ad.toString()).commit();
        } catch (Throwable ignored) {
        }
    }

    private static Bitmap poster(Context ctx, String url) {
        if (url == null || url.length() == 0) {
            return null;
        }
        try {
            File f = new File(ctx.getCacheDir(), K_IMG + Math.abs(url.hashCode()) + ".img");
            if (f.exists() && f.length() > 0) {
                return BitmapFactory.decodeFile(f.getAbsolutePath());
            }
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            if (c.getResponseCode() / 100 != 2) {
                return null;
            }
            InputStream in = c.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) {
                bo.write(b, 0, n);
            }
            in.close();
            byte[] data = bo.toByteArray();
            FileOutputStream out = new FileOutputStream(f);
            out.write(data);
            out.close();
            return BitmapFactory.decodeByteArray(data, 0, data.length);
        } catch (Throwable t) {
            return null;
        }
    }

    private static int watchSeconds(JSONObject ad) {
        int s = ad == null ? 0 : ad.optInt("skip_seconds", 0);
        if (s < 5) {
            s = WATCH_SECONDS;
        }
        return Math.min(40, s);
    }

    static String videoId(String url) {
        if (url == null || url.length() == 0) {
            return null;
        }
        String[] patterns = {
                "youtu\\.be/([A-Za-z0-9_-]{6,})",
                "[?&]v=([A-Za-z0-9_-]{6,})",
                "/embed/([A-Za-z0-9_-]{6,})",
                "/shorts/([A-Za-z0-9_-]{6,})"
        };
        for (String p : patterns) {
            Matcher m = Pattern.compile(p).matcher(url);
            if (m.find()) {
                return m.group(1);
            }
        }
        return null;
    }
    private static final String FALLBACK_PLACEMENTS = "offline_configs,launcher,banner";

    private static JSONObject fetchAd(String placement) {
        JSONObject ad = queryAd("placement=eq." + placement);
        if (ad == null) {
            // no row for this placement yet: reuse any other active database ad
            ad = queryAd("placement=in.(" + FALLBACK_PLACEMENTS + ")");
        }
        return ad;
    }

    private static JSONObject queryAd(String placementFilter) {
        HttpURLConnection c = null;
        try {
            String url = StatsReporter.SUPABASE_URL + "/rest/v1/ads?active=eq.true&" + placementFilter
                    + "&order=sort_order.asc&limit=1";
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestProperty("apikey", StatsReporter.SUPABASE_KEY);
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            if (c.getResponseCode() / 100 != 2) {
                return null;
            }
            InputStream in = c.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) > 0) {
                bo.write(b, 0, n);
            }
            in.close();
            JSONArray arr = new JSONArray(bo.toString("UTF-8"));
            return arr.length() > 0 ? arr.getJSONObject(0) : null;
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) {
                c.disconnect();
            }
        }
    }

    /**
     * Database ad card (same Supabase "ads" source as the server list and banner) for
     * dialogs such as "add time". Loads in the background, then adds itself to the container.
     */
    public static void addDbAdCard(final Activity activity, final ViewGroup container,
                                   final String placement) {
        addDbAdCard(activity, container, placement, -1);
    }

    public static void addDbAdCard(final Activity activity, final ViewGroup container,
                                   final String placement, final int insertAt) {
        if (activity == null || container == null) return;
        if (com.nusantara.injector.account.AccountManager.isPremium(activity)) return;
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                JSONObject ad = fetchAd(placement);
                if (ad == null) ad = cachedRaw(activity, placement);
                if (ad == null) return;
                final JSONObject row = ad;
                final Bitmap bmp = poster(activity, row.optString("image_url", ""));
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (activity.isFinishing()) return;
                        float d = activity.getResources().getDisplayMetrics().density;
                        LinearLayout card = new LinearLayout(activity);
                        card.setOrientation(LinearLayout.VERTICAL);
                        GradientDrawable bg = new GradientDrawable();
                        bg.setColor(Color.WHITE);
                        bg.setCornerRadius(16 * d);
                        bg.setStroke((int) d, AceColors.hex_ffe5e7eb);
                        card.setBackground(bg);
                        card.setClipToOutline(true);
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                        lp.topMargin = (int) (10 * d);
                        card.setLayoutParams(lp);
                        if (bmp != null) {
                            ImageView iv = new ImageView(activity);
                            iv.setImageBitmap(bmp);
                            iv.setAdjustViewBounds(true);
                            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                            card.addView(iv, new LinearLayout.LayoutParams(-1, -2));
                        }
                        LinearLayout col = new LinearLayout(activity);
                        col.setOrientation(LinearLayout.VERTICAL);
                        int pad = (int) (12 * d);
                        col.setPadding(pad, pad, pad, pad);
                        TextView badge = new TextView(activity);
                        badge.setText(row.optString("badge", "AD").toUpperCase());
                        badge.setTextSize(10);
                        badge.setTypeface(null, android.graphics.Typeface.BOLD);
                        badge.setTextColor(AceColors.hex_ff03a300);
                        TextView title = new TextView(activity);
                        title.setText(row.optString("title", ""));
                        title.setTextSize(15);
                        title.setTypeface(null, android.graphics.Typeface.BOLD);
                        title.setTextColor(AceColors.hex_ff111827);
                        TextView cta = new TextView(activity);
                        cta.setText(row.optString("cta", "Open") + "  \u2192");
                        cta.setTextSize(12);
                        cta.setTypeface(null, android.graphics.Typeface.BOLD);
                        cta.setTextColor(AceColors.hex_ff04a300);
                        cta.setPadding(0, (int) (6 * d), 0, 0);
                        col.addView(badge);
                        col.addView(title);
                        col.addView(cta);
                        card.addView(col);
                        card.setOnClickListener(v -> {
                            StatsReporter.trackAd("promo_click");
                            String url = row.optString("url", "");
                            if (url.length() > 0) {
                                try {
                                    activity.startActivity(new android.content.Intent(
                                            android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)));
                                } catch (Throwable ignored) {
                                }
                            }
                        });
                        if (insertAt >= 0 && insertAt <= container.getChildCount()) {
                            container.addView(card, insertAt);
                        } else {
                            container.addView(card);
                        }
                        StatsReporter.trackAd("promo_view");
                    }
                });
            }
        });
    }

    private static final class Ui {
        final Activity a;
        final Dialog d;
        final JSONObject ad;
        final Runnable cb;
        final ImageView img;
        final WebView web;
        final TextView badge, title, body, clock, close;
        final Button cta;
        final ProgressBar bar;
        final Handler h = new Handler(Looper.getMainLooper());
        int total = WATCH_SECONDS;
        int left;
        boolean done;
        boolean mediaBound;

        Ui(Activity activity, JSONObject row, Runnable afterUnlock) {
            a = activity;
            ad = row;
            cb = afterUnlock;
            d = new Dialog(activity);
            d.requestWindowFeature(Window.FEATURE_NO_TITLE);

            FrameLayout root = new FrameLayout(activity);
            root.setBackgroundColor(Color.BLACK);

            img = new ImageView(activity);
            // Horizontal ad banners used to be CENTER_CROPped to fill the whole phone
            // screen, which cut off the text baked into them. Show the full image
            // instead, in the space between the top bar and the reward card.
            img.setScaleType(ImageView.ScaleType.FIT_CENTER);
            img.setAdjustViewBounds(true);
            final FrameLayout.LayoutParams imgLp = new FrameLayout.LayoutParams(-1, -1);
            imgLp.topMargin = dp(48);
            imgLp.bottomMargin = dp(260);
            imgLp.leftMargin = dp(12);
            imgLp.rightMargin = dp(12);
            root.addView(img, imgLp);

            web = new WebView(activity);
            web.setBackgroundColor(Color.BLACK);
            web.setVisibility(View.GONE);
            root.addView(web, full());

            LinearLayout top = new LinearLayout(activity);
            top.setOrientation(LinearLayout.VERTICAL);
            bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            bar.setProgress(0);
            top.addView(bar, new LinearLayout.LayoutParams(-1, dp(3)));

            LinearLayout rowBar = new LinearLayout(activity);
            rowBar.setGravity(Gravity.CENTER_VERTICAL);
            rowBar.setPadding(dp(14), dp(10), dp(14), 0);
            TextView tag = label("Ad", 11, Color.WHITE, true);
            tag.setBackground(round(0x44FFFFFF, 6));
            tag.setPadding(dp(8), dp(3), dp(8), dp(3));
            rowBar.addView(tag);
            View spacer = new View(activity);
            rowBar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
            close = label("\u2715", 18, 0x66FFFFFF, true);
            close.setPadding(dp(10), dp(4), dp(10), dp(4));
            rowBar.addView(close);
            top.addView(rowBar);
            root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

            LinearLayout card = new LinearLayout(activity);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(18), dp(16), dp(18), dp(16));
            card.setBackground(round(Color.WHITE, 20));
            badge = label("", 11, 0xFF03A300, true);
            title = label("", 19, 0xFF111827, true);
            title.setPadding(0, dp(6), 0, 0);
            body = label("", 13, 0xFF6B7280, false);
            body.setPadding(0, dp(6), 0, 0);
            clock = label("", 12, 0xFF03A300, true);
            clock.setPadding(0, dp(12), 0, 0);
            card.addView(badge);
            card.addView(title);
            card.addView(body);
            card.addView(clock);
            cta = new Button(activity);
            cta.setAllCaps(false);
            cta.setTextColor(Color.WHITE);
            cta.setEnabled(false);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, dp(48));
            cp.topMargin = dp(10);
            card.addView(cta, cp);
            FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
            cardParams.setMargins(dp(12), 0, dp(12), dp(20));
            root.addView(card, cardParams);
            // Keep the picture clear of the card whatever the text length is.
            card.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View v, int l, int t, int r, int b,
                                           int ol, int ot, int or, int ob) {
                    int want = (b - t) + dp(20) + dp(12);
                    if (imgLp.bottomMargin != want && (b - t) > 0) {
                        imgLp.bottomMargin = want;
                        img.setLayoutParams(imgLp);
                    }
                }
            });

            d.setContentView(root);
            Window w = d.getWindow();
            if (w != null) {
                w.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
                w.setLayout(-1, -1);
            }
            close.setOnClickListener(v -> {
                if (done) {
                    StatsReporter.trackAd("ad_close");
                    d.dismiss();
                }
            });
            cta.setOnClickListener(v -> {
                if (done) {
                    grant();
                }
            });
        }

        int dp(int v) {
            return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                    a.getResources().getDisplayMetrics());
        }

        FrameLayout.LayoutParams full() {
            return new FrameLayout.LayoutParams(-1, -1);
        }

        GradientDrawable round(int argb, int radiusDp) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(argb);
            g.setCornerRadius(dp(radiusDp));
            return g;
        }

        TextView label(String text, int sp, int argb, boolean bold) {
            TextView t = new TextView(a);
            t.setText(text);
            t.setTextSize(sp);
            t.setTextColor(argb);
            if (bold) {
                t.setTypeface(null, android.graphics.Typeface.BOLD);
            }
            return t;
        }

        void bind(final JSONObject row) {
            if (row == null) {
                return;
            }
            badge.setText(row.optString("badge", "REWARD").toUpperCase());
            title.setText(row.optString("title", "Unlock offline configs"));
            body.setText(row.optString("body", ""));
            cta.setText(row.optString("cta", "Claim reward"));
            total = watchSeconds(row);
            left = total;
            refreshClock();
            String vid = videoId(row.optString("video_url", ""));
            final String direct = row.optString("video_url", "");
            final boolean hasImage = row.optString("image_url", "").length() > 0;
            if (vid != null) {
                play(vid, total);
            } else if (direct.toLowerCase().endsWith(".mp4")) {
                playUri(direct);
            } else if (!hasImage) {
                playLocalPromo();
            } else {
                EXEC.execute(new Runnable() {
                    @Override
                    public void run() {
                        final Bitmap bm = poster(a, row.optString("image_url", ""));
                        if (bm != null) {
                            a.runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    img.setImageBitmap(bm);
                                }
                            });
                        }
                    }
                });
            }
        }


        /** Bundled promo clip: shown when the ad row has no media or the network failed. */
        void playLocalPromo() {
            playUri("android.resource://" + a.getPackageName() + "/" + R.raw.reward_promo);
        }

        /** Called when the fresh-ad fetch failed so the screen never sits on a black surface. */
        void bindFallback(JSONObject row) {
            if (mediaBound) {
                return;
            }
            if (row != null && row.optString("video_url", "").length() > 0) {
                bind(row);
                return;
            }
            playLocalPromo();
        }

        void playUri(String uri) {
            try {
                web.setVisibility(View.GONE);
                img.setVisibility(View.GONE);
                android.view.ViewGroup parent = (android.view.ViewGroup) web.getParent();
                // drop any previous player view before adding a new one (rebinds/fallbacks)
                for (int i = parent.getChildCount() - 1; i >= 0; i--) {
                    android.view.View child = parent.getChildAt(i);
                    if (child instanceof VideoView) {
                        parent.removeView(child);
                    }
                }
                final VideoView vv = new VideoView(a);
                parent.addView(vv, 0, new FrameLayout.LayoutParams(-1, -1));
                vv.setVideoURI(android.net.Uri.parse(uri));
                vv.setOnPreparedListener(new android.media.MediaPlayer.OnPreparedListener() {
                    @Override
                    public void onPrepared(android.media.MediaPlayer mp) {
                        mp.setLooping(true);
                        mp.setVolume(0f, 0f);
                    }
                });
                vv.setOnErrorListener(new android.media.MediaPlayer.OnErrorListener() {
                    @Override
                    public boolean onError(android.media.MediaPlayer mp, int what, int extra) {
                        // broken/missing remote clip: fall back to the bundled promo video
                        if (!uri.startsWith("android.resource")) {
                            playLocalPromo();
                        }
                        return true;
                    }
                });
                vv.start();
                mediaBound = true;
            } catch (Throwable ignored) {
            }
        }

        void play(String vid, int secs) {
            try {
                WebSettings ws = web.getSettings();
                ws.setJavaScriptEnabled(true);
                ws.setDomStorageEnabled(true);
                ws.setMediaPlaybackRequiresUserGesture(false);
                ws.setUserAgentString("Mozilla/5.0 (Linux; Android 13; Pixel 7) "
                        + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36");
                String html = "<html><body style='margin:0;padding:0;background:#000;overflow:hidden'>"
                        + "<iframe width='100%' height='100%' src='https://www.youtube.com/embed/" + vid
                        + "?autoplay=1&mute=1&controls=0&origin=https%3A%2F%2Face-injector.app&modestbranding=1&playsinline=1&rel=0&fs=0"
                        + "&iv_load_policy=3&start=0&end=" + secs
                        + "' frameborder='0' allow='autoplay; encrypted-media' allowfullscreen></iframe>"
                        + "</body></html>";
                web.setWebViewClient(new WebViewClient() {
                    @Override
                    public void onReceivedError(WebView v, int code, String desc, String url) {
                        v.setVisibility(View.GONE);
                        img.setVisibility(View.VISIBLE);
                        // show the bundled promo clip behind the poster so something plays
                        playLocalPromo();
                    }
                });
                web.loadDataWithBaseURL("https://ace-injector.app/", html, "text/html", "utf-8", null);
                web.setVisibility(View.VISIBLE);
                img.setVisibility(View.GONE);
                mediaBound = true;
            } catch (Throwable ignored) {
            }
        }

        void refreshClock() {
            clock.setText(left > 0 ? "Reward in " + left + "s" : "Reward ready");
        }

        void finishCountdown() {
            done = true;
            cta.setEnabled(true);
            cta.setBackground(round(0xFF04D000, 24));
            close.setTextColor(Color.WHITE);
            refreshClock();
        }

        void grant() {
            h.removeCallbacksAndMessages(null);
            unlock(a);
            StatsReporter.trackAd("ad_click");
            StatsReporter.trackAd("reward_earned");
            ConnectionTimeManager.addHour(a);
            try {
                d.dismiss();
            } catch (Throwable ignored) {
            }
            Toast.makeText(a, "Added 1 hour of free connection time", Toast.LENGTH_SHORT).show();
            if (cb != null) {
                try {
                    cb.run();
                } catch (Throwable ignored) {
                }
            }
        }

        final Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (left > 0) {
                    left--;
                }
                bar.setProgress(total <= 0 ? 100 : (int) ((total - left) * 100f / total));
                if (left > 0) {
                    refreshClock();
                    h.postDelayed(this, 1000);
                } else {
                    finishCountdown();
                }
            }
        };

        void show() {
            try {
                d.show();
            } catch (Throwable t) {
                return;
            }
            refreshClock();
            h.postDelayed(tick, 1000);
        }
    }

    public static void showLocked(final Activity activity, final String placement,
                                  final Runnable onUnlocked) {
        if (activity == null) {
            return;
        }
        if (com.nusantara.injector.account.AccountManager.isPremium(activity)) {
            if (onUnlocked != null) onUnlocked.run();
            return;
        }
        final JSONObject ad = cached(activity, placement);
        final Ui ui = new Ui(activity, ad, onUnlocked);
        StatsReporter.trackAd("reward_watch_start");
        ui.show();
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                final JSONObject fresh = fetchAd(placement);
                if (fresh == null) {
                    // network failed / no ad row: still guarantee a video on screen
                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            ui.bindFallback(cachedRaw(activity, placement));
                        }
                    });
                    return;
                }
                cacheAd(activity, placement, fresh);
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        ui.bind(fresh);
                    }
                });
            }
        });
    }

    public static void addPromoRow(final Activity activity, final LinearLayout container,
                                   final String placement) {
        if (activity == null || container == null) {
            return;
        }
        if (com.nusantara.injector.account.AccountManager.isPremium(activity)) return;
        final SharedPreferences p = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (System.currentTimeMillis() - p.getLong("promo_" + placement, 0L) < 600000L) {
            return;
        }
        final JSONObject ad = cachedRaw(activity, placement);
        if (ad == null) {
            return;
        }
        p.edit().putLong("promo_" + placement, System.currentTimeMillis()).apply();

        int pad = (int) (14 * activity.getResources().getDisplayMetrics().density);
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(18 * activity.getResources().getDisplayMetrics().density);
        bg.setStroke((int) activity.getResources().getDisplayMetrics().density,
                AceColors.hex_ffe5e7eb);
        card.setBackground(bg);

        TextView b = new TextView(activity);
        b.setText(ad.optString("badge", "PROMO").toUpperCase());
        b.setTextSize(10);
        b.setTextColor(AceColors.hex_ff03a300);
        b.setTypeface(null, android.graphics.Typeface.BOLD);

        TextView t = new TextView(activity);
        t.setText(ad.optString("title", ""));
        t.setTextSize(15);
        t.setTextColor(AceColors.hex_ff111827);
        t.setTypeface(null, android.graphics.Typeface.BOLD);

        TextView c = new TextView(activity);
        c.setText(ad.optString("cta", "Open") + "  \u2192");
        c.setTextSize(12);
        c.setTextColor(AceColors.hex_ff04a300);
        c.setTypeface(null, android.graphics.Typeface.BOLD);
        c.setPadding(0, (int) (6 * activity.getResources().getDisplayMetrics().density), 0, 0);

        card.addView(b);
        card.addView(t);
        card.addView(c);
        card.setOnClickListener(v -> {
            StatsReporter.trackAd("promo_click");
            String url = ad.optString("url", "");
            if (url.length() > 0) {
                try {
                    activity.startActivity(new android.content.Intent(
                            android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)));
                } catch (Throwable ignored) {
                }
            }
        });
        container.addView(card);
        StatsReporter.trackAd("promo_view");
    }
}
