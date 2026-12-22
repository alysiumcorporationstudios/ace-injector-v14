package com.nusantara.injector;

import android.content.SharedPreferences;
import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;
import com.nusantara.mdevz.config.Settings;
import com.nusantara.mdevz.config.SettingsConstants;
import vpn.aceinjector.by.toxicdeemodder.R;

public class TunnelActivity extends AppCompatActivity implements View.OnClickListener {

        private Toolbar toolbar_main;
        private RadioButton btnDirect;
    private RadioButton btnHTTP;
        private RadioButton btnSSL;
        private RadioButton btnSslPayload;
        private RadioButton btnSslRp;
        private RadioButton btnSlowDNS;
        private RadioButton btnSniSsh;
        private RadioButton btnV2ray;
        private RadioButton btnHy2;
        private RadioButton btnUdpgw;
        private LinearLayout udpgwPanel;
        private TextView udpgwSummary;
        private LinearLayout hy2Panel;
        private TextView hy2Summary;
        private android.widget.CompoundButton customPayload;
        private Settings mConfig;
        private SharedPreferences prefs;
        private Button save;

        private TextView mTextView;

        private LinearLayout sshSniPanel;
        private EditText sshSniHost;

        private LinearLayout v2rayPanel;
        private TextView v2rayActiveProfile;

        @Override
        public void onClick(View view) {
                switch (view.getId()) {
                        case R.id.btnDirect:
                                uncheckAll();
                                btnDirect.setChecked(true);
                                customPayload.setEnabled(true);
                                setTunnelLabel(R.string.direct);
                                showMethodPanel(0);
                                break;

                        case R.id.btnHTTP:
                                uncheckAll();
                                btnHTTP.setChecked(true);
                                customPayload.setEnabled(true);
                                setTunnelLabel(R.string.http);
                                showMethodPanel(0);
                                break;

                        case R.id.btnSSL:
                                uncheckAll();
                                btnSSL.setChecked(true);
                                customPayload.setEnabled(false);
                                customPayload.setChecked(false);
                                setTunnelLabel(R.string.ssl);
                                showMethodPanel(0);
                                break;

                        case R.id.btnSslPayload:
                                uncheckAll();
                                btnSslPayload.setChecked(true);
                                customPayload.setEnabled(true);
                                setTunnelLabel(R.string.sslpayload);
                                showMethodPanel(0);
                                break;

                        case R.id.btnSlowDNS:
                                uncheckAll();
                                btnSlowDNS.setChecked(true);
                                customPayload.setEnabled(false);
                                customPayload.setChecked(false);
                                setTunnelLabel(R.string.slowdns);
                                showMethodPanel(0);
                                break;

                        case R.id.btnSslrp:
                                uncheckAll();
                                btnSslRp.setChecked(true);
                                customPayload.setEnabled(true);
                                setTunnelLabel(R.string.sslrp);
                                showMethodPanel(0);
                                break;

                        case R.id.btnSniSsh:
                                uncheckAll();
                                btnSniSsh.setChecked(true);
                                customPayload.setEnabled(false);
                                customPayload.setChecked(false);
                                mTextView.setText("SSH SNI");
                                showMethodPanel(5);
                                break;

                        case R.id.btnV2ray:
                                uncheckAll();
                                btnV2ray.setChecked(true);
                                customPayload.setEnabled(false);
                                customPayload.setChecked(false);
                                mTextView.setText("V2Ray / Xray");
                                showMethodPanel(9);
                                refreshV2RaySummary();
                                break;

                        case R.id.btnHy2:
                                uncheckAll();
                                btnHy2.setChecked(true);
                                customPayload.setEnabled(false);
                                customPayload.setChecked(false);
                                mTextView.setText("Hysteria 2 (UDP)");
                                showMethodPanel(10);
                                refreshHy2Summary();
                                if (prefs.getString(Settings.HY2_SERVER_KEY, "").isEmpty()) {
                                        com.nusantara.injector.util.Hysteria2Dialog.show(this,
                                                this::refreshHy2Summary);
                                }
                                break;

                        case R.id.btnUdpgw:
                                uncheckAll();
                                btnUdpgw.setChecked(true);
                                customPayload.setEnabled(false);
                                customPayload.setChecked(false);
                                mTextView.setText("SSH UDP (UDPGW)");
                                showMethodPanel(11);
                                refreshUdpgwSummary();
                                if (prefs.getString(Settings.SERVIDOR_KEY, "").isEmpty()) {
                                        com.nusantara.injector.util.UdpgwDialog.show(this,
                                                this::refreshUdpgwSummary);
                                }
                                break;

                        case R.id.btnUdpgwConfig:
                                com.nusantara.injector.util.UdpgwDialog.show(this,
                                        this::refreshUdpgwSummary);
                                break;

                        case R.id.btnHy2Config:
                                com.nusantara.injector.util.Hysteria2Dialog.show(this,
                                        this::refreshHy2Summary);
                                break;

                        case R.id.btnV2rayCreate:
                                startActivity(new android.content.Intent(this,
                                        com.nusantara.injector.ui.V2RayEditorActivity.class));
                                break;

                        case R.id.btnV2rayManage:
                                startActivity(new android.content.Intent(this,
                                        com.nusantara.injector.ui.V2RayProfilesActivity.class));
                                break;

                        case R.id.customPayload:
                                refreshTunnelLabel();
                                break;

                        case R.id.saveButton:
                                doSave();
                                break;
                }
        }

