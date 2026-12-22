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
import android.widget.Toast;

import com.google.android.material.textfield.TextInputLayout;
import com.nusantara.mdevz.config.Settings;

import vpn.aceinjector.by.toxicdeemodder.R;

/** Setup dialog for "SSH UDP (UDPGW)": the SSH account plus the udpgw gateway. */
public final class UdpgwDialog {
    private UdpgwDialog() {}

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

        View v = LayoutInflater.from(ctx).inflate(R.layout.dialog_udpgw, null);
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

        final EditText host = v.findViewById(R.id.ugHost);
        final EditText port = v.findViewById(R.id.ugPort);
        final EditText user = v.findViewById(R.id.ugUser);
        final EditText pass = v.findViewById(R.id.ugPass);
        final EditText gwHost = v.findViewById(R.id.ugGwHost);
        final EditText gwPort = v.findViewById(R.id.ugGwPort);
        final TextInputLayout hostL = v.findViewById(R.id.ugHostL);
        final TextInputLayout portL = v.findViewById(R.id.ugPortL);
        final TextInputLayout userL = v.findViewById(R.id.ugUserL);
        final TextInputLayout gwHostL = v.findViewById(R.id.ugGwHostL);
        final TextInputLayout gwPortL = v.findViewById(R.id.ugGwPortL);

        host.setText(prefs.getString(Settings.SERVIDOR_KEY, ""));
        port.setText(prefs.getString("udpgwPortSpec", prefs.getString(Settings.SERVIDOR_PORTA_KEY, "22")));
        user.setText(prefs.getString(Settings.USUARIO_KEY, ""));
        pass.setText(prefs.getString(Settings.SENHA_KEY, ""));
        String gw = settings.getVpnUdpResolver();
        String gh = "127.0.0.1", gp = "7300";
        if (gw != null && gw.contains(":")) {
            gh = gw.substring(0, gw.lastIndexOf(':'));
            gp = gw.substring(gw.lastIndexOf(':') + 1);
        }
        gwHost.setText(gh);
        gwPort.setText(gp);

        v.findViewById(R.id.ugClose).setOnClickListener(x -> d.dismiss());
        v.findViewById(R.id.ugApply).setOnClickListener(x -> {
            hostL.setError(null);
            portL.setError(null);
            userL.setError(null);
            gwHostL.setError(null);
            gwPortL.setError(null);

            if (s(host).isEmpty()) {
                hostL.setError("SSH hostname is required");
                return;
            }
            final String spec = s(port).replace(" ", "");
            final int sshPort = effectivePort(spec);
            if (sshPort < 0) {
                portL.setError("Use ports 1-65535, e.g. 22, 22,443 or 1-65535");
                return;
            }
            if (s(user).isEmpty()) {
                userL.setError("Username is required");
                return;
            }
            if (s(gwHost).isEmpty()) {
                gwHostL.setError("UDPGW host is required");
                return;
            }
            if (!inRange(s(gwPort))) {
                gwPortL.setError("Port must be 1-65535");
                return;
            }

            SharedPreferences.Editor e = prefs.edit();
            e.putString(Settings.SERVIDOR_KEY, s(host));
            e.putString("udpgwPortSpec", spec);
            e.putString(Settings.SERVIDOR_PORTA_KEY, String.valueOf(sshPort));
            e.putString(Settings.USUARIO_KEY, s(user));
            e.putString(Settings.SENHA_KEY, s(pass));
            e.remove(Settings.CUSTOM_SNI);
            e.commit();
            settings.setVpnUdpResolver(s(gwHost) + ":" + s(gwPort));
            settings.setVpnUdpForward(true);

            Toast.makeText(ctx, "UDPGW account saved (SSH port " + sshPort + ")", Toast.LENGTH_SHORT).show();
            d.dismiss();
            if (done != null) done.run();
        });
        d.show();
    }

    /** Parses "22", "22,443" or "1-65535" (and mixes). Returns the single port to use, or -1 if invalid. */
    static int effectivePort(String spec) {
        if (spec == null || spec.isEmpty()) return -1;
        int[] prefer = {22, 443, 80, 143, 109, 8080};
        java.util.List<int[]> ranges = new java.util.ArrayList<>();
        try {
            for (String part : spec.split(",")) {
                if (part.isEmpty()) return -1;
                int lo, hi;
                if (part.contains("-")) {
                    String[] ab = part.split("-", -1);
                    if (ab.length != 2) return -1;
                    lo = Integer.parseInt(ab[0]);
                    hi = Integer.parseInt(ab[1]);
                } else {
                    lo = hi = Integer.parseInt(part);
                }
                if (lo < 1 || hi > 65535 || lo > hi) return -1;
                ranges.add(new int[] {lo, hi});
            }
        } catch (Exception ex) {
            return -1;
        }
        if (ranges.isEmpty()) return -1;
        for (int pf : prefer) {
            for (int[] r : ranges) if (pf >= r[0] && pf <= r[1]) return pf;
        }
        return ranges.get(0)[0];
    }

    private static boolean inRange(String p) {
        try {
            int n = Integer.parseInt(p);
            return n >= 1 && n <= 65535;
        } catch (Exception e) {
            return false;
        }
    }
}
