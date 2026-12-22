package com.nusantara.injector.util;

import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.appcompat.app.AlertDialog;
import androidx.preference.Preference;
import androidx.preference.PreferenceManager;

public class BufferSizeDialog {

    private AlertDialog.Builder adb;
    private SharedPreferences mPref;

    public BufferSizeDialog(Context c, final Preference p) {

        mPref = PreferenceManager.getDefaultSharedPreferences(c);

        LinearLayout ll = new LinearLayout(c);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setPadding(40, 20, 40, 20);

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );

        final EditText acet = new EditText(c);
        acet.setSingleLine(true);
        acet.setHint("Send buffer size");
        acet.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        acet.setText(mPref.getString("buffer_send", "16384"));

        final EditText acet0 = new EditText(c);
        acet0.setSingleLine(true);
        acet0.setHint("Receive buffer size");
        acet0.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        acet0.setText(mPref.getString("buffer_receive", "32768"));

        ll.addView(acet, params);
        ll.addView(acet0, params);

        adb = new AlertDialog.Builder(c);

        adb.setCancelable(false);

        adb.setTitle("BufferSize");

        adb.setMessage(
                "Set the proxy socket buffer size\n\n" +
                "[WARNING] This is for advanced users only. " +
                "Do not edit this if you don't know what you are doing."
        );

        adb.setView(ll);

        adb.setPositiveButton("SAVE", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {

                String send = acet.getText().toString().trim();
                String receive = acet0.getText().toString().trim();

                if (send.isEmpty()) {
                    send = "16384";
                }

                if (receive.isEmpty()) {
                    receive = "32768";
                }

                mPref.edit()
                        .putString("buffer_send", send)
                        .putString("buffer_receive", receive)
                        .apply();

                p.setSummary(
                        "Send: " + send +
                        " | Receive: " + receive
                );
            }
        });

        adb.setNegativeButton("Cancel", null);

        adb.setNeutralButton("Reset", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {

                mPref.edit()
                        .putString("buffer_send", "16384")
                        .putString("buffer_receive", "32768")
                        .apply();

                p.setSummary(
                        "Send: 16384 | Receive: 32768"
                );
            }
        });
    }

    public void show() {
        adb.show();
    }
}
