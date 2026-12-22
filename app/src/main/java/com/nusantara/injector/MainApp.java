package com.nusantara.injector;

import android.app.Application;
import android.content.Context;

/**
 * Compatibility bridge exposing the host Application instance to ported
 * tunnel and backend classes without duplicating Application subclasses.
 */
public final class MainApp {
    public static volatile Application mApp;

    private MainApp() {}

    public static void attach(Application app) {
        mApp = app;
    }

    public static Context getApp() {
        return mApp;
    }

    public static Application getInstance() {
        return mApp;
    }
}
