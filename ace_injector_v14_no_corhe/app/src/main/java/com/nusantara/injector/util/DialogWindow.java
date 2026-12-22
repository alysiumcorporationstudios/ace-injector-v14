package com.nusantara.injector.util;

import android.app.Activity;
import android.view.ViewGroup;
import android.view.Window;

/** Sizes a floating (dialog-themed) activity: 94% wide, up to 90% tall. */
public final class DialogWindow {
    private DialogWindow() {}

    public static void apply(Activity a) {
        Window w = a.getWindow();
        if (w == null) return;
        android.util.DisplayMetrics m = a.getResources().getDisplayMetrics();
        w.setLayout((int) (m.widthPixels * 0.94f), (int) (m.heightPixels * 0.90f));
        w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }
}