        private void uncheckAll() {
                btnDirect.setChecked(false);
                btnHTTP.setChecked(false);
                btnSSL.setChecked(false);
                btnSslPayload.setChecked(false);
                btnSlowDNS.setChecked(false);
                btnSslRp.setChecked(false);
                btnSniSsh.setChecked(false);
                if (btnV2ray != null) btnV2ray.setChecked(false);
                if (btnHy2 != null) btnHy2.setChecked(false);
                if (btnUdpgw != null) btnUdpgw.setChecked(false);
        }

        private void setTunnelLabel(int resid) {
                if (customPayload.isChecked()) {
                        mTextView.setText(getString(resid) + getString(R.string.custom_payload1));
                } else {
                        mTextView.setText(getString(resid));
                }
        }

        private void refreshTunnelLabel() {
                if (btnDirect.isChecked()) setTunnelLabel(R.string.direct);
                else if (btnHTTP.isChecked()) setTunnelLabel(R.string.http);
                else if (btnSslPayload.isChecked()) setTunnelLabel(R.string.sslpayload);
                else if (btnSSL.isChecked()) mTextView.setText(getString(R.string.ssl));
                else if (btnSlowDNS.isChecked()) setTunnelLabel(R.string.slowdns);
                else if (btnSslRp.isChecked()) setTunnelLabel(R.string.sslrp);
                else if (btnSniSsh != null && btnSniSsh.isChecked()) mTextView.setText("SSH SNI");
                else if (btnV2ray != null && btnV2ray.isChecked()) mTextView.setText("V2Ray / Xray");
                else if (btnHy2 != null && btnHy2.isChecked()) mTextView.setText("Hysteria 2 (UDP)");
                else if (btnUdpgw != null && btnUdpgw.isChecked()) mTextView.setText("SSH UDP (UDPGW)");
        }

        private void showMethodPanel(int which) {
                if (sshSniPanel != null) {
                        sshSniPanel.setVisibility(which == 5 ? View.VISIBLE : View.GONE);
                }
                if (v2rayPanel != null) {
                        v2rayPanel.setVisibility(which == 9 ? View.VISIBLE : View.GONE);
                }
                if (udpgwPanel != null) {
                        udpgwPanel.setVisibility(which == 11 ? View.VISIBLE : View.GONE);
                }
                if (hy2Panel != null) {
                        hy2Panel.setVisibility(which == 10 ? View.VISIBLE : View.GONE);
                }
        }

        /** UDPGW summary (never shows the password). */
        private void refreshUdpgwSummary() {
                if (udpgwSummary == null) return;
                String h = prefs.getString(Settings.SERVIDOR_KEY, "");
                if (h.isEmpty()) {
                        udpgwSummary.setText("SSH UDP account not configured");
                } else if (prefs.getBoolean(Settings.CONFIG_PROTEGER_KEY, false)) {
                        udpgwSummary.setText("SSH UDP account (locked config)");
                } else {
                        udpgwSummary.setText("SSH: " + h + ":" + prefs.getString("udpgwPortSpec", prefs.getString(Settings.SERVIDOR_PORTA_KEY, "22"))
                                + "\nUDPGW: " + new Settings(this).getVpnUdpResolver());
                }
        }

