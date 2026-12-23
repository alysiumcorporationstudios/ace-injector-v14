package com.nusantara.mdevz;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import androidx.core.content.ContextCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import android.text.InputType;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.Toast;
import com.nusantara.mdevz.config.PasswordCache;
import com.nusantara.mdevz.config.Settings;
import com.nusantara.mdevz.logger.ConnectionStatus;
import com.nusantara.mdevz.logger.SkStatus;
import com.nusantara.mdevz.tunnel.TunnelManagerHelper;
import com.nusantara.mdevz.tunnel.TunnelUtils;
import vpn.aceinjector.pro.by.toxicdeemodder.R;


public class LaunchVpn extends AppCompatActivity
        implements DialogInterface.OnCancelListener
{
        public static final String EXTRA_HIDELOG = "com.nusantara.injector.showNoLogWindow";
        public static final String CLEARLOG = "clearlogconnect";
        
        private static final int START_VPN_PROFILE = 70;
        
        private Settings mConfig;
        private String mTransientAuthPW;
        private boolean mhideLog = false;
        private boolean isMostrarSenha = false;
        
        @Override
    public void onCreate(Bundle icicle) {
        super.onCreate(icicle);
        setContentView(R.layout.launchvpn);
                
                mConfig = new Settings(this);

        startVpnFromIntent();
                //throw new RuntimeException();
    }
        
        protected void startVpnFromIntent() {
        // Resolve the intent

        final Intent intent = getIntent();
        final String action = intent.getAction();
                
                // If the intent is a request to create a shortcut, we'll do that and exit


        if (Intent.ACTION_MAIN.equals(action)) {
            // Check if we need to clear the log
            if (mConfig.getAutoClearLog())
                                SkStatus.clearLog();

            mhideLog = intent.getBooleanExtra(EXTRA_HIDELOG, false);
                        
            launchVPN();
        }
    }
        
        private void askForPW(final int type) {
                AlertDialog.Builder dialog = new AlertDialog.Builder(this);
        dialog.setTitle(R.string.title_auth);
        dialog.setMessage(R.string.auth_message);
                dialog.setOnCancelListener(this);

        @SuppressLint("InflateParams")
                final View userpwlayout = getLayoutInflater()
                        .inflate(R.layout.userpass, null, false);

        ((EditText) userpwlayout.findViewById(R.id.username)).setText(mConfig.getPrivString(Settings.USUARIO_KEY));
        ((EditText) userpwlayout.findViewById(R.id.password)).setText(mConfig.getPrivString(Settings.SENHA_KEY));
        ((android.widget.CompoundButton) userpwlayout.findViewById(R.id.save_password)).setChecked(true);
        ((ImageButton) userpwlayout.findViewById(R.id.show_password)).setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                                isMostrarSenha = !isMostrarSenha;
                                if (isMostrarSenha) {
                                        ((EditText) userpwlayout.findViewById(R.id.password)).setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
                                        ((ImageButton) userpwlayout.findViewById(R.id.show_password)).setImageDrawable(ContextCompat.getDrawable(LaunchVpn.this, R.drawable.ic_eye));
                                }
                                else {
                                        ((EditText) userpwlayout.findViewById(R.id.password)).setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                                        ((ImageButton) userpwlayout.findViewById(R.id.show_password)).setImageDrawable(ContextCompat.getDrawable(LaunchVpn.this, R.drawable.ic_eye));
                                }
                        }
                });
                        
        dialog.setView(userpwlayout);

        dialog.setPositiveButton(android.R.string.ok,
                        new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialog, int which) {
                                        
                                        if (type == R.string.password) {
                                                SharedPreferences.Editor edit = mConfig.getPrefsPrivate().edit();
                                                
                                                String mUsername = ((EditText) userpwlayout.findViewById(R.id.username)).getText().toString();
                                                
                                                edit.putString(Settings.USUARIO_KEY, mUsername);
                                                
                                                String pw = ((EditText) userpwlayout.findViewById(R.id.password)).getText().toString();
                                                if (((android.widget.CompoundButton) userpwlayout.findViewById(R.id.save_password)).isChecked()) {
                                                        edit.putString(Settings.SENHA_KEY, pw);
                                                } else {
                                                        edit.remove(Settings.SENHA_KEY);
                                                        mTransientAuthPW = pw;
                                                }
                                                
                                                edit.apply();
                                        }
                                        
                                        if (mTransientAuthPW != null)
                                                PasswordCache.setCachedPassword(null, PasswordCache.AUTHPASSWORD, mTransientAuthPW);
                                        onActivityResult(START_VPN_PROFILE, Activity.RESULT_OK, null);
                                }

                        });
        dialog.setNegativeButton(android.R.string.cancel,
                        new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialog, int which) {
                                        SkStatus.updateStateString("USER_VPN_PASSWORD_CANCELLED", "", R.string.state_user_vpn_password_cancelled,
                                                ConnectionStatus.LEVEL_NOTCONNECTED);
                                        finish();
                                }
                        });

        dialog.create().show();
        }

        @Override
        public void onCancel(DialogInterface p1)
        {
                SkStatus.updateStateString("USER_VPN_PASSWORD_CANCELLED", "", R.string.state_user_vpn_password_cancelled,
                        ConnectionStatus.LEVEL_NOTCONNECTED);
                finish();
        }
        
        private void showLogWindow() {
        Intent updateView = new Intent("com.nusantara.injector:openLogs");
                LocalBroadcastManager.getInstance(this)
                        .sendBroadcast(updateView);
    }
        
        @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == START_VPN_PROFILE) {
            if (resultCode == Activity.RESULT_OK) {
                                SharedPreferences prefs = mConfig.getPrefsPrivate();

                // ACE: the V2Ray tunnel type runs on the copied v2rayNG runtime
                // with its own profile store — the SSH-specific validations
                // below (server, username/password, payload) do not apply.
                // Skipping them also guarantees the VPN permission granted via
                // prepare() above is in place before the copied service starts.
                if (prefs.getInt(Settings.TUNNELTYPE_KEY,
                        Settings.bTUNNEL_TYPE_SSH_DIRECT) == Settings.bTUNNEL_TYPE_V2RAY) {
                    if (!mhideLog) {
                        showLogWindow();
                    }
                    TunnelManagerHelper.startSocksHttp(this);
                    finish();
                    return;
                }

                // Hysteria 2 has its own fields (UDP server / port / password);
                // the SSH server, user and payload checks below do not apply.
                if (prefs.getInt(Settings.TUNNELTYPE_KEY,
                        Settings.bTUNNEL_TYPE_SSH_DIRECT) == Settings.bTUNNEL_TYPE_HYSTERIA2) {
                    String hy2Problem = com.nusantara.mdevz.tunnel.Hysteria2Client.validate(prefs);
                    if (hy2Problem != null) {
                        SkStatus.updateStateString("USER_VPN_PASSWORD_CANCELLED", "",
                                R.string.state_user_vpn_password_cancelled,
                                ConnectionStatus.LEVEL_NOTCONNECTED);
                        Toast.makeText(this, "Hysteria 2: " + hy2Problem, Toast.LENGTH_LONG).show();
                        finish();
                        return;
                    }
                    if (!TunnelUtils.isNetworkOnline(this)) {
                        Toast.makeText(this, R.string.error_internet_off, Toast.LENGTH_SHORT).show();
                        finish();
                        return;
                    }
                    if (!mhideLog) {
                        showLogWindow();
                    }
                    TunnelManagerHelper.startSocksHttp(this);
                    finish();
                    return;
                }

                                if (!TunnelUtils.isNetworkOnline(this)) {
                                        SkStatus.updateStateString("USER_VPN_PASSWORD_CANCELLED", "", R.string.state_user_vpn_password_cancelled,
                                                ConnectionStatus.LEVEL_NOTCONNECTED);

                                        Toast.makeText(this, R.string.error_internet_off,
                                                Toast.LENGTH_SHORT).show();

                                        finish();
                                }
                                else if (prefs.getInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_DIRECT) == Settings.bTUNNEL_TYPE_SSH_PROXY &&
                                                (mConfig.getPrivString(Settings.PROXY_IP_KEY).isEmpty() || mConfig.getPrivString(Settings.PROXY_PORTA_KEY).isEmpty())) {
                                        SkStatus.updateStateString("USER_VPN_PASSWORD_CANCELLED", "", R.string.state_user_vpn_password_cancelled,
                                                ConnectionStatus.LEVEL_NOTCONNECTED);

                                        Toast.makeText(this, R.string.error_proxy_invalid,
                                                Toast.LENGTH_SHORT).show();

                                        finish();
                                }
                                else if (!prefs.getBoolean(Settings.PROXY_USAR_DEFAULT_PAYLOAD, true) && mConfig.getPrivString(Settings.CUSTOM_PAYLOAD_KEY).isEmpty()) {
                                        SkStatus.updateStateString("USER_VPN_PASSWORD_CANCELLED", "", R.string.state_user_vpn_password_cancelled,
                                                ConnectionStatus.LEVEL_NOTCONNECTED);

                                        Toast.makeText(this, R.string.error_empty_payload,
                                                Toast.LENGTH_SHORT).show();

                                        finish();
                                }
                                else if (mConfig.getPrivString(Settings.SERVIDOR_KEY).isEmpty() || mConfig.getPrivString(Settings.SERVIDOR_PORTA_KEY).isEmpty()) {
                                        SkStatus.updateStateString("USER_VPN_PASSWORD_CANCELLED", "", R.string.state_user_vpn_password_cancelled,
                                                ConnectionStatus.LEVEL_NOTCONNECTED);

                                        Toast.makeText(this, R.string.error_empty_settings,
                                                Toast.LENGTH_SHORT).show();

                                        Intent startLW = new Intent();
                                startLW.setComponent(new ComponentName(this, "vpn.aceinjector.pro.by.toxicdeemodder.MainActivity"));
                                startLW.setAction("openSSHScreen");
                                        startLW.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                        startActivity(startLW);

                                        finish();
                                }

                else if (mConfig.getPrivString(Settings.USUARIO_KEY).isEmpty() || (mConfig.getPrivString(Settings.SENHA_KEY).isEmpty() &&
                                                (mTransientAuthPW == null || mTransientAuthPW.isEmpty()))) {
                    SkStatus.updateStateString("USER_VPN_PASSWORD", "", R.string.state_user_vpn_password,
                                                ConnectionStatus.LEVEL_WAITING_FOR_USER_INPUT);

                                        askForPW(R.string.password);
                }
                                else {
                    if (!mhideLog) {
                                                showLogWindow();
                                        }

                    TunnelManagerHelper.startSocksHttp(this);

                                        finish();
                }
                                
            } else if (resultCode == Activity.RESULT_CANCELED) {
                // User does not want us to start, so we just vanish
                SkStatus.updateStateString("USER_VPN_PERMISSION_CANCELLED", "", R.string.state_user_vpn_permission_cancelled,
                                        ConnectionStatus.LEVEL_NOTCONNECTED);

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N)
                    SkStatus.logError(R.string.nought_alwayson_warning);

                finish();
            }
        }
    }
        
        private void launchVPN() {
                Intent intent = VpnService.prepare(this);
                
        if (intent != null) {
            SkStatus.updateStateString("USER_VPN_PERMISSION", "", R.string.state_user_vpn_permission,
                                ConnectionStatus.LEVEL_WAITING_FOR_USER_INPUT);
            // Start the query
            try {
                startActivityForResult(intent, START_VPN_PROFILE);
            } catch (ActivityNotFoundException ane) {
                // Shame on you Sony! At least one user reported that
                // an official Sony Xperia Arc S image triggers this exception
                SkStatus.logError(R.string.no_vpn_support_image);
                showLogWindow();
            }
        } else {
            onActivityResult(START_VPN_PROFILE, Activity.RESULT_OK, null);
        }
    }
        
}
