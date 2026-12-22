package com.nusantara.injector.util;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Fires scheduled connects/disconnects (Premium schedules) and re-arms. */
public class ScheduleReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        try {
            ScheduleManager.fire(context,
                    ScheduleManager.ACTION_CONNECT.equals(intent.getAction()));
        } catch (Throwable ignored) {
            // never crash from an alarm; the next occurrence re-arms anyway
        }
    }
}
