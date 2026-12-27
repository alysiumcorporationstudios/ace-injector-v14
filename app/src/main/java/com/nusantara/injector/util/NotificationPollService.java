package com.nusantara.injector.util;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;


/** Periodic 15 minute poll: new server rows -> notifications, and the
 *  notifications inbox background check (max 3 system notifications per run). */
public class NotificationPollService extends JobService {

    private static final int JOB_ID = 4817;

    @Override
    public boolean onStartJob(final JobParameters params) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    // Battery saver promises "no notification polling": honour it for
                    // the account/inbox check too, not just the promo notifications.
                    if (androidx.preference.PreferenceManager
                            .getDefaultSharedPreferences(getApplicationContext())
                            .getBoolean("battery_saver", false)) {
                        jobFinished(params, false);
                        return;
                    }
                } catch (Throwable ignored) {
                }
                try {
                    LiveNotifications.poll(getApplicationContext());
                } catch (Throwable ignored) {
                }
                boolean retry = false;
                try {
                    checkNewBlocking(getApplicationContext());
                } catch (Throwable t) {
                    retry = true; // offline or killed: ask the system to run us again
                } finally {
                    jobFinished(params, retry);
                }
            }
        }, "notify-poll").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }

    private static final Object CHECK_LOCK = new Object();

    /** Fire-and-forget wrapper (used while the app is open). */
    public static void checkNew(final Context context) {
        if (context == null) return;
        new Thread(() -> {
            try {
                checkNewBlocking(context);
            } catch (Throwable ignored) {
            }
        }, "notif-check").start();
    }

    /**
     * Background notifications check, BLOCKING (the job must stay alive until
     * the network call and the notifications are done): query rows after the
     * last notified id, post one system notification per item (max 3,
     * otherwise one summary) and save the cursor. Throws when the network
     * fails so the job can retry. Safe to call from the job and from the
     * in-app poller at the same time: the lock plus the saved cursor make
     * sure nothing is shown twice.
     */
    public static void checkNewBlocking(final Context context) throws Exception {
        if (context == null || !LiveNotifications.enabled(context)) return;
        synchronized (CHECK_LOCK) {
            long cursor = NotificationsRepo.lastNotifiedId(context);
            java.util.List<NotificationsRepo.Item> items = NotificationsRepo.fetch(context);
            if (items.isEmpty()) return;

            // Cursor never initialised (first run happened offline): start from
            // the newest row instead of flooding the user with old messages.
            if (cursor == 0 && !NotificationsRepo.cursorReady(context)) {
                NotificationsRepo.setLastNotifiedId(context, items.get(0).id);
                return;
            }

            java.util.List<NotificationsRepo.Item> fresh = new java.util.ArrayList<>();
            for (NotificationsRepo.Item item : items) {
                if (item.id > cursor) fresh.add(item);
            }
            if (fresh.isEmpty()) return;
            java.util.Collections.reverse(fresh); // oldest first
            int posted = 0;
            for (NotificationsRepo.Item item : fresh) {
                if (posted >= 3) break;
                if (!NotificationsRepo.channelOn(context, item.type)) continue;
                String channel = channelFor(item.type);
                boolean shown = LiveNotifications.postTo(context, channel,
                        item.title.isEmpty() ? "ACE Injector" : item.title,
                        item.body, item.url,
                        vpn.aceinjector.pro.by.toxicdeemodder.MainActivity.class);
                if (shown) posted++;
            }
            if (fresh.size() > 3 && posted > 0) {
                int extra = fresh.size() - posted;
                LiveNotifications.postTo(context, LiveNotifications.CHANNEL_UPDATES,
                        extra + (extra == 1 ? " new notification" : " new notifications"),
                        "Open the app to read everything.", null,
                        vpn.aceinjector.pro.by.toxicdeemodder.MainActivity.class);
            }
            NotificationsRepo.setLastNotifiedId(context,
                    fresh.get(fresh.size() - 1).id);

            boolean sawCommunityInNotifications = false;
            for (NotificationsRepo.Item item : items) {
                if ("community".equalsIgnoreCase(item.type)) {
                    sawCommunityInNotifications = true;
                    break;
                }
            }
            if (!sawCommunityInNotifications) {
                try {
                    checkNewCommunityPostsBlocking(context);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /**
     * Fallback poller for new community posts when the Supabase trigger
     * (`public.feedback` -> `public.notifications`) has not been installed yet.
     */
    private static void checkNewCommunityPostsBlocking(final Context context) throws Exception {
        if (!NotificationsRepo.channelOn(context, "community")) return;
        org.json.JSONObject body = new org.json.JSONObject();
        body.put("p_limit", 10);
        body.put("p_before_id", org.json.JSONObject.NULL);
        body.put("p_category", org.json.JSONObject.NULL);
        Object res = AceApi.rpc("get_feedback_feed", body, context);
        if (!(res instanceof org.json.JSONArray)) return;
        org.json.JSONArray arr = (org.json.JSONArray) res;
        if (arr.length() == 0) return;

        long cursor = NotificationsRepo.lastNotifiedCommunityId(context);
        long newest = 0;
        java.util.List<org.json.JSONObject> fresh = new java.util.ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            org.json.JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            long id = o.optLong("id", 0);
            if (id > newest) newest = id;
            if (id > cursor && !o.optBoolean("is_mine", false)) {
                fresh.add(o);
            }
        }
        if (cursor == 0 && !NotificationsRepo.communityCursorReady(context)) {
            NotificationsRepo.setLastNotifiedCommunityId(context, newest);
            return;
        }
        if (fresh.isEmpty()) return;
        java.util.Collections.reverse(fresh);
        int posted = 0;
        for (org.json.JSONObject post : fresh) {
            if (posted >= 3) break;
            String author = post.optString("username", "Member").trim();
            if (author.isEmpty()) author = "Member";
            String category = post.optString("category", "post").trim();
            String msg = post.optString("body", "").trim();
            if (msg.length() > 140) msg = msg.substring(0, 137) + "...";
            boolean shown = LiveNotifications.postTo(
                    context,
                    LiveNotifications.CHANNEL_COMMUNITY,
                    "New community " + category + " by " + author,
                    msg.isEmpty() ? "Tap to view in Community." : msg,
                    "aceinjector://community?post_id=" + post.optLong("id", 0),
                    vpn.aceinjector.pro.by.toxicdeemodder.MainActivity.class
            );
            if (shown) posted++;
        }
        NotificationsRepo.setLastNotifiedCommunityId(context, newest);
    }

    public static String channelFor(String type) {
        if (type == null) return LiveNotifications.CHANNEL_UPDATES;
        switch (type) {
            case "account":
                return LiveNotifications.CHANNEL_ACCOUNT;
            case "promo":
                return LiveNotifications.CHANNEL_OFFERS;
            case "server":
            case "alert":
                return LiveNotifications.CHANNEL_SERVERS;
            case "community":
                return LiveNotifications.CHANNEL_COMMUNITY;
            default:
                return LiveNotifications.CHANNEL_UPDATES;
        }
    }

    public static void cancel(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return;
        JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (scheduler != null) {
            try { scheduler.cancel(JOB_ID); } catch (Throwable ignored) { }
        }
    }
    public static void schedule(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return;
        }
        JobScheduler scheduler =
                (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (scheduler == null) {
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                    && scheduler.getPendingJob(JOB_ID) != null) {
                return; // already scheduled; re-scheduling would restart the timer
            }
        } catch (Throwable ignored) {
        }
        JobInfo job = new JobInfo.Builder(JOB_ID,
                new ComponentName(context, NotificationPollService.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(15 * 60 * 1000L)
                .setPersisted(true)
                .build();
        try {
            scheduler.schedule(job);
        } catch (Throwable ignored) {
        }
    }
}
