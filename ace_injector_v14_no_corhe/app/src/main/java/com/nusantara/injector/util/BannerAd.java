package com.nusantara.injector.util;

import com.nusantara.injector.account.AccountManager;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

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

import vpn.aceinjector.by.toxicdeemodder.R;

/**
 * Banner ad card rendered directly under the Logs button on the main screen.
 *
 * - Uses the same Supabase "ads" source as the fullscreen dialog
 *   ({@link LauncherAd}) — no new ad system needed.
 * - Only loads/shows while the device has internet (mobile/wifi) or the VPN
 *   is connected; it hides itself when the network drops.
 * - Offline: the last seen banner is restored from the cache and stays
 *   tappable; it refreshes automatically when the ad changes online.
 */
public final class BannerAd {

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final int MAX_IMAGE_BYTES = 2 * 1024 * 1024;
    private static final long REFRESH_INTERVAL_MS = 5 * 60 * 1000;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static LinearLayout bannerView;      // the card attached to the layout
    private static TextView bannerTitle;
    private static TextView bannerBody;
    private static ImageView bannerImage;
    private static boolean viewReady = false;
    private static boolean trackingDone = false; // one ad_view per session
    private static long lastFetchAt = 0;
    private static String currentUrl = "";
    private static String currentLink = "";
    private static NetState.Listener netListener;
    private static boolean loading = false;

    private BannerAd() {
    }

