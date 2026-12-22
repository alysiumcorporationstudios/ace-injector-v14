package com.nusantara.injector.util;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.widget.SwitchCompat;

import com.google.android.material.textfield.TextInputLayout;
import vpn.aceinjector.by.toxicdeemodder.R;
import com.nusantara.mdevz.config.Settings;
import com.nusantara.mdevz.tunnel.Hysteria2Client;

/** Simple Hysteria 2 (UDP) setup dialog: server, port, password, SNI, receive window. */
public final class Hysteria2Dialog {
    private Hysteria2Dialog() {}

    public interface OnApplied {
        void run();
    }

    private static String s(EditText e) {
        return e.getText().toString().trim();
    }

    public static void show(final Context ctx, final OnApplied done) {
        final Settings settings = new Settings(ctx);
        final SharedPreferences prefs = settings.getPrefsPrivate();

        if (prefs.getBoolean(Settings.CONFIG_PROTEGER_KEY, false)) {
            Toast.makeText(ctx, "This config is locked", Toast.LENGTH_SHORT).show();
            return;
        }

        View v = LayoutInflater.from(ctx).inflate(R.layout.dialog_hysteria2, null);
        final Dialog d = new Dialog(ctx);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(v);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            d.getWindow().setLayout((int) (ctx.getResources().getDisplayMetrics().widthPixels * 0.92f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            d.getWindow().setSoftInputMode(
                    android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }

        final EditText server = v.findViewById(R.id.hy2Server);
        final EditText port = v.findViewById(R.id.hy2Port);
        final EditText pass = v.findViewById(R.id.hy2Password);
        final EditText sni = v.findViewById(R.id.hy2Sni);
        final EditText recv = v.findViewById(R.id.hy2Recv);
        final EditText obfs = v.findViewById(R.id.hy2Obfs);
        final EditText pin = v.findViewById(R.id.hy2Pin);
        final SwitchCompat insecure = v.findViewById(R.id.hy2Insecure);
        final TextInputLayout serverL = v.findViewById(R.id.hy2ServerLayout);
        final TextInputLayout portL = v.findViewById(R.id.hy2PortLayout);
        final TextInputLayout passL = v.findViewById(R.id.hy2PassLayout);
        final TextInputLayout pinL = v.findViewById(R.id.hy2PinLayout);
        final View more = v.findViewById(R.id.hy2MoreBox);
        final TextView moreToggle = v.findViewById(R.id.hy2MoreToggle);

        server.setText(prefs.getString(Settings.HY2_SERVER_KEY, ""));
        port.setText(prefs.getString(Settings.HY2_PORT_KEY, "443"));
        pass.setText(prefs.getString(Settings.HY2_PASSWORD_KEY, ""));
        sni.setText(prefs.getString(Settings.HY2_SNI_KEY, ""));
        recv.setText(prefs.getString(Settings.HY2_RECV_KEY, "64").isEmpty()
                ? "64" : prefs.getString(Settings.HY2_RECV_KEY, "64"));
        obfs.setText(prefs.getString(Settings.HY2_OBFS_KEY, ""));
        pin.setText(prefs.getString(Settings.HY2_PIN_KEY, ""));
        insecure.setChecked("1".equals(prefs.getString(Settings.HY2_INSECURE_KEY, "0")));
        if (!s(obfs).isEmpty() || !s(pin).isEmpty() || insecure.isChecked()) {
            more.setVisibility(View.VISIBLE);
        }

        moreToggle.setOnClickListener(x -> {
            boolean open = more.getVisibility() == View.VISIBLE;
            more.setVisibility(open ? View.GONE : View.VISIBLE);
            moreToggle.setText(open ? "More TLS and obfuscation options ▾"
                    : "Hide TLS and obfuscation options ▴");
        });

        v.findViewById(R.id.hy2RecvMinus).setOnClickListener(x -> step(recv, -8));
        v.findViewById(R.id.hy2RecvPlus).setOnClickListener(x -> step(recv, 8));
        v.findViewById(R.id.hy2Close).setOnClickListener(x -> d.dismiss());

        v.findViewById(R.id.hy2Apply).setOnClickListener(x -> {
            serverL.setError(null);
            portL.setError(null);
            passL.setError(null);
            pinL.setError(null);

            SharedPreferences.Editor e = prefs.edit();
            e.putString(Settings.HY2_SERVER_KEY, s(server));
            e.putString(Settings.HY2_PORT_KEY, s(port));
            e.putString(Settings.HY2_PASSWORD_KEY, s(pass));
            e.putString(Settings.HY2_SNI_KEY, s(sni));
            e.putString(Settings.HY2_RECV_KEY, s(recv).isEmpty() ? "0" : s(recv));
            e.putString(Settings.HY2_OBFS_KEY, s(obfs));
            e.putString(Settings.HY2_PIN_KEY, s(pin));
            e.putString(Settings.HY2_INSECURE_KEY, insecure.isChecked() ? "1" : "0");

            // validate against what was typed (not yet committed)
            String problem = check(s(server), s(port), s(pass), s(pin));
            if (problem != null) {
                if (problem.startsWith("UDP server")) serverL.setError(problem);
                else if (problem.startsWith("Port")) portL.setError(problem);
                else if (problem.startsWith("UDP password")) passL.setError(problem);
                else pinL.setError(problem);
                return;
            }
            e.commit();
            Toast.makeText(ctx, "UDP tunnel saved", Toast.LENGTH_SHORT).show();
            d.dismiss();
            if (done != null) done.run();
        });

        d.show();
    }

    private static void step(EditText recv, int delta) {
        int cur = 0;
        try {
            cur = Integer.parseInt(recv.getText().toString().trim());
        } catch (Exception ignored) {
        }
        int n = Math.max(0, Math.min(256, cur + delta));
        recv.setText(String.valueOf(n));
    }

    private static String check(String server, String port, String pass, String pin) {
        if (server.isEmpty()) return "UDP server is required";
        if (!port.matches("^\\d{1,5}([-,]\\d{1,5})*$")) return "Port like 443 or 20000-30000";
        for (String part : port.split(",")) {
            for (String n : part.split("-")) {
                int vv = Integer.parseInt(n);
                if (vv < 1 || vv > 65535) return "Port must be 1-65535";
            }
        }
        if (pass.isEmpty()) return "UDP password is required";
        String p = pin.replace(":", "").replace(" ", "");
        if (!p.isEmpty() && !p.matches("^[0-9a-fA-F]{64}$")) return "Pin must be 64 hex characters";
        return null;
    }
}