        /** Hysteria 2 summary (never shows the password). */
        private void refreshHy2Summary() {
                if (hy2Summary == null) return;
                String s = prefs.getString(Settings.HY2_SERVER_KEY, "");
                if (s.isEmpty()) {
                        hy2Summary.setText("UDP tunnel not configured");
                } else if (prefs.getBoolean(Settings.CONFIG_PROTEGER_KEY, false)) {
                        hy2Summary.setText("UDP tunnel (locked config)");
                } else {
                        hy2Summary.setText("UDP server: " + s + ":"
                                + prefs.getString(Settings.HY2_PORT_KEY, "443"));
                }
        }

        /** Active V2Ray profile summary (no credentials shown). */
        private void refreshV2RaySummary() {
                if (v2rayActiveProfile == null) return;
                try {
                        com.nusantara.mdevz.v2ray.V2RayProfile p =
                                com.nusantara.mdevz.v2ray.V2RayProfileStore.getActive(this);
                        if (p == null) {
                                v2rayActiveProfile.setText("No V2Ray profile configured\nUse \"Create V2Ray config\" or import a share link");
                        } else {
                                v2rayActiveProfile.setText("Active: " + p.summary());
                        }
                } catch (Throwable t) {
                        v2rayActiveProfile.setText("No V2Ray profile configured");
                }
        }

