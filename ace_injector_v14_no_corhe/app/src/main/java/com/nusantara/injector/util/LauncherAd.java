package com.nusantara.injector.util;

import com.nusantara.injector.account.AccountManager;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.LayoutInflater;
import android.view.View;
import android.media.MediaPlayer;
import android.widget.VideoView;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import vpn.aceinjector.by.toxicdeemodder.R;

/**
 * Ad loaded from the Supabase "ads" table. Shown when the app opens and when the
 * VPN connects. If anything fails (offline, no active ad, image won't load),
 * the last seen ad is loaded from the offline cache instead, so the ad still
 * shows without internet. The cache refreshes whenever the online ad changes.
 */
public final class LauncherAd {

    private static final boolean ENABLED = true;                       // master switch
    private static final boolean SHOW_ON_LAUNCH = true;
    private static final boolean SHOW_ON_CONNECT = true;
    private static final long CONNECT_COOLDOWN_MS = 10 * 60 * 1000;    // 0 = every connect
    private static final long LAUNCH_MAX_WAIT_MS = 8000;
    private static final long CONNECT_MAX_WAIT_MS = 15000;
    private static final int MAX_IMAGE_BYTES = 2 * 1024 * 1024;

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();

    private static boolean shownThisLaunch = false;
    private static boolean shownForThisConnection = false;
    private static long lastConnectAdAt = 0;
    private static boolean busy = false;     // true while an ad is loading or on screen

    private static final class Ad {
        String badge, title, body, cta, url, videoUrl;
        int skipSeconds;
        Bitmap image;    // null when the ad has no image
        String imageUrl; // original https URL of the image (for the cache)
        long id;         // Supabase row id (cache identity)
    }

    private LauncherAd() {}

    // ---------------- offline cache ----------------

