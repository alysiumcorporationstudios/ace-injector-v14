package com.nusantara.injector.util;

import android.app.Activity;
import androidx.appcompat.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

import vpn.aceinjector.by.toxicdeemodder.R;

public final class UpdateCard {

    private static final String VERSION_URL =
            "https://raw.githubusercontent.com/alysiumcorporationstudios/ACE-versions/main/version.json";

    private UpdateCard() {
    }

    public static void checkAndShow(final Activity activity) {

        if (activity == null || activity.isFinishing()) return;

        Toast.makeText(activity, "Checking for updates...",
                Toast.LENGTH_SHORT).show();

        final Handler main = new Handler(Looper.getMainLooper());

        new Thread(new Runnable() {
            @Override
            public void run() {

                try {

                    String body = download(VERSION_URL);
                    final JSONObject json = new JSONObject(body);

                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!activity.isFinishing()) {
                                handle(activity, json);
                            }
                        }
                    });

                } catch (final Throwable t) {

                    main.post(new Runnable() {
                        @Override
                        public void run() {

                            if (!activity.isFinishing()) {
                                Toast.makeText(activity,
                                        "Couldn't check for updates (no internet?)",
                                        Toast.LENGTH_LONG).show();
                            }
                        }
                    });
                }
            }
        }, "UpdateCheck").start();
    }

    private static void handle(Activity activity, JSONObject json) {

        if (activity == null || activity.isFinishing()) return;

        try {

            int latestCode = json.optInt("versionCode", 0);
            String latestName = json.optString("versionName", "");
            String message = json.optString("updateMessage", "");
            String apkUrl = json.optString("apkUrl", "");
            boolean force = json.optBoolean("forceUpdate", false);

            int current = 0;

            try {
                PackageInfo pi = activity.getPackageManager()
                        .getPackageInfo(activity.getPackageName(), 0);

                if (android.os.Build.VERSION.SDK_INT >= 28) {
                    current = (int) pi.getLongVersionCode();
                } else {
                    current = pi.versionCode;
                }

            } catch (Throwable ignored) {
            }

            if (latestCode <= current) {

                show(activity,
                        "You're up to date",
                        "ACE Injector " + versionName(activity)
                                + " is the latest version.",
                        null,
                        false,
                        true);

                return;
            }

            show(activity,
                    "ACE Injector " + latestName + " is available",
                    message == null || message.trim().isEmpty()
                            ? "Bug fixes and tunnel improvements."
                            : message,
                    apkUrl,
                    force,
                    false);

        } catch (Throwable t) {

            Toast.makeText(activity,
                    "Update info is invalid",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private static String versionName(Activity a) {

        try {
            return a.getPackageManager()
                    .getPackageInfo(a.getPackageName(), 0).versionName;

        } catch (Throwable t) {
            return "";
        }
    }

    public static void show(final Activity activity,
                            String title,
                            String body,
                            final String apkUrl,
                            boolean force,
                            boolean upToDate) {

        if (activity == null || activity.isFinishing()) return;

        final float d = activity.getResources()
                .getDisplayMetrics().density;

        final int pad = (int) (20 * d);

        final Context ctx = activity;

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(
                ctx.getResources().getColor(R.color.surface));

        // Gradient header

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.VERTICAL);

        header.setPadding(
                pad,
                (int) (18 * d),
                pad,
                (int) (18 * d));

        GradientDrawable grad = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{
                        ctx.getResources().getColor(R.color.colorPrimary),
                        ctx.getResources().getColor(R.color.colorSecondary)
                });

        header.setBackground(grad);

        // Status badge

        TextView badge = new TextView(ctx);

        badge.setText(upToDate
                ? "  UP TO DATE  "
                : "  UPDATE AVAILABLE  ");

        badge.setTextSize(10);
        badge.setTextColor(Color.WHITE);
        badge.setTypeface(null, Typeface.BOLD);

        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(50 * d);
        pill.setColor(AceColors.hex_4422ffff);

        badge.setBackground(pill);

        header.addView(badge);

        // Title

        TextView tvTitle = new TextView(ctx);

        tvTitle.setText(title);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(19);
        tvTitle.setTypeface(null, Typeface.BOLD);

        tvTitle.setPadding(0, (int) (10 * d), 0, 0);

        header.addView(tvTitle);

        root.addView(header);

        // Body

        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);

        content.setPadding(
                pad,
                (int) (16 * d),
                pad,
                (int) (8 * d));

        TextView tvBody = new TextView(ctx);

        tvBody.setText(body);
        tvBody.setTextColor(
                ctx.getResources().getColor(R.color.on_surface));

        tvBody.setTextSize(14);
        tvBody.setLineSpacing(4 * d, 1f);

        content.addView(tvBody);

        if (!upToDate) {

            TextView installed = new TextView(ctx);

            installed.setText(
                    "Installed build: " + versionName(activity));

            installed.setTextColor(
                    ctx.getResources().getColor(R.color.on_surface_muted));

            installed.setTextSize(11);

            installed.setPadding(
                    0,
                    (int) (10 * d),
                    0,
                    0);

            content.addView(installed);
        }

        root.addView(content);

        // Divider

        View divider = new View(ctx);

        divider.setBackgroundColor(
                ctx.getResources().getColor(R.color.card_stroke));

        divider.setLayoutParams(
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        Math.max(1, (int) d)));

        root.addView(divider);

        // Buttons

        LinearLayout buttons = new LinearLayout(ctx);

        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_VERTICAL);

        buttons.setPadding(
                pad,
                (int) (12 * d),
                pad,
                (int) (12 * d));

        final AlertDialog[] ref = new AlertDialog[1];

        if (!upToDate && apkUrl != null && !apkUrl.isEmpty()) {

            if (!force) {

                buttons.addView(
                        makeButton(ctx, "Later", false,
                                new View.OnClickListener() {
                                    @Override
                                    public void onClick(View v) {
                                        if (ref[0] != null) {
                                            ref[0].dismiss();
                                        }
                                    }
                                }),
                        new LinearLayout.LayoutParams(
                                0,
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                                1f));
            }

            buttons.addView(
                    makeButton(ctx, "Update now", true,
                            new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {

                                    try {

                                        Intent i = new Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse(apkUrl));

                                        i.setFlags(
                                                Intent.FLAG_ACTIVITY_NEW_TASK);

                                        activity.startActivity(i);

                                    } catch (Exception e) {

                                        Toast.makeText(activity,
                                                "Couldn't open the download link",
                                                Toast.LENGTH_LONG).show();
                                    }

                                    if (ref[0] != null) {
                                        ref[0].dismiss();
                                    }
                                }
                            }),
                    new LinearLayout.LayoutParams(
                            0,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            1f));

        } else {

            buttons.addView(
                    makeButton(ctx, "Close", true,
                            new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    if (ref[0] != null) {
                                        ref[0].dismiss();
                                    }
                                }
                            }),
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        root.addView(buttons);

        ref[0] = new AlertDialog.Builder(ctx)
                .setView(root)
                .create();

        ref[0].setCancelable(!force);
        ref[0].show();
    }

    private static TextView makeButton(
            final Context ctx,
            String text,
            boolean primary,
            View.OnClickListener click) {

        float d = ctx.getResources()
                .getDisplayMetrics().density;

        TextView v = new TextView(ctx);

        v.setText(text);
        v.setGravity(Gravity.CENTER);
        v.setTextSize(14);
        v.setTypeface(null, Typeface.BOLD);

        v.setPadding(
                0,
                (int) (12 * d),
                0,
                (int) (12 * d));

        GradientDrawable bg = new GradientDrawable();

        bg.setCornerRadius(12 * d);

        if (primary) {

            bg.setColor(
                    ctx.getResources().getColor(R.color.colorPrimary));

            v.setTextColor(Color.WHITE);

        } else {

            bg.setColor(
                    ctx.getResources().getColor(R.color.surface_alt));

            v.setTextColor(
                    ctx.getResources().getColor(R.color.on_surface_muted));
        }

        v.setBackground(bg);

        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f);

        lp.setMargins(
                (int) (4 * d),
                0,
                (int) (4 * d),
                0);

        v.setLayoutParams(lp);
        v.setOnClickListener(click);

        return v;
    }

    private static String download(String url) throws Exception {

        HttpURLConnection c =
                (HttpURLConnection) new URL(url).openConnection();

        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestMethod("GET");

        try {

            InputStream in = c.getInputStream();

            try {

                ByteArrayOutputStream out =
                        new ByteArrayOutputStream();

                byte[] buf = new byte[4096];

                int n;

                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }

                return out.toString("UTF-8");

            } finally {
                in.close();
            }

        } finally {
            c.disconnect();
        }
    }
}
