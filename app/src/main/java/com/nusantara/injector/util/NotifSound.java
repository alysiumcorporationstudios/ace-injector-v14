package com.nusantara.injector.util;

import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;

import androidx.appcompat.app.AlertDialog;
import androidx.preference.PreferenceManager;

import com.nusantara.injector.account.AccountManager;
import com.nusantara.injector.account.PremiumPaywall;

import vpn.aceinjector.pro.by.toxicdeemodder.R;

/** Notification sounds: 3 bundled tones; everyone hears #0, premium can pick. */
public final class NotifSound {
    private NotifSound() {}

    public static final String KEY = "notif_sound_index";
    public static final String[] NAMES = {"Chime", "Ping", "Drop"};
    private static final int[] RAW = {R.raw.ace_notify_chime, R.raw.ace_notify_ping,
            R.raw.ace_notify_drop};
    private static MediaPlayer player;

    public static int selected(Context c) {
        try {
            if (!AccountManager.isPremium(c)) return 0;
            int i = PreferenceManager.getDefaultSharedPreferences(c).getInt(KEY, 0);
            return i < 0 || i >= RAW.length ? 0 : i;
        } catch (Throwable t) {
            return 0;
        }
    }

    public static Uri uri(Context c, int idx) {
        return Uri.parse("android.resource://" + c.getPackageName() + "/" + RAW[idx]);
    }

    public static Uri currentUri(Context c) {
        return uri(c, selected(c));
    }

    /**
     * Channel sounds are fixed once a channel exists, so each sound has its own
     * channel id (base + "_s" + index). Returns the id to notify on.
     */
    public static String ensureChannel(Context c, NotificationManager m, String base,
                                       String label, int importance, String desc) {
        int idx = selected(c);
        String id = base + "_s" + idx;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && m != null) {
            NotificationChannel ch = new NotificationChannel(id, label, importance);
            ch.setDescription(desc);
            ch.setSound(uri(c, idx), new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            m.createNotificationChannel(ch);
        }
        return id;
    }

    /** One-shot sound (used for "connected", which is a silent ongoing notification). */
    public static void play(Context c) {
        preview(c, selected(c));
    }

    public static synchronized void preview(Context c, int idx) {
        try {
            if (player != null) {
                try { player.release(); } catch (Throwable ignored) { }
                player = null;
            }
            MediaPlayer mp = MediaPlayer.create(c.getApplicationContext(), RAW[idx],
                    new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                    android.media.AudioManager.AUDIO_SESSION_ID_GENERATE);
            if (mp == null) return;
            mp.setOnCompletionListener(p -> {
                try { p.release(); } catch (Throwable ignored) { }
            });
            player = mp;
            mp.start();
        } catch (Throwable ignored) {
        }
    }

    /** Premium picker with a preview on every tap. */
    public static void showPicker(final Activity a) {
        if (!AccountManager.isPremium(a)) {
            PremiumPaywall.show(a, "Notification sounds", null);
            return;
        }
        final SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(a);
        final int[] choice = {selected(a)};
        new AlertDialog.Builder(a)
                .setTitle("Notification sound")
                .setSingleChoiceItems(NAMES, choice[0], (d, which) -> {
                    choice[0] = which;
                    preview(a, which);
                })
                .setPositiveButton("Save", (d, w) ->
                        sp.edit().putInt(KEY, choice[0]).apply())
                .setNegativeButton("Cancel", null)
                .show();
    }
}