    /**
     * Attaches the banner into the given container (activity_main.xml places
     * it right below the Logs button). Safe to call on every onCreate.
     */
    public static void attach(final Activity activity, LinearLayout container) {
        if (activity == null || container == null) {
            return;
        }
        if (AccountManager.isPremium(activity)) {
            container.setVisibility(View.GONE);
            return;
        }
        detachViewOnly();

        float d = activity.getResources().getDisplayMetrics().density;
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackgroundResource(R.drawable.bg_dialog_rounded);
        card.setPadding((int) (10 * d), (int) (8 * d), (int) (10 * d), (int) (8 * d));
        card.setClickable(true);
        card.setFocusable(true);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.setMargins((int) (10 * d), 0, (int) (10 * d), (int) (2 * d));
        card.setLayoutParams(cardLp);
        card.setVisibility(View.GONE);

        bannerImage = new ImageView(activity);
        LinearLayout.LayoutParams imgLp = new LinearLayout.LayoutParams(
                (int) (46 * d), (int) (46 * d));
        imgLp.rightMargin = (int) (10 * d);
        bannerImage.setLayoutParams(imgLp);
        bannerImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        bannerImage.setVisibility(View.GONE);
        card.addView(bannerImage);

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView badge = new TextView(activity);
        badge.setText("AD");
        badge.setTextSize(9);
        badge.setTypeface(null, Typeface.BOLD);
        badge.setTextColor(AceColors.hex_ff6b7280);
        textCol.addView(badge);

        bannerTitle = new TextView(activity);
        bannerTitle.setTextSize(13);
        bannerTitle.setTypeface(null, Typeface.BOLD);
        bannerTitle.setTextColor(AceColors.hex_ff111827);
        bannerTitle.setMaxLines(1);
        textCol.addView(bannerTitle);

        bannerBody = new TextView(activity);
        bannerBody.setTextSize(11);
        bannerBody.setTextColor(AceColors.hex_ff6b7280);
        bannerBody.setMaxLines(1);
        textCol.addView(bannerBody);

        card.addView(textCol);

        TextView cta = new TextView(activity);
        cta.setText("Open");
        cta.setTextSize(12);
        cta.setTypeface(null, Typeface.BOLD);
        cta.setTextColor(AceColors.hex_ff1d4ed8);
        cta.setPadding((int) (8 * d), 0, 0, 0);
        card.addView(cta);

        card.setOnClickListener(v -> openCurrent(activity));

        container.addView(card);
        bannerView = card;
        viewReady = true;

        // Show whenever there is internet or a VPN — hide otherwise.
        // The previous banner listener is replaced, so re-attaching (new
        // activity instance) always keeps a fresh, live reference.
        if (netListener != null) {
            NetState.removeListener(netListener);
        }
        netListener = new NetState.Listener() {
            @Override
            public void onNetworkChanged(boolean online) {
                if (online) {
                    refresh(activity);
                } else {
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            hide();
                        }
                    });
                }
            }
        };
        NetState.listen(activity.getApplicationContext(), netListener);
        // Initial attempt — refresh() decides between online fetch and cache.
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                if (NetState.isOnline(activity.getApplicationContext())) {
                    refresh(activity);
                }
            }
        });
    }

    /** Removes the banner view (called before re-attaching on a new activity). */
    public static void detachViewOnly() {
        if (bannerView != null) {
            if (bannerView.getParent() instanceof ViewGroup) {
                ((ViewGroup) bannerView.getParent()).removeView(bannerView);
            }
            bannerView = null;
        }
        viewReady = false;
    }

    /** Fully detaches the banner and its network listener. */
    public static void detach(Activity activity) {
        detachViewOnly();
        if (netListener != null) {
            NetState.removeListener(netListener);
            netListener = null;
        }
    }

    private static void refresh(final Activity activity) {
        if (!viewReady || loading) {
            return;
        }
        long now = System.currentTimeMillis();
        if (lastFetchAt != 0 && now - lastFetchAt < REFRESH_INTERVAL_MS) {
            showFromCache(activity.getApplicationContext(), false);
            return;
        }
        loading = true;
        final Context app = activity.getApplicationContext();
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                JSONObject ad = fetchAd(app);
                lastFetchAt = System.currentTimeMillis();
                loading = false;
                final JSONObject finalAd = ad;
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (finalAd != null) {
                            render(app, finalAd, true);
                        } else {
                            showFromCache(app, true);
                        }
                    }
                });
            }
        });
    }

    // ---------------- UI ----------------

    private static void render(Context ctx, JSONObject o, boolean fresh) {
        if (!viewReady || o == null) {
            return;
        }
        try {
            String title = o.optString("title", "");
            String link = o.optString("url", "");
            if (title.isEmpty() || !link.startsWith("https://")) {
                hide();
                return;
            }
            currentUrl = title;
            currentLink = link;
            bannerTitle.setText(title);
            bannerBody.setText(o.optString("body", ""));
            bannerView.setVisibility(View.VISIBLE);

            String img = o.isNull("image_url") ? "" : o.optString("image_url", "");
            Bitmap bmp = null;
            if (img.startsWith("https://")) {
                File f = imageFile(ctx, img);
                if (f.exists() && f.length() > 0) {
                    bmp = BitmapFactory.decodeFile(f.getAbsolutePath());
                }
            }
            if (bmp != null) {
                bannerImage.setImageBitmap(bmp);
                bannerImage.setVisibility(View.VISIBLE);
            } else {
                bannerImage.setVisibility(View.GONE);
            }

            if (fresh && !trackingDone) {
                trackingDone = true;
                StatsReporter.trackAd("ad_view");
            }
        } catch (Throwable t) {
            hide();
        }
    }

    private static void showFromCache(Context ctx, boolean allowTrack) {
        JSONObject cached = loadCached(ctx);
        if (cached != null) {
            render(ctx, cached, allowTrack);
        } else if (NetState.isOnline(ctx)) {
            // nothing cached and we are online — the fetch is already running
        } else {
            hide();
        }
    }

    private static void hide() {
        if (bannerView != null) {
            bannerView.setVisibility(View.GONE);
        }
    }

    private static void openCurrent(Activity activity) {
        if (currentLink == null || currentLink.isEmpty()) {
            return;
        }
        StatsReporter.trackAd("ad_click");
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(currentLink)));
        } catch (Exception e) {
            Toast.makeText(activity, "Unable to open link", Toast.LENGTH_SHORT).show();
        }
    }

    // ---------------- network + cache ----------------

    private static File cacheDir(Context ctx) {
        File dir = new File(ctx.getFilesDir(), "ad_cache");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    private static File bannerFile(Context ctx) {
        return new File(cacheDir(ctx), "banner.json");
    }

    private static File imageFile(Context ctx, String imageUrl) {
        return new File(cacheDir(ctx), "img_" + Integer.toHexString(imageUrl.hashCode()) + ".img");
    }

    /** Fetches the newest active ad row; caches it for offline display. */
    private static JSONObject fetchAd(Context ctx) {
        HttpURLConnection c = null;
        try {
            String api = StatsReporter.SUPABASE_URL + "/rest/v1/ads"
                    + "?select=id,badge,title,body,cta,url,image_url,skip_seconds"
                    + "&placement=eq.banner&active=eq.true&order=sort_order.asc&limit=1";
            c = (HttpURLConnection) new URL(api).openConnection();
            c.setRequestMethod("GET");
            c.setConnectTimeout(3000);
            c.setReadTimeout(3000);
            c.setRequestProperty("apikey", StatsReporter.SUPABASE_KEY);
            if (StatsReporter.SUPABASE_KEY.startsWith("eyJ")) {
                c.setRequestProperty("Authorization", "Bearer " + StatsReporter.SUPABASE_KEY);
            }
            c.setRequestProperty("Accept", "application/json");
            if (c.getResponseCode() != 200) {
                return null;
            }

            org.json.JSONArray arr = new org.json.JSONArray(readAll(c.getInputStream(), 20000));
            if (arr.length() == 0) {
                return null;
            }
            JSONObject o = arr.getJSONObject(0);
            if (o.optString("title", "").isEmpty()
                    || !o.optString("url", "").startsWith("https://")) {
                return null;
            }

            // download + cache the image so the banner also works offline
            String img = o.isNull("image_url") ? "" : o.optString("image_url", "");
            if (img.startsWith("https://")) {
                Bitmap bmp = loadImage(ctx, img);
                if (bmp != null) {
                    bmp.recycle();
                }
            }

            FileOutputStream out = new FileOutputStream(bannerFile(ctx));
            try {
                out.write(o.toString().getBytes("UTF-8"));
            } finally {
                out.close();
            }
            return o;
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) {
                c.disconnect();
            }
        }
    }

    private static JSONObject loadCached(Context ctx) {
        try {
            File f = bannerFile(ctx);
            if (!f.exists() || f.length() == 0 || f.length() > 20000) {
                return null;
            }
            FileInputStream in = new FileInputStream(f);
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) != -1) {
                buf.write(b, 0, n);
            }
            in.close();
            JSONObject o = new JSONObject(buf.toString("UTF-8"));
            if (o.optString("title", "").isEmpty()
                    || !o.optString("url", "").startsWith("https://")) {
                return null;
            }
            return o;
        } catch (Throwable t) {
            return null;
        }
    }

    private static Bitmap loadImage(Context ctx, String imageUrl) {
        File dir = cacheDir(ctx);
        File f = imageFile(ctx, imageUrl);
        if (!f.exists() || f.length() == 0) {
            File[] old = dir.listFiles();
            if (old != null) {
                for (File o : old) {
                    if (o.getName().startsWith("img_")) {
                        o.delete();
                    }
                }
            }
            File tmp = new File(dir, f.getName() + ".tmp");
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(imageUrl).openConnection();
                c.setConnectTimeout(5000);
                c.setReadTimeout(5000);
                if (c.getResponseCode() != 200) {
                    return null;
                }
                InputStream in = c.getInputStream();
                FileOutputStream out = new FileOutputStream(tmp);
                try {
                    byte[] buf = new byte[8192];
                    int total = 0, n;
                    while ((n = in.read(buf)) != -1) {
                        total += n;
                        if (total > MAX_IMAGE_BYTES) {
                            tmp.delete();
                            return null;
                        }
                        out.write(buf, 0, n);
                    }
                } finally {
                    out.close();
                    in.close();
                }
                if (!tmp.renameTo(f)) {
                    tmp.delete();
                    return null;
                }
            } catch (Throwable t) {
                tmp.delete();
                return null;
            } finally {
                if (c != null) {
                    c.disconnect();
                }
            }
        }

        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        int sample = 1;
        while (o.outWidth / (sample * 2) >= 720) {
            sample *= 2;
        }
        o.inJustDecodeBounds = false;
        o.inSampleSize = sample;
        Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        if (b == null) {
            f.delete();
        }
        return b;
    }

    private static String readAll(InputStream in, int max) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
            if (out.size() > max) {
                throw new Exception("response too large");
            }
        }
        in.close();
        return out.toString("UTF-8");
    }
}
