package com.nusantara.injector.account;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * Dependency-free backdrop blur for bottom sheets: the activity content is
 * snapshotted, heavily downscaled and scaled back up with bilinear filtering.
 * Works on every API level this app supports (no RenderScript / RenderEffect).
 */
public final class BlurOverlay {
    private BlurOverlay() {}

    /** Adds a blurred snapshot overlay above the activity content. Returns the overlay view. */
    public static View show(Activity activity) {
        try {
            ViewGroup content = activity.findViewById(android.R.id.content);
            if (content == null || content.getWidth() == 0 || content.getHeight() == 0) return null;
            Bitmap snapshot = Bitmap.createBitmap(content.getWidth(), content.getHeight(), Bitmap.Config.ARGB_8888);
            content.draw(new Canvas(snapshot));
            int smallW = Math.max(1, snapshot.getWidth() / 16);
            int smallH = Math.max(1, snapshot.getHeight() / 16);
            Bitmap tiny = Bitmap.createScaledBitmap(snapshot, smallW, smallH, true);
            Bitmap blurred = Bitmap.createScaledBitmap(tiny, snapshot.getWidth(), snapshot.getHeight(), true);
            snapshot.recycle();

            ImageView veil = new ImageView(activity);
            veil.setImageBitmap(blurred);
            veil.setScaleType(ImageView.ScaleType.FIT_XY);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                veil.setRenderEffect(RenderEffect.createBlurEffect(26f, 26f,
                        Shader.TileMode.CLAMP));
            }
            // Keep the sheet readable over both the native and fallback blur.
            veil.setColorFilter(new android.graphics.PorterDuffColorFilter(
                    0x55000000, android.graphics.PorterDuff.Mode.SRC_OVER));
            veil.setClickable(true);
            veil.setFocusable(true);
            veil.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            content.addView(veil);
            veil.setAlpha(0f);
            veil.animate().alpha(1f).setDuration(220).start();
            return veil;
        } catch (Throwable e) {
            return null;
        }
    }

    /** Removes the overlay created by {@link #show(Activity)}. */
    public static void hide(Activity activity, View overlay) {
        if (activity == null || overlay == null) return;
        try {
            ViewGroup parent = (ViewGroup) overlay.getParent();
            if (parent != null) parent.removeView(overlay);
        } catch (Throwable ignored) { }
    }
}