        private void doSave() {
                // Protected import: fields locked — do not overwrite
                if (prefs.getBoolean(Settings.CONFIG_PROTEGER_KEY, false)) {
                        android.widget.Toast.makeText(this,
                                "Config is protected / locked",
                                android.widget.Toast.LENGTH_SHORT).show();
                        finish();
                        return;
                }

                if (btnSniSsh != null && btnSniSsh.isChecked()) {
                        String sni = sshSniHost != null ? sshSniHost.getText().toString().trim() : "";
                        if (sni.isEmpty()) {
                                android.widget.Toast.makeText(this,
                                        "SSH SNI requires a Server Spoof / SNI value",
                                        android.widget.Toast.LENGTH_LONG).show();
                                return;
                        }
                }

                SharedPreferences.Editor edit = mConfig.getPrefsPrivate().edit();

                if (btnDirect.isChecked()) {
                        edit.putInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_DIRECT);
                } else if (btnHTTP.isChecked()) {
                        edit.putInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_PROXY);
                } else if (btnSSL.isChecked()) {
                        edit.putInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_SSLTUNNEL);
                } else if (btnSslPayload.isChecked()) {
                        edit.putInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_PAY_SSL);
                } else if (btnSlowDNS.isChecked()) {
                        edit.putInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SLOWDNS);
                } else if (btnSslRp.isChecked()) {
                        edit.putInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSL_RP);
} else if (btnSniSsh != null && btnSniSsh.isChecked()) {
                        edit.putInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_SNI);
                } else if (btnV2ray != null && btnV2ray.isChecked()) {
                        edit.putInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_V2RAY);
                } else if (btnHy2 != null && btnHy2.isChecked()) {
                        edit.putInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_HYSTERIA2);
                } else if (btnUdpgw != null && btnUdpgw.isChecked()) {
                        edit.putInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_UDPGW);
                }

                // The V2Ray method ignores the SSH custom-payload flag entirely.
                if ((btnV2ray != null && btnV2ray.isChecked()) || (btnHy2 != null && btnHy2.isChecked()) || (btnUdpgw != null && btnUdpgw.isChecked())) {
                        edit.putBoolean(Settings.PROXY_USAR_DEFAULT_PAYLOAD, true);
                } else if (customPayload.isChecked()) {
                        edit.putBoolean(Settings.PROXY_USAR_DEFAULT_PAYLOAD, false);
                } else {
                        edit.putBoolean(Settings.PROXY_USAR_DEFAULT_PAYLOAD, true);
                }

                // ---- save per-method fields ----
                saveMethodFields(edit);

                // commit() so MainActivity cannot read a stale tunnel type
                edit.commit();
                MainActivity.updateMainViews(getApplicationContext());
                finish();
        }

        private void saveMethodFields(SharedPreferences.Editor e) {
                if (btnSniSsh != null && btnSniSsh.isChecked() && sshSniHost != null) {
                        e.putString(Settings.CUSTOM_SNI, sshSniHost.getText().toString().trim());
                }
        }

        @Override
        public void onCreate(Bundle savedInstanceState) {
                super.onCreate(savedInstanceState);
                setContentView(R.layout.dialog_mode);
                mConfig = new Settings(this);
                prefs = mConfig.getPrefsPrivate();
                toolbar_main = (Toolbar) findViewById(R.id.toolbar_main);
                setSupportActionBar(toolbar_main);
                getSupportActionBar().setDisplayHomeAsUpEnabled(true);
                setupButton();
        }

        private void setupButton() {
                mTextView = (TextView) findViewById(R.id.tunneltypeTextView1);

                btnDirect = (RadioButton) findViewById(R.id.btnDirect);
                btnDirect.setOnClickListener(this);
                btnHTTP = (RadioButton) findViewById(R.id.btnHTTP);
                btnHTTP.setOnClickListener(this);
                btnSslPayload = (RadioButton) findViewById(R.id.btnSslPayload);
                btnSslPayload.setOnClickListener(this);
                btnSSL = (RadioButton) findViewById(R.id.btnSSL);
                btnSSL.setOnClickListener(this);
                btnSlowDNS = (RadioButton) findViewById(R.id.btnSlowDNS);
                btnSlowDNS.setOnClickListener(this);
                btnSslRp = (RadioButton)findViewById(R.id.btnSslrp);
                btnSslRp.setOnClickListener(this);

                btnSniSsh = (RadioButton) findViewById(R.id.btnSniSsh);
                btnSniSsh.setOnClickListener(this);

                btnV2ray = (RadioButton) findViewById(R.id.btnV2ray);
                btnV2ray.setOnClickListener(this);

                v2rayPanel = (LinearLayout) findViewById(R.id.v2rayPanel);
                v2rayActiveProfile = (TextView) findViewById(R.id.v2rayActiveProfile);
                btnHy2 = (RadioButton) findViewById(R.id.btnHy2);
                btnHy2.setOnClickListener(this);
                hy2Panel = (LinearLayout) findViewById(R.id.hy2Panel);
                hy2Summary = (TextView) findViewById(R.id.hy2Summary);
                ((Button) findViewById(R.id.btnHy2Config)).setOnClickListener(this);
                btnUdpgw = (RadioButton) findViewById(R.id.btnUdpgw);
                btnUdpgw.setOnClickListener(this);
                udpgwPanel = (LinearLayout) findViewById(R.id.udpgwPanel);
                udpgwSummary = (TextView) findViewById(R.id.udpgwSummary);
                ((Button) findViewById(R.id.btnUdpgwConfig)).setOnClickListener(this);
                ((Button) findViewById(R.id.btnV2rayCreate)).setOnClickListener(this);
                ((Button) findViewById(R.id.btnV2rayManage)).setOnClickListener(this);

                customPayload = (android.widget.CompoundButton) findViewById(R.id.customPayload);
                customPayload.setOnClickListener(this);

                save = (Button) findViewById(R.id.saveButton);
                save.setOnClickListener(this);

                sshSniPanel = (LinearLayout) findViewById(R.id.sshSniPanel);

                sshSniHost = (EditText) findViewById(R.id.sshSniHost);

                loadMethodFields();
                if (prefs.getBoolean(Settings.CONFIG_PROTEGER_KEY, false)) {
                        hideProtectedMethodFields();
                }

                int tunnelType = prefs.getInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_DIRECT);
                customPayload.setChecked(!prefs.getBoolean(Settings.PROXY_USAR_DEFAULT_PAYLOAD, true));

                switch (tunnelType) {
                        case Settings.bTUNNEL_TYPE_SSH_DIRECT:
                                btnDirect.setChecked(true);
                                customPayload.setEnabled(true);
                                setTunnelLabel(R.string.direct);
                                showMethodPanel(0);
                                break;
                        case Settings.bTUNNEL_TYPE_SSH_PROXY:
                                btnHTTP.setChecked(true);
                                customPayload.setEnabled(true);
                                setTunnelLabel(R.string.http);
                                showMethodPanel(0);
                                break;
                        case Settings.bTUNNEL_TYPE_SSH_SSLTUNNEL:
                                btnSSL.setChecked(true);
                                customPayload.setEnabled(false);
                                customPayload.setChecked(false);
                                mTextView.setText(getString(R.string.ssl));
                                showMethodPanel(0);
                                break;
                        case Settings.bTUNNEL_TYPE_SLOWDNS:
                                btnSlowDNS.setChecked(true);
                                customPayload.setEnabled(false);
                                customPayload.setChecked(false);
                                mTextView.setText(getString(R.string.slowdns));
                                showMethodPanel(0);
                                break;
                        case Settings.bTUNNEL_TYPE_PAY_SSL:
                                btnSslPayload.setChecked(true);
                                customPayload.setEnabled(true);
                                setTunnelLabel(R.string.sslpayload);
                                showMethodPanel(0);
                                break;
                        case Settings.bTUNNEL_TYPE_SSL_RP:
                                btnSslRp.setChecked(true);
                                customPayload.setEnabled(true);
                                setTunnelLabel(R.string.sslrp);
                                showMethodPanel(0);
                                break;
                        case Settings.bTUNNEL_TYPE_SSH_SNI:
                                btnSniSsh.setChecked(true);
                                customPayload.setEnabled(false);
                                customPayload.setChecked(false);
                                mTextView.setText("SSH SNI");
                                showMethodPanel(5);
                                break;
                        case Settings.bTUNNEL_TYPE_SSH_UDPGW:
                                btnUdpgw.setChecked(true);
                                customPayload.setEnabled(false);
                                customPayload.setChecked(false);
                                mTextView.setText("SSH UDP (UDPGW)");
                                showMethodPanel(11);
                                refreshUdpgwSummary();
                                break;
                        case Settings.bTUNNEL_TYPE_HYSTERIA2:
                                btnHy2.setChecked(true);
                                customPayload.setEnabled(false);
                                customPayload.setChecked(false);
                                mTextView.setText("Hysteria 2 (UDP)");
                                showMethodPanel(10);
                                refreshHy2Summary();
                                break;
                        case Settings.bTUNNEL_TYPE_V2RAY:
                                btnV2ray.setChecked(true);
                                customPayload.setEnabled(false);
                                customPayload.setChecked(false);
                                mTextView.setText("V2Ray / Xray");
                                showMethodPanel(9);
                                refreshV2RaySummary();
                                break;
                }

                // Same as SSH: imported protected configs lock method + fields
                applyProtectedLock();
        }

        /**
         * When CONFIG_PROTEGER_KEY is set (exported with "Protect"), lock method
         * same behaviour as SettingsSSHPreference for classic SSH fields.
         */
        private void applyProtectedLock() {
                boolean locked = prefs.getBoolean(Settings.CONFIG_PROTEGER_KEY, false);
                if (!locked) return;

                // Method radios — cannot switch away from imported method
                RadioButton[] radios = {
                        btnDirect, btnHTTP, btnSSL, btnSslPayload, btnSslRp, btnSlowDNS, btnHy2, btnUdpgw,
                };
                for (RadioButton rb : radios) {
                        if (rb != null) rb.setEnabled(false);
                }
                if (customPayload != null) customPayload.setEnabled(false);
                // Keep SAVE enabled only if you want; typically protected = no edits
                if (save != null) save.setEnabled(false);




                setLocked(sshSniHost);
        }

        private static void setLocked(android.widget.TextView... views) {
                for (android.widget.TextView v : views) {
                        if (v != null) {
                                v.setEnabled(false);
                                v.setFocusable(false);
                                v.setFocusableInTouchMode(false);
                        }
                }
        }

        /**
         * A protected config is connect-only. Do not display its server,
         * SNI, UUID, path or password when this screen is reached directly.
         * The tunnel backend continues to read the encrypted values from
         * SecureData, while the disabled fields contain no real config data.
         */
        private void hideProtectedMethodFields() {
                final String hidden = "••••••••";
                setHidden(sshSniHost);
        }

        private static void setHidden(EditText... fields) {
                for (EditText field : fields) {
                        if (field != null) {
                                field.setText("••••••••");
                                field.setSelection(field.length());
                        }
                }
        }

        private void loadMethodFields() {




                if (sshSniHost != null) {
                        sshSniHost.setText(safeStr(Settings.CUSTOM_SNI, ""));
                }
        }

        private String safeStr(String key, String def) {
                try {
                        String v = prefs.getString(key, def);
                        return v == null ? def : v;
                } catch (Throwable t) {
                        return def;
                }
        }

        private String safeIntStr(String key, int def) {
                try {
                        return String.valueOf(prefs.getInt(key, def));
                } catch (Throwable t) {
                        try {
                                String v = prefs.getString(key, null);
                                if (v != null && !v.isEmpty()) return v;
                        } catch (Throwable ignore) {}
                        return String.valueOf(def);
                }
        }

        private boolean safeBool(String key, boolean def) {
                try {
                        return prefs.getBoolean(key, def);
                } catch (Throwable t) {
                        try {
                                String v = prefs.getString(key, null);
                                if (v == null) return def;
                                return "true".equalsIgnoreCase(v) || "1".equals(v);
                        } catch (Throwable ignore) {
                                return def;
                        }
                }
        }
}
