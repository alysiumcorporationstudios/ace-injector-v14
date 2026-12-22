package com.nusantara.injector.util;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

/** Opens http(s) links from chat bubbles without crashing on odd URIs. */
public final class LinkOpener {

    private LinkOpener() {
    }

    public static void open(Context context, String url) {
        if (context == null || url == null) {
            return;
        }
        String target = url.trim();
        if (!target.startsWith("http://") && !target.startsWith("https://")) {
            target = "https://" + target;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(target));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Throwable error) {
            Toast.makeText(context, "Could not open link", Toast.LENGTH_SHORT).show();
        }
    }
}