    private static File cacheDir(Context ctx) {
        File dir = new File(ctx.getFilesDir(), "ad_cache");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    /** Persists the ad (JSON meta + image file) so it can be shown offline. */
    private static void cacheAd(Context ctx, Ad ad) {
        try {
            File dir = cacheDir(ctx);
            JSONObject o = new JSONObject();
            o.put("id", ad.id);
            o.put("badge", ad.badge == null ? "" : ad.badge);
            o.put("title", ad.title == null ? "" : ad.title);
            o.put("body", ad.body == null ? "" : ad.body);
            o.put("cta", ad.cta == null ? "" : ad.cta);
            o.put("url", ad.url == null ? "" : ad.url);
            o.put("video_url", ad.videoUrl == null ? "" : ad.videoUrl);
            o.put("skip_seconds", ad.skipSeconds);
            o.put("image_url", ad.imageUrl == null ? "" : ad.imageUrl);
            FileOutputStream out = new FileOutputStream(new File(dir, "meta.json"));
            try {
                out.write(o.toString().getBytes("UTF-8"));
            } finally {
                out.close();
            }
        } catch (Throwable ignored) {
            // cache must never break the ad flow
        }
    }

    /** Restores the last shown ad from disk. Returns null when nothing is cached. */
    private static Ad loadCachedAd(Context ctx) {
        try {
            File meta = new File(cacheDir(ctx), "meta.json");
            if (!meta.exists() || meta.length() == 0 || meta.length() > 20000) {
                return null;
            }
            FileInputStream in = new FileInputStream(meta);
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) != -1) buf.write(b, 0, n);
            in.close();

            JSONObject o = new JSONObject(buf.toString("UTF-8"));
            Ad ad = new Ad();
            ad.id = o.optLong("id", 0);
            ad.badge = o.optString("badge", "SPONSORED");
            ad.title = o.optString("title", "");
            ad.body = o.optString("body", "");
            ad.cta = o.optString("cta", "Learn more");
            ad.url = o.optString("url", "");
            ad.videoUrl = o.optString("video_url", "");
            // keep the skip window from the cached copy so the countdown behaves
            ad.imageUrl = o.optString("image_url", "");
            ad.videoUrl = o.optString("video_url", "");
            if (ad.title.length() == 0 || !ad.url.startsWith("https://")) {
                return null;
            }
            if (ad.imageUrl.length() > 0) {
                File img = imageFile(ctx, ad.imageUrl);
                if (img.exists() && img.length() > 0) {
                    ad.image = BitmapFactory.decodeFile(img.getAbsolutePath());
                }
            }
            return ad;
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------------- entry points ----------------

    /** Call at the end of MainActivity.onCreate(). onClosed runs when the ad closes, or at once if no ad shows. */
    public static void showOnLaunch(final Activity activity, final Runnable onClosed) {
        if (activity != null && AccountManager.isPremium(activity)) {
            if (onClosed != null) onClosed.run();
            return;
        }
        if (!ENABLED || !SHOW_ON_LAUNCH || shownThisLaunch || busy
                || activity == null || activity.isFinishing()) {
            if (onClosed != null) onClosed.run();
            return;
        }
        shownThisLaunch = true;
        request(activity, onClosed, false);
    }

    /** Call when the VPN connects. Shows at most one ad per connection. */
    public static void showOnConnect(final Activity activity) {
        if (activity != null && AccountManager.isPremium(activity)) return;
        if (!ENABLED || !SHOW_ON_CONNECT || shownForThisConnection || busy
                || activity == null || activity.isFinishing()) {
            return;
        }
        if (lastConnectAdAt != 0
                && SystemClock.elapsedRealtime() - lastConnectAdAt < CONNECT_COOLDOWN_MS) {
            return;
        }
        shownForThisConnection = true;
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                if (busy || activity.isFinishing() || activity.isDestroyed()) return;
                request(activity, null, true);
            }
        }, 1500);    // give the tunnel a moment to carry traffic
    }

    /** Call when the VPN stops, so the next connection can show an ad again. */
    public static void resetForNextConnection() {
        shownForThisConnection = false;
    }

    // ---------------- loading ----------------

    private static void request(final Activity activity, final Runnable onClosed,
                                final boolean isConnect) {
        busy = true;
        final long started = SystemClock.elapsedRealtime();
        final long maxWait = isConnect ? CONNECT_MAX_WAIT_MS : LAUNCH_MAX_WAIT_MS;
        final Handler main = new Handler(Looper.getMainLooper());
        final Context appCtx = activity.getApplicationContext();

        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                Ad found = fetchAd(appCtx);
                if (found == null) {
                    // offline / no active ad → fall back to the offline copy
                    found = loadCachedAd(appCtx);
                }
                if (found == null && isConnect) {
                    try {
                        Thread.sleep(2500);       // the tunnel may need a moment
                    } catch (InterruptedException ignored) {
                    }
                    found = fetchAd(appCtx);
                    if (found == null) {
                        found = loadCachedAd(appCtx);
                    }
                }
                final Ad ad = found;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        boolean usable = ad != null
                                && !activity.isFinishing()
                                && !activity.isDestroyed()
                                && SystemClock.elapsedRealtime() - started < maxWait;
                        if (!usable) {
                            busy = false;
                            if (onClosed != null) onClosed.run();
                            return;
                        }
                        display(activity, ad, onClosed, isConnect);
                    }
                });
            }
        });
    }

    // ---------------- UI ----------------

    private static void display(final Activity activity, final Ad ad,
                                final Runnable onClosed, final boolean isConnect) {
        final Dialog dialog = new Dialog(activity, R.style.AppAlertDialog);
        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_launcher_ad, null);
        dialog.setContentView(view);
        dialog.setCancelable(false);               // unlocked when the countdown ends
        dialog.setCanceledOnTouchOutside(false);

        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        ImageView image = (ImageView) view.findViewById(R.id.ad_image);
        if (ad.image != null) {
            image.setImageBitmap(ad.image);
        } else {
            image.setVisibility(View.GONE);
        }
        TextView badgeView = (TextView) view.findViewById(R.id.ad_badge);
        TextView titleView = (TextView) view.findViewById(R.id.ad_title);
        TextView bodyView = (TextView) view.findViewById(R.id.ad_body);
        badgeView.setText(ad.badge == null || ad.badge.isEmpty() ? "SPONSORED" : ad.badge);
        titleView.setText(ad.title);
        bodyView.setText(ad.body);
        titleView.setVisibility(ad.title == null || ad.title.isEmpty() ? View.GONE : View.VISIBLE);
        bodyView.setVisibility(ad.body == null || ad.body.isEmpty() ? View.GONE : View.VISIBLE);

        final VideoView video = (VideoView) view.findViewById(R.id.ad_video);
        if (video != null) {
            if (ad.videoUrl != null && ad.videoUrl.startsWith("http")) {
                image.setVisibility(View.GONE);
                video.setVisibility(View.VISIBLE);
                video.setVideoURI(Uri.parse(ad.videoUrl));
                video.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                    @Override
                    public void onPrepared(MediaPlayer mp) {
                        mp.setVolume(0f, 0f);
                        mp.setLooping(true);
                        video.start();
                    }
                });
            } else {
                video.setVisibility(View.GONE);
            }
        }
        TextView cta = (TextView) view.findViewById(R.id.ad_cta);
        cta.setText(ad.cta);
        final TextView close = (TextView) view.findViewById(R.id.ad_close);

        final Handler handler = new Handler(Looper.getMainLooper());
        final int[] left = {ad.skipSeconds};
        if (left[0] > 0) {
            close.setText("Skip in " + left[0]);
        } else {
            close.setText("\u2715");
            dialog.setCancelable(true);
        }

        final Runnable tick = new Runnable() {
            @Override
            public void run() {
                left[0]--;
                if (left[0] > 0) {
                    close.setText("Skip in " + left[0]);
                    handler.postDelayed(this, 1000);
                } else {
                    close.setText("\u2715");
                    dialog.setCancelable(true);   // back button works now
                }
            }
        };

        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (left[0] <= 0) {
                    StatsReporter.trackAd("ad_close");
                    dialog.dismiss();
                }
            }
        });

        final String link = ad.url;
        cta.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                StatsReporter.trackAd("ad_click");
                try {
                    activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)));
                } catch (Exception e) {
                    Toast.makeText(activity, "Unable to open link", Toast.LENGTH_SHORT).show();
                }
                dialog.dismiss();
            }
        });

        dialog.setOnCancelListener(new DialogInterface.OnCancelListener() {
            @Override
            public void onCancel(DialogInterface d) {
                StatsReporter.trackAd("ad_close");   // closed with the back button
            }
        });

        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                handler.removeCallbacks(tick);
                busy = false;
                if (onClosed != null) onClosed.run();
            }
        });

        try {
            dialog.show();
        } catch (Exception e) {
            busy = false;
            if (onClosed != null) onClosed.run();
            return;
        }
        StatsReporter.trackAd("ad_view");
        if (isConnect) lastConnectAdAt = SystemClock.elapsedRealtime();
        if (left[0] > 0) handler.postDelayed(tick, 1000);
    }

    // ---------------- network ----------------

    /** Runs on a background thread. Returns null when there's nothing to show. */
    private static Ad fetchAd(Context ctx) {
        HttpURLConnection c = null;
        try {
            String api = StatsReporter.SUPABASE_URL + "/rest/v1/ads"
                    + "?select=id,badge,title,body,cta,url,image_url,video_url,skip_seconds"
                    + "&placement=eq.launcher&active=eq.true&order=sort_order.asc&limit=1";
            c = open(api, true);
            c.setRequestMethod("GET");
            c.setConnectTimeout(3000);
            c.setReadTimeout(3000);
            if (c.getResponseCode() != 200) return null;

            JSONArray arr = new JSONArray(readAll(c.getInputStream(), 20000));
            if (arr.length() == 0) return null;
            JSONObject o = arr.getJSONObject(0);

            Ad ad = new Ad();
            ad.id = o.optLong("id", 0);
            ad.badge = o.optString("badge", "SPONSORED");
            ad.title = o.optString("title", "");
            ad.body = o.optString("body", "");
            ad.cta = o.optString("cta", "Learn more");
            ad.url = o.optString("url", "");
            ad.videoUrl = o.optString("video_url", "");
            ad.skipSeconds = Math.max(0, Math.min(30, o.optInt("skip_seconds", 10)));

            // Only https links are ever opened
            if (ad.title.length() == 0 || !ad.url.startsWith("https://")) return null;

            String img = o.isNull("image_url") ? "" : o.optString("image_url", "");
            if (img.length() > 0) {
                if (!img.startsWith("https://")) return null;
                ad.imageUrl = img;
                ad.image = loadImage(ctx, img);
                if (ad.image == null) return null;   // image failed, so no ad this time
            }
            cacheAd(ctx, ad);   // remember for offline / later reuse
            return ad;
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static File imageFile(Context ctx, String imageUrl) {
        return new File(cacheDir(ctx), "img_" + Integer.toHexString(imageUrl.hashCode()) + ".img");
    }

    private static Bitmap loadImage(Context ctx, String imageUrl) throws IOException {
        File dir = cacheDir(ctx);
        File f = imageFile(ctx, imageUrl);

        if (!f.exists() || f.length() == 0) {
            File[] old = dir.listFiles();            // remove images of earlier ads
            if (old != null) {
                for (File o : old) {
                    if (o.getName().startsWith("img_")) o.delete();
                }
            }

            File tmp = new File(dir, f.getName() + ".tmp");
            HttpURLConnection c = null;
            try {
                c = open(imageUrl, false);           // never sends the Supabase key
                c.setConnectTimeout(5000);
                c.setReadTimeout(5000);
                if (c.getResponseCode() != 200) return null;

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
            } finally {
                if (c != null) c.disconnect();
            }
        }

        // Decode smaller if the image is huge, to save memory
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        int sample = 1;
        while (o.outWidth / (sample * 2) >= 1080) sample *= 2;
        o.inJustDecodeBounds = false;
        o.inSampleSize = sample;
        Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        if (b == null) f.delete();
        return b;
    }

    private static HttpURLConnection open(String url, boolean supabase) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestProperty("User-Agent", "ACE-Injector");
        if (supabase) {
            c.setRequestProperty("apikey", StatsReporter.SUPABASE_KEY);
            if (StatsReporter.SUPABASE_KEY.startsWith("eyJ")) {
                c.setRequestProperty("Authorization", "Bearer " + StatsReporter.SUPABASE_KEY);
            }
            c.setRequestProperty("Accept", "application/json");
        }
        return c;
    }

    private static String readAll(InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
            if (out.size() > max) throw new IOException("response too large");
        }
        in.close();
        return out.toString("UTF-8");
    }
}
