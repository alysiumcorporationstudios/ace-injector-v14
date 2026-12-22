package com.nusantara.injector;

import android.content.Context;
import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Application-safe uncaught exception handler that records crash traces to
 * ace_crash.log in internal storage before delegating to the default handler.
 */
public class ExceptionHandler implements Thread.UncaughtExceptionHandler {
    private final Context context;
    private final Thread.UncaughtExceptionHandler previous;

    public ExceptionHandler(Context context) {
        this.context = context.getApplicationContext();
        this.previous = Thread.getDefaultUncaughtExceptionHandler();
    }

    @Override
    public void uncaughtException(Thread thread, Throwable throwable) {
        try {
            StringWriter sw = new StringWriter();
            throwable.printStackTrace(new PrintWriter(sw));
            String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
            File logFile = new File(context.getFilesDir(), "ace_crash.log");
            try (FileWriter fw = new FileWriter(logFile, true)) {
                fw.write("=== " + ts + " (" + thread.getName() + ") ===\n");
                fw.write(sw.toString());
                fw.write("\n\n");
            }
        } catch (Throwable ignored) {
        }
        if (previous != null) {
            previous.uncaughtException(thread, throwable);
        }
    }
}
