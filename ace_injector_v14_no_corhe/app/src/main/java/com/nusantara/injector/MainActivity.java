package com.nusantara.injector;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.PersistableBundle;
import android.view.ViewGroup;

import android.preference.PreferenceManager;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.textfield.TextInputEditText;
import androidx.core.app.ActivityCompat;
import androidx.fragment.app.DialogFragment;
import androidx.core.content.ContextCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.AppCompatRadioButton;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.appcompat.widget.Toolbar;
import android.telephony.TelephonyManager;
import android.text.Html;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;
import com.nusantara.injector.util.TrafficNotification;

import com.nusantara.injector.DrawerLog;
import com.nusantara.injector.MDevz;
import com.nusantara.injector.MainApp;
import com.nusantara.injector.Toxic.ToxicDeeModder;
import com.nusantara.injector.activities.BaseActivity;
import com.nusantara.injector.activities.ConfigExportFileActivity;
import com.nusantara.injector.activities.ConfigGeralActivity;
import com.nusantara.injector.activities.ConfigImportFileActivity;
import com.nusantara.injector.adapter.LogsAdapter;
import com.nusantara.injector.fragments.ClearConfigDialogFragment;
import com.nusantara.injector.fragments.CustomSniFragments;
import com.nusantara.injector.fragments.ProxyRemoteDialogFragment;
import com.nusantara.injector.util.BannerAd;
import com.nusantara.injector.util.Utils;
import com.nusantara.injector.view.PayloadGenerator;
import com.nusantara.mdevz.LaunchVpn;
import com.nusantara.mdevz.config.ConfigParser;
import com.nusantara.mdevz.config.Settings;
import com.nusantara.mdevz.logger.ConnectionStatus;
import com.nusantara.mdevz.logger.SkStatus;
import com.nusantara.mdevz.tunnel.TunnelManagerHelper;
import com.nusantara.mdevz.tunnel.TunnelUtils;
import java.io.IOException;
import java.util.Timer;
import java.util.TimerTask;
import vpn.aceinjector.by.toxicdeemodder.R;
import com.nusantara.injector.activities.AboutActivity;

import android.content.Intent;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;

import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import com.nusantara.injector.activities.AspireAiChatActivity;
import com.nusantara.injector.util.UpdateCheckService;
import com.nusantara.injector.util.VersionChecker;

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import com.nusantara.injector.util.LauncherAd;
import com.nusantara.injector.util.ServerList;
import com.nusantara.injector.util.StatsReporter;
import com.nusantara.injector.account.AccountActivity;
import com.nusantara.injector.account.AccountManager;
import com.nusantara.injector.account.ConnectionTimeManager;
import com.nusantara.injector.account.PremiumActivity;
import com.nusantara.injector.account.PremiumGate;

import com.nusantara.injector.util.TrafficMonitor;

public class MainActivity extends BaseActivity
        implements DrawerLayout.DrawerListener, View.OnClickListener,
        RadioGroup.OnCheckedChangeListener, PayloadGenerator.OnDismissListener,
        CompoundButton.OnCheckedChangeListener, SkStatus.StateListener {

    private AlertDialog dialog;
    private static final String CHANNEL_URL = "https://t.me/AceInjectorVPN";
    private static final String CHAT_GROUP_URL = "https://t.me/alysium_updates"; // change this

    private static final String TAG = MainActivity.class.getSimpleName();
    private static final String UPDATE_VIEWS = "MainUpdate";
    public static final String OPEN_LOGS = "com.nusantara.injector:openLogs";
    private DrawerLog mDrawer;
    private LinearLayout view_all_layout;
    private PayloadGenerator paygen;
    private Settings mConfig;
    private Toolbar toolbar_main;
    private Handler mHandler;
    private LinearLayout cmodsniLayout;
    private LinearLayout ViewGone;
    private TextView cmodsniText;
    private LinearLayout mainLayout;
    private LinearLayout proxyInputLayout;
    private TextView proxyText;
    private RadioGroup metodoConexaoRadio;
    private androidx.cardview.widget.CardView payloadLayout;
    private TextInputEditText payloadEdit;
    private android.widget.CompoundButton customPayloadSwitch;
    private androidx.cardview.widget.CardView configMsgLayout;
    private TextView configMsgText;
    /** Config message without the countdown suffix (countdown is re-appended every tick). */
    private String mBaseConfigMsg = "";
    private final Handler mConfigHandler = new Handler();
    private final Runnable mConfigTick = new Runnable() {
        @Override
        public void run() {
            if (configMsgText == null || isFinishing()) {
                return;
            }
            String base = mBaseConfigMsg == null ? "" : mBaseConfigMsg;
            long exp = com.nusantara.injector.util.ConfigExpiry.expiryOf(MainActivity.this);
            if (exp <= 0) {
                configMsgText.setText(base.isEmpty() ? "" : Html.fromHtml(base));
                configMsgText.setVisibility(base.isEmpty() ? View.GONE : View.VISIBLE);
                return;
            }
            String suffix;
            if (com.nusantara.injector.util.ConfigExpiry.isExpired(MainActivity.this)) {
                suffix = "<font color='#ff5252'><b>CONFIG EXPIRED</b></font><br>";
            } else {
                suffix = "<br><br><font color='#5cf55d'><b>Expires in "
                        + com.nusantara.injector.util.ConfigExpiry
                                .countdown(exp - System.currentTimeMillis())
                        + "</b></font>";
            }
            configMsgText.setText(Html.fromHtml(suffix + base));
            configMsgText.setVisibility(View.VISIBLE);
            mConfigHandler.postDelayed(this, 1000);
        }
    };

    private void updateConfigCountdown() {
        mConfigHandler.removeCallbacks(mConfigTick);
        mConfigTick.run();
    }

    private LinearLayout payload_menu;
    private TextView activitymainTextView1;
    private LogsAdapter mLogAdapter;
    public FloatingActionButton starterButton;
    private LinearLayout connectButton;
    private TextView connectButtonText;
    private LinearLayout bannerAdContainer;
    private View freeTimeChip;
    private TextView freeTimeChipText;
    private String[] torrentList = new String[] {};
    private TextView MDevzIP;
    private TextView MDevzOperator;
    private TextView tvTraffic;
    private TrafficMonitor traffic;
    private boolean mUpdatingLayout;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mHandler = new Handler();
        mConfig = new Settings(this);
        mDrawer = new DrawerLog(this);
        paygen = new PayloadGenerator(this);
        StatsReporter.init(this);
        com.nusantara.injector.util.MonthlyWrapManager.maybeNotify(this);
        SharedPreferences prefs = getSharedPreferences(MainApp.PREFS_GERAL, Context.MODE_PRIVATE);
        Thread.setDefaultUncaughtExceptionHandler(new ExceptionHandler(this));
        boolean showFirstTime = prefs.getBoolean("connect_first_time", true);
        int lastVersion = prefs.getInt("last_version", 0);
        new TorrentDetection(this, torrentList).init();
        // se primeira vez
        if (showFirstTime) {
            SharedPreferences.Editor pEdit = prefs.edit();
            pEdit.putBoolean("connect_first_time", false);
            pEdit.apply();

            Settings.setDefaultConfig(this);

            showBoasVindas();
            dev();

            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(
                    "android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[] { "android.permission.POST_NOTIFICATIONS" }, 101);
            }
        }

        // Background alerts: ask for the notification permission again if it is
        // still missing (not only on the very first launch), and explain the
        // battery setting once on phones that stop background work.
        try {
            com.nusantara.injector.util.BackgroundAlerts.ensure(this);
        } catch (Throwable ignored) {
        }

        // Show the Telegram Announcement Dialog EVERY time the app opens
        // We use a slight delay so it doesn't overlap with the first-time welcome dialogs
        mHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!isFinishing()) {
                    showAnnouncementDialog();
                }
            }
        }, showFirstTime ? 1500 : 500); // Wait 1.5s if it's the first time, otherwise 0.5s

        try {
            int idAtual = ConfigParser.getBuildId(this);

            if (lastVersion < idAtual) {
                SharedPreferences.Editor pEdit = prefs.edit();
                pEdit.putInt("last_version", idAtual);
                pEdit.apply();

                // se estiver atualizando
                if (!showFirstTime) {
                    if (lastVersion <= 12) {
                        Settings.setDefaultConfig(this);
                        Settings.clearSettings(this);

                        Toast.makeText(this, "Settings have been cleaned to avoid bugs",
                                Toast.LENGTH_LONG).show();
                    }
                }

            }
        } catch (IOException e) {
        }

        // set layout
        doLayout();

        // verifica se existe algum problema

        // recebe local dados
        IntentFilter filter = new IntentFilter();
        filter.addAction(UPDATE_VIEWS);
        filter.addAction(OPEN_LOGS);

        LocalBroadcastManager.getInstance(this).registerReceiver(mActivityReceiver, filter);

        doUpdateLayout();

    }

    public void showServers(View v) {
        ServerList.show(this, new Runnable() {
            @Override
            public void run() {
                doUpdateLayout();
            }
        });
    }

    public void tunnelz(View v) {
        SharedPreferences prefs = mConfig.getPrefsPrivate();
        boolean isRunning = SkStatus.isTunnelActive();
        if (!isRunning) {
            if (!prefs.getBoolean(Settings.CONFIG_PROTEGER_KEY, false)) {
                startActivity(new Intent(this, TunnelActivity.class));
            }
        }
    }

    /*
     * public void rateApp(View view) { try { Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse( "https://ace-injector-ssh-v2r-dns-proxy-vpn.en.uptodown.com/android#rating")); startActivity(intent); } catch (Exception e) { e.printStackTrace(); } }
     */

    /*
     * public void reportBug(View view) { try { Intent intent = new Intent(MainActivity.this, AspireAiChatActivity.class); startActivity(intent); } catch (Exception e) { e.printStackTrace(); } }
     */

    public void hype(View v) {
        SharedPreferences mPrefs = mConfig.getPrefsPrivate();
        int tunnelType = mPrefs.getInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_DIRECT);

        if (tunnelType == Settings.bTUNNEL_TYPE_SLOWDNS) {
            Intent intent2 = new Intent(MainActivity.this, ConfigGeralActivity.class);
            intent2.setAction(ConfigGeralActivity.OPEN_SETTINGS_DNS);
            intent2.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent2);
        } else {
            Intent intent2 = new Intent(MainActivity.this, ConfigGeralActivity.class);
            intent2.setAction(ConfigGeralActivity.OPEN_SETTINGS_SSH);
            intent2.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent2);
        }
    }

    public void logs(View v) {
        Intent intentLogs = new Intent(MainActivity.this, MainLogger.class);
        startActivity(intentLogs);
    }

    // payloadku()/hostcheck() removed: they were dead code that started
    // PayloadGenerator (a RelativeLayout view, not an activity) which would
    // crash with ClassCastException if ever invoked.

    private void checkNetwork() {
        ConnectivityManager connManager = (ConnectivityManager) getSystemService(
                Context.CONNECTIVITY_SERVICE);
        NetworkInfo mWifi = connManager.getNetworkInfo(ConnectivityManager.TYPE_WIFI);
        NetworkInfo mMobile = connManager.getNetworkInfo(ConnectivityManager.TYPE_MOBILE);

        if (mWifi.isConnected()) {
            MDevzIP.setText("IP Local : " + TunnelUtils.getLocalIpAddress());

        } else if (mMobile.isConnected()) {

            MDevzIP.setText("IP Local : " + TunnelUtils.getLocalIpAddress());

        } else {
            MDevzIP.setText("NO CONNECTION");

        }
    }

    private MDevz.OnNavigationItemSelectedListener mOnNavigationItemSelectedListener = new MDevz.OnNavigationItemSelectedListener() {
        @Override
        public boolean onNavigationItemSelected(@NonNull MenuItem item) {
            Animation anim = AnimationUtils.loadAnimation(MainActivity.this, R.animator.pop_in);

            switch (item.getItemId()) {

                default:
                    // Snackbar.make(tabs, "Coming Soon! 😂", 0).show();
                    return true;

            }

        }

    };

    /**
     * Layout
     */

    public static boolean isOriginalPackage(android.content.Context context) {
        CharSequence label = context.getPackageManager()
                .getApplicationLabel(context.getApplicationInfo());
        return label != null && label.toString().equals(ToxicDeeModder.appname)
                && context.getPackageName().equals(ToxicDeeModder.pkg);
    }

    public static void enforceOriginalPackage(android.content.Context context) {
        if (!isOriginalPackage(context)) {
            throw new IllegalStateException("Application package/name validation failed");
        }
    }

    private void ACEInjectorAntiMod() {
        if (!isOriginalPackage(this)) {
            AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.AppAlertDialog);
            builder.setTitle(Html.fromHtml("<b>App Modified<b>"));
            builder.setMessage(
                    Html.fromHtml("Please Install Original App From Our Telegram Channel"));
            builder.setCancelable(false);
            builder.setPositiveButton("Exit", new DialogInterface.OnClickListener() {

                @Override
                public void onClick(DialogInterface p1, int p2) {
                    // TODO: Implement this method
                    if (android.os.Build.VERSION.SDK_INT >= 21) {
                        finishAndRemoveTask();
                    } else {
                        android.os.Process.killProcess(android.os.Process.myPid());
                    }
                    System.exit(0);

                }
            });
            builder.show();

            throw new IllegalStateException("Application package/name validation failed");
        }
    }

    protected void showAnnouncementDialog() {

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(R.layout.dialog_telegram_promo).create();

        dialog.show();

        if (dialog.getWindow() != null) {

            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);

            WindowManager.LayoutParams params = dialog.getWindow().getAttributes();

            params.width = (int) (280 * getResources().getDisplayMetrics().density);

            params.height = WindowManager.LayoutParams.WRAP_CONTENT;

            params.dimAmount = 0.55f;

            dialog.getWindow().setAttributes(params);
        }

        TextView btnOfficial = (TextView) dialog.findViewById(R.id.btn_official_channel);

        TextView btnChat = (TextView) dialog.findViewById(R.id.btn_chat_group);

        TextView btnLater = (TextView) dialog.findViewById(R.id.btn_later);

        if (btnOfficial != null) {
            btnOfficial.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {

                    try {
                        Intent intent = new Intent(Intent.ACTION_VIEW,
                                Uri.parse("https://t.me/AceInjectorVPN"));

                        startActivity(intent);

                    } catch (Exception e) {
                        Toast.makeText(MainActivity.this, "Unable to open Telegram",
                                Toast.LENGTH_SHORT).show();
                    }

                    dialog.dismiss();
                }
            });
        }

        if (btnChat != null) {
            btnChat.setOnClickListener(new View.OnClickListener() {

                @Override
                public void onClick(View v) {

                    try {
                        Intent intent = new Intent(Intent.ACTION_VIEW,
                                Uri.parse("https://t.me/AceInjectorChats"));

                        startActivity(intent);

                    } catch (Exception e) {
                        Toast.makeText(MainActivity.this, "Unable to open Telegram",
                                Toast.LENGTH_SHORT).show();
                    }

                    dialog.dismiss();
                }
            });
        }

        if (btnLater != null) {
            btnLater.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialog.dismiss();
                }
            });
        }

    }

    private void doLayout() {
        setContentView(R.layout.activity_main_drawer);
        final SharedPreferences mPref = PreferenceManager.getDefaultSharedPreferences(this);
        toolbar_main = (Toolbar) findViewById(R.id.toolbar_main);
        setSupportActionBar(toolbar_main);
        // Main app bar is dark/brand-coloured: keep every navigation and action
        // glyph readable instead of inheriting the legacy black tint.
        toolbar_main.setTitleTextColor(ContextCompat.getColor(this, R.color.white));
        toolbar_main.setSubtitleTextColor(ContextCompat.getColor(this, R.color.white));
        if (toolbar_main.getNavigationIcon() != null) {
            android.graphics.drawable.Drawable nav = toolbar_main.getNavigationIcon().mutate();
            androidx.core.graphics.drawable.DrawableCompat.setTint(nav,
                    ContextCompat.getColor(this, R.color.white));
            toolbar_main.setNavigationIcon(nav);
        }
        mDrawer.setDrawer(this);
        ACEInjectorAntiMod();

        try {
            startService(new Intent(this, com.nusantara.injector.util.UpdateCheckService.class));
        } catch (Exception ignored) {
        }

        // Operator View
        TelephonyManager telephonyManager = ((TelephonyManager) getApplicationContext()
                .getSystemService(Context.TELEPHONY_SERVICE));
        String simOperatorName = telephonyManager.getSimOperatorName();
        String RegionSim = telephonyManager.getSimCountryIso();
        MDevzOperator = (TextView) findViewById(R.id.MDevzOperator);
        MDevzOperator.setText(simOperatorName + " ( " + RegionSim.toUpperCase() + " ) ");

        // Permission Storage
        int permissionCheck = ContextCompat.checkSelfPermission(this,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE);
        if (permissionCheck != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[] { Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE },
                    101);
        }

        // Request notification permission for Android 13+
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(
                    Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[] { Manifest.permission.POST_NOTIFICATIONS }, 101);
            }
        }
        VersionChecker.check(this); // silent check
        UpdateCheckService.schedule(this); // schedule background like WhatsApp

        // Logs Adapter
        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        mLogAdapter = new LogsAdapter(layoutManager, this);
        mLogAdapter.scrollToLastPosition();
        mainLayout = (LinearLayout) findViewById(R.id.activity_mainLinearLayout);

        // Curve Bottom View
        MDevz curvedBottomNavigationView = (MDevz) findViewById(R.id.MdevzInBoottom);
        tvTraffic = (TextView) findViewById(R.id.tv_traffic);
        traffic = new TrafficMonitor(new TrafficMonitor.Listener() {
            @Override
            public void onUpdate(String downTotal, String upTotal, String downSpeed,
                    String upSpeed) {
                tvTraffic.setText("↓ " + downTotal + " (" + downSpeed + ")    ↑ " + upTotal + " ("
                        + upSpeed + ")");
            }
        });
        curvedBottomNavigationView
                .setOnNavigationItemSelectedListener(mOnNavigationItemSelectedListener);
        MDevzIP = (TextView) findViewById(R.id.MDevzIP);

        starterButton = (FloatingActionButton) findViewById(R.id.activity_starterButtonMain);
        connectButton = (LinearLayout) findViewById(R.id.activity_mainConnectButton);
        connectButtonText = (TextView) findViewById(R.id.activity_mainConnectButtonText);
        bannerAdContainer = (LinearLayout) findViewById(R.id.bannerAdContainer);

        // Banner ad below the Logs button (same Supabase ad as the dialog;
        // only loads with internet/VPN, cached for offline afterwards)
        BannerAd.attach(this, bannerAdContainer);

        // Free-plan countdown chip: hidden for premium, opens the reward sheet when tapped
        freeTimeChip = findViewById(R.id.freeTimeChip);
        freeTimeChipText = (TextView) findViewById(R.id.freeTimeChipText);
        freeTimeChip.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!AccountManager.isPremium(MainActivity.this)) {
                    PremiumGate.showTimeUp(MainActivity.this,
                            () -> runOnUiThread(MainActivity.this::updateFreeTimeChip));
                }
            }
        });
        updateFreeTimeChip();

        connectButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                doSaveData();
                startOrStopTunnel(MainActivity.this);
            }
        });

        view_all_layout = (LinearLayout) findViewById(R.id.view_all_layout);
        payload_menu = (LinearLayout) findViewById(R.id.payload_menu);
        proxyInputLayout = (LinearLayout) findViewById(R.id.activity_mainInputProxyLayout);
        proxyText = (TextView) findViewById(R.id.activity_mainProxyText);
        activitymainTextView1 = (TextView) findViewById(R.id.activitymainTextView1);
        ViewGone = (LinearLayout) findViewById(R.id.ViewGone);

        // Custom SNI Layout
        cmodsniLayout = (LinearLayout) findViewById(R.id.cmods_snilayout);
        cmodsniText = (TextView) findViewById(R.id.cmods_snitext);
        cmodsniText.setText(mConfig.getPrivString(Settings.CUSTOM_SNI));
        cmodsniLayout.setOnClickListener(new OnClickListener() {
            SharedPreferences prefs = mConfig.getPrefsPrivate();

            @Override
            public void onClick(View p1) {
                if (!prefs.getBoolean(Settings.CONFIG_PROTEGER_KEY, false)) {
                    doSaveData();

                    DialogFragment fragSni = new CustomSniFragments();
                    fragSni.show(getSupportFragmentManager(), "customSni");
                }
            }

        });

        metodoConexaoRadio = (RadioGroup) findViewById(R.id.activity_mainMetodoConexaoRadio);
        customPayloadSwitch = (android.widget.CompoundButton) findViewById(R.id.activity_mainCustomPayloadSwitch);

        starterButton.setOnClickListener(this);
        proxyInputLayout.setOnClickListener(this);
        payloadLayout = (androidx.cardview.widget.CardView) findViewById(
                R.id.activity_mainInputPayloadLinearLayout);
        payloadEdit = (TextInputEditText) findViewById(R.id.activity_mainInputPayloadEditText);
        configMsgLayout = (androidx.cardview.widget.CardView) findViewById(
                R.id.activity_mainMensagemConfigLinearLayout);
        configMsgText = (TextView) findViewById(R.id.activity_mainMensagemConfigTextView);

        // fix bugs
        if (mConfig.getPrefsPrivate().getBoolean(Settings.CONFIG_PROTEGER_KEY, false)) {

        } else {
            payloadEdit.setText(mConfig.getPrivString(Settings.CUSTOM_PAYLOAD_KEY));
        }

        metodoConexaoRadio.setOnCheckedChangeListener(this);
        customPayloadSwitch.setOnCheckedChangeListener(this);
        LauncherAd.showOnLaunch(this, new Runnable() {
            @Override
            public void run() {
                StatsReporter.askIfNeeded(MainActivity.this);
            }
        });

    }

    private void generator() {

        PayloadGenerator gen = new PayloadGenerator(this);
        gen.setDismissListener(this);
        dialog = new AlertDialog.Builder(this).create();
        dialog.setView(gen);
        dialog.show();

    }

    @Override
    public void onDismiss(String payload) {
        payloadEdit.setText(payload);
        Toast.makeText(this, "Payload successfuly generated.", Toast.LENGTH_SHORT).show();
        dialog.dismiss();
        // TODO: Implement this method
    }

    private void adsPopUp() {

    }

    private void refreshServerCard() {
        try {
            TextView sub = (TextView) findViewById(R.id.serverCardSub);
            if (sub == null) return;
            String n = ServerList.selectedName(this);
            sub.setText(n.isEmpty() ? "Tap to choose a server. No file needed."
                    : "Selected: " + n);
        } catch (Throwable ignored) {
        }
    }

    private void doUpdateLayout() {
        refreshServerCard();
        SharedPreferences prefs = mConfig.getPrefsPrivate();
        final SharedPreferences mPref = PreferenceManager.getDefaultSharedPreferences(this);
        boolean isRunning = SkStatus.isTunnelActive();
        int tunnelType = prefs.getInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_SSLTUNNEL);

        mUpdatingLayout = true;
        try {
            applyTunnelLayout(prefs, isRunning, tunnelType);
        } finally {
            mUpdatingLayout = false;
        }
    }

    private void applyTunnelLayout(SharedPreferences prefs, boolean isRunning, int tunnelType) {
        setStarterButton(starterButton, this);
        updateConnectButton();
        setPayloadSwitch(tunnelType, !prefs.getBoolean(Settings.PROXY_USAR_DEFAULT_PAYLOAD, true));

        String proxyStr = getText(R.string.def_value).toString();

        if (prefs.getBoolean(Settings.CONFIG_PROTEGER_KEY, false)) {
            proxyStr = "*******";
            proxyInputLayout.setEnabled(false);
            customPayloadSwitch.setEnabled(false);
            payloadLayout.setVisibility(View.VISIBLE);
            payloadLayout.setEnabled(false);
            payloadEdit.setText("Locked");
        } else {
            String proxy = mConfig.getPrivString(Settings.PROXY_IP_KEY);

            if (proxy != null && !proxy.isEmpty())
                proxyStr = String.format("%s:%s", proxy,
                        mConfig.getPrivString(Settings.PROXY_PORTA_KEY));
            proxyInputLayout.setEnabled(!isRunning);
        }

        proxyText.setText(proxyStr);
        String sniStr = getText(R.string.ssl_value).toString();

        if (prefs.getBoolean(Settings.CONFIG_PROTEGER_KEY, false)) {
            sniStr = "*******";
            cmodsniLayout.setEnabled(false);
            payloadLayout.setVisibility(View.VISIBLE);
            payloadLayout.setEnabled(false);
            customPayloadSwitch.setEnabled(false);
            payloadEdit.setText("Locked");
        } else {
            String sni = mConfig.getPrivString(Settings.CUSTOM_SNI);

            if (sni != null && !sni.isEmpty())
                sniStr = String.format(mConfig.getPrivString(Settings.CUSTOM_SNI));
            cmodsniLayout.setEnabled(!isRunning);
        }

        cmodsniText.setText(sniStr);

        SharedPreferences.Editor edit = mConfig.getPrefsPrivate().edit();

        switch (tunnelType) {
            case Settings.bTUNNEL_TYPE_SSH_DIRECT:
                ((AppCompatRadioButton) findViewById(R.id.activity_mainSSHDirectRadioButton))
                        .setChecked(true);
                activitymainTextView1.setText(getString(R.string.direct));
                // edit.putInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_DIRECT);
                proxyInputLayout.setVisibility(View.GONE);
                payloadLayout.setVisibility(View.VISIBLE);
                ViewGone.setVisibility(View.GONE);
                cmodsniLayout.setVisibility(View.GONE);
                customPayloadSwitch.setClickable(true);
                payload_menu.setVisibility(View.VISIBLE);
                customPayloadSwitch.setVisibility(View.VISIBLE);
                break;

            case Settings.bTUNNEL_TYPE_SSH_PROXY:
                ((AppCompatRadioButton) findViewById(R.id.activity_mainSSHProxyRadioButton))
                        .setChecked(true);
                activitymainTextView1.setText(getString(R.string.http));
                proxyInputLayout.setVisibility(View.VISIBLE);
                payloadLayout.setVisibility(View.VISIBLE);
                ViewGone.setVisibility(View.GONE);
                cmodsniLayout.setVisibility(View.GONE);
                customPayloadSwitch.setClickable(true);
                payload_menu.setVisibility(View.VISIBLE);
                customPayloadSwitch.setVisibility(View.VISIBLE);
                break;
            case Settings.bTUNNEL_TYPE_SSH_SSLTUNNEL:
                ((AppCompatRadioButton) findViewById(R.id.activity_mainSSLProxyRadioButton))
                        .setChecked(true);
                activitymainTextView1.setText(getString(R.string.ssl));
                customPayloadSwitch.setClickable(false);
                customPayloadSwitch.setChecked(false);
                proxyInputLayout.setVisibility(View.GONE);
                payloadLayout.setVisibility(View.VISIBLE);
                ViewGone.setVisibility(View.VISIBLE);
                payload_menu.setVisibility(View.GONE);
                cmodsniLayout.setVisibility(View.VISIBLE);
                customPayloadSwitch.setVisibility(View.GONE);
                break;
            case Settings.bTUNNEL_TYPE_SSH_SNI:
                // Do NOT check the SSL radio. That used to fire onCheckedChanged and
                // overwrite TUNNELTYPE_KEY back to SSL Stunnel, so SSH SNI never stuck.
                if (metodoConexaoRadio != null) {
                    metodoConexaoRadio.clearCheck();
                }
                activitymainTextView1.setText("SSH SNI");
                customPayloadSwitch.setClickable(false);
                customPayloadSwitch.setChecked(false);
                proxyInputLayout.setVisibility(View.GONE);
                payloadLayout.setVisibility(View.VISIBLE);
                ViewGone.setVisibility(View.VISIBLE);
                payload_menu.setVisibility(View.GONE);
                cmodsniLayout.setVisibility(View.VISIBLE);
                customPayloadSwitch.setVisibility(View.GONE);
                break;
            case Settings.bTUNNEL_TYPE_SSH_UDPGW:
                if (metodoConexaoRadio != null) {
                    metodoConexaoRadio.clearCheck();
                }
                activitymainTextView1.setText("SSH UDP (UDPGW)");
                proxyInputLayout.setVisibility(View.GONE);
                payloadLayout.setVisibility(View.GONE);
                ViewGone.setVisibility(View.GONE);
                cmodsniLayout.setVisibility(View.GONE);
                break;
            case Settings.bTUNNEL_TYPE_HYSTERIA2:
                if (metodoConexaoRadio != null) {
                    metodoConexaoRadio.clearCheck();
                }
                activitymainTextView1.setText("Hysteria 2 (UDP)");
                customPayloadSwitch.setClickable(false);
                customPayloadSwitch.setChecked(false);
                proxyInputLayout.setVisibility(View.GONE);
                payloadLayout.setVisibility(View.GONE);
                ViewGone.setVisibility(View.GONE);
                cmodsniLayout.setVisibility(View.GONE);
                payload_menu.setVisibility(View.GONE);
                customPayloadSwitch.setVisibility(View.GONE);
                break;
            case Settings.bTUNNEL_TYPE_V2RAY:
                // Same idea as SSH SNI: no radio of its own on this screen, so clear
                // the group (guarded by mUpdatingLayout) and show the real method name
                // instead of whatever SSL/TLS text was left over.
                if (metodoConexaoRadio != null) {
                    metodoConexaoRadio.clearCheck();
                }
                activitymainTextView1.setText("V2Ray / Xray");
                customPayloadSwitch.setClickable(false);
                customPayloadSwitch.setChecked(false);
                proxyInputLayout.setVisibility(View.GONE);
                payloadLayout.setVisibility(View.GONE);
                ViewGone.setVisibility(View.GONE);
                cmodsniLayout.setVisibility(View.GONE);
                payload_menu.setVisibility(View.GONE);
                customPayloadSwitch.setVisibility(View.GONE);
                break;
            case Settings.bTUNNEL_TYPE_PAY_SSL:
                ((AppCompatRadioButton) findViewById(R.id.activity_mainSSLPayloadRadioButton))
                        .setChecked(true);
                activitymainTextView1.setText(getString(R.string.sslpayload));
                proxyInputLayout.setVisibility(View.GONE);
                payloadLayout.setVisibility(View.VISIBLE);
                ViewGone.setVisibility(View.VISIBLE);
                cmodsniLayout.setVisibility(View.VISIBLE);
                payload_menu.setVisibility(View.VISIBLE);
                customPayloadSwitch.setClickable(true);
                customPayloadSwitch.setVisibility(View.VISIBLE);
                break;

            case Settings.bTUNNEL_TYPE_SLOWDNS:
                edit.putInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SLOWDNS).apply();
                final SharedPreferences slowprefs = mConfig.getPrefsPrivate();
                final String chave = slowprefs.getString(Settings.CHAVE_KEY, "chaveKey");
                final String nameserver = slowprefs.getString(Settings.NAMESERVER_KEY,
                        "serverNameKey");
                final String dns = slowprefs.getString(Settings.DNS_KEY, "dnsKey");
                slowprefs.getString(Settings.CHAVE_KEY, chave);
                slowprefs.getString(Settings.NAMESERVER_KEY, nameserver);
                slowprefs.getString(Settings.DNS_KEY, dns);
                activitymainTextView1.setText(getString(R.string.slowdns));
                view_all_layout.setEnabled(false);
                proxyInputLayout.setVisibility(View.GONE);
                payloadLayout.setVisibility(View.GONE);
                ViewGone.setVisibility(View.GONE);
                cmodsniLayout.setVisibility(View.GONE);
                payload_menu.setVisibility(View.GONE);
                customPayloadSwitch.setClickable(false);
                customPayloadSwitch.setVisibility(View.GONE);
                break;

            case Settings.bTUNNEL_TYPE_SSL_RP:
                edit.putInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSL_RP);
                activitymainTextView1.setText(getString(R.string.sslrp));
                proxyInputLayout.setVisibility(View.VISIBLE);
                payloadLayout.setVisibility(View.VISIBLE);
                ViewGone.setVisibility(View.VISIBLE);
                cmodsniLayout.setVisibility(View.VISIBLE);
                payload_menu.setVisibility(View.VISIBLE);
                customPayloadSwitch.setClickable(true);
                customPayloadSwitch.setVisibility(View.VISIBLE);
                break;

            // Pure-Java methods use only their own direct transport settings. Their
            // server, TLS, and WebSocket fields live in TunnelActivity.
        }

        int msgVisibility = View.GONE;
        int loginVisibility = View.GONE;
        String msgText = "";
        boolean enabled_radio = !isRunning;

        if (prefs.getBoolean(Settings.CONFIG_PROTEGER_KEY, false)) {
            // A protected import is connect-only. Do not expose or allow changing
            // the selected method through the radio group.
            enabled_radio = false;

            String msg = mConfig.getPrivString(Settings.CONFIG_MENSAGEM_KEY);
            if (!msg.isEmpty()) {
                msgText = msg.replace("\n", "<br/>");
                msgVisibility = View.VISIBLE;
            }

            boolean pureMethod = tunnelType == Settings.bTUNNEL_TYPE_SSH_SNI
                    || tunnelType == Settings.bTUNNEL_TYPE_V2RAY
                    || tunnelType == Settings.bTUNNEL_TYPE_HYSTERIA2;
            if (!pureMethod && (mConfig.getPrivString(Settings.PROXY_IP_KEY).isEmpty()
                    || mConfig.getPrivString(Settings.PROXY_PORTA_KEY).isEmpty())) {
                enabled_radio = false;
            }
        }

        mBaseConfigMsg = msgText;
        configMsgText.setText(mBaseConfigMsg.isEmpty() ? "" : Html.fromHtml(mBaseConfigMsg));
        configMsgLayout.setVisibility(msgVisibility);

        // desativa/ativa radio group
        for (int i = 0; i < metodoConexaoRadio.getChildCount(); i++) {
            metodoConexaoRadio.getChildAt(i).setEnabled(enabled_radio);
        }
    }

    private synchronized void doSaveData() {
        SharedPreferences prefs = mConfig.getPrefsPrivate();
        SharedPreferences.Editor edit = prefs.edit();

        if (mainLayout != null && !isFinishing())
            mainLayout.requestFocus();

        if (prefs.getBoolean(Settings.CONFIG_PROTEGER_KEY, false)) {
            // Never write even derived connection values back into a locked config.
            edit.apply();
            return;
        }

        if (payloadEdit != null && !prefs.getBoolean(Settings.PROXY_USAR_DEFAULT_PAYLOAD, true)) {
            edit.putString(Settings.CUSTOM_PAYLOAD_KEY, payloadEdit.getText().toString());
        }
        int tunnelType = prefs.getInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_DIRECT);
        if (tunnelType == Settings.bTUNNEL_TYPE_SLOWDNS) {
            edit.putString(Settings.SERVIDOR_KEY, "127.0.0.1");
            edit.putString(Settings.SERVIDOR_PORTA_KEY, "2222");

        }

        edit.apply();
    }

    /**
     * Tunnel SSH
     */

    public void startOrStopTunnel(Activity activity) {
        if (SkStatus.isTunnelActive()) {
            StatsReporter.markUserStop();
            com.nusantara.injector.util.KillSwitchManager.markUserStop();
            TunnelManagerHelper.stopSocksHttp(activity);
        } else {
            if (!ConnectionTimeManager.canConnect(activity)) {
                PremiumGate.showTimeUp(activity,
                        () -> runOnUiThread(this::updateFreeTimeChip));
                return;
            }
            // device limit unresolved (signed-in): show the management sheet
            if (getSharedPreferences("ace_features", MODE_PRIVATE)
                    .getBoolean("devices_limit_pending", false)) {
                com.nusantara.injector.util.DeviceRegistry.showLimitSheet(activity);
                return;
            }
            // premium network auto-pick: pick the suggested server for this SIM
            // network when the user hasn't chosen one themselves
            try {
                String applied = com.nusantara.injector.util.NetworkAutoPick
                        .autoApply(activity, activity);
                if (applied != null) {
                    Toast.makeText(activity, getString(
                            vpn.aceinjector.by.toxicdeemodder.R.string.srv_auto_pick_done, applied),
                            Toast.LENGTH_LONG).show();
                }
            } catch (Throwable ignored) {
            }
            // oculta teclado se vísivel, tá com bug, tela verde
            // Utils.hideKeyboard(activity
            Settings config = new Settings(activity);

            Intent intent = new Intent(activity, LaunchVpn.class);
            intent.setAction(Intent.ACTION_MAIN);

            if (config.getHideLog()) {
                intent.putExtra(LaunchVpn.EXTRA_HIDELOG, true);
            }

            activity.startActivity(intent);
        }
    }

    /** Shows the free countdown chip; hidden completely for premium members. */
    private void updateFreeTimeChip() {
        if (freeTimeChip == null) return;
        if (AccountManager.isPremium(this)) {
            freeTimeChip.setVisibility(View.GONE);
            return;
        }
        freeTimeChip.setVisibility(View.VISIBLE);
        freeTimeChipText.setText(ConnectionTimeManager.label(this));
    }

    private void setPayloadSwitch(int tunnelType, boolean isCustomPayload) {
        SharedPreferences prefs = mConfig.getPrefsPrivate();

        boolean isRunning = SkStatus.isTunnelActive();

        customPayloadSwitch.setChecked(isCustomPayload);

        if (prefs.getBoolean(Settings.CONFIG_PROTEGER_KEY, false)) {
            payloadEdit.setEnabled(false);

            if (mConfig.getPrivString(Settings.CUSTOM_PAYLOAD_KEY).isEmpty()) {
                customPayloadSwitch.setEnabled(false);
            } else {
                customPayloadSwitch.setEnabled(!isRunning);
            }

            if (!isCustomPayload && tunnelType == Settings.bTUNNEL_TYPE_SSH_PROXY)
                payloadEdit.setText(Settings.PAYLOAD_DEFAULT);
            else
                payloadEdit.setText("*******");
        } else {
            customPayloadSwitch.setEnabled(!isRunning);

            if (isCustomPayload) {
                payloadEdit.setText(mConfig.getPrivString(Settings.CUSTOM_PAYLOAD_KEY));
                payloadEdit.setEnabled(!isRunning);
            } else if (tunnelType == Settings.bTUNNEL_TYPE_SSH_PROXY) {
                payloadEdit.setText(Settings.PAYLOAD_DEFAULT);
                payloadEdit.setEnabled(false);
            } else if (tunnelType == Settings.bTUNNEL_TYPE_SSH_DIRECT) {
                payloadEdit.setText(Settings.PAYLOAD_DEFAULT);
                payloadEdit.setEnabled(false);
            } else if (tunnelType == Settings.bTUNNEL_TYPE_PAY_SSL) {
                payloadEdit.setText(Settings.PAYLOAD_DEFAULT);
                payloadEdit.setEnabled(false);
            } else if (tunnelType == Settings.bTUNNEL_TYPE_SSL_RP) {
                payloadEdit.setText(Settings.PAYLOAD_DEFAULT);
                payloadEdit.setEnabled(false);
            }
        }

        if (isCustomPayload || tunnelType == Settings.bTUNNEL_TYPE_SSH_PROXY) {
            payloadLayout.setVisibility(View.VISIBLE);
        } else if (isCustomPayload || tunnelType == Settings.bTUNNEL_TYPE_SSH_DIRECT) {
            payloadLayout.setVisibility(View.VISIBLE);
        } else if (isCustomPayload || tunnelType == Settings.bTUNNEL_TYPE_PAY_SSL) {
            payloadLayout.setVisibility(View.VISIBLE);
        } else if (isCustomPayload || tunnelType == Settings.bTUNNEL_TYPE_SSL_RP) {
            payloadLayout.setVisibility(View.VISIBLE);
        } else {
            payloadLayout.setVisibility(View.GONE);
        }
    }

    /** Big home-screen CONNECT/DISCONNECT button (kept next to the round one). */
    private void updateConnectButton() {
        if (connectButton == null || connectButtonText == null) {
            return;
        }
        String state = SkStatus.getLastState();
        boolean isRunning = SkStatus.isTunnelActive();
        SharedPreferences prefsPrivate = new Settings(this).getPrefsPrivate();

        int bgRes;
        String label;
        boolean enabled;

        if (ConfigParser.isValidadeExpirou(prefsPrivate.getLong(Settings.CONFIG_VALIDADE_KEY, 0))) {
            label = "CONFIG EXPIRED";
            bgRes = R.drawable.button_red;
            enabled = false;
        } else if (SkStatus.SSH_INICIANDO.equals(state)) {
            label = "CONNECTING...";
            bgRes = R.drawable.button_blue;
            enabled = false;
        } else if (SkStatus.SSH_PARANDO.equals(state)) {
            label = "DISCONNECTING...";
            bgRes = R.drawable.button_blue;
            enabled = false;
        } else if (isRunning) {
            label = "DISCONNECT";
            bgRes = R.drawable.button_red;
            enabled = true;
        } else {
            label = "CONNECT";
            bgRes = R.drawable.button_blue;
            enabled = true;
        }

        connectButtonText.setText(label);
        connectButton.setBackgroundResource(bgRes);
        connectButton.setEnabled(enabled);
        connectButton.setAlpha(enabled ? 1f : 0.6f);
    }

    public void setStarterButton(FloatingActionButton starterButton, Activity activity) {
        String state = SkStatus.getLastState();
        boolean isRunning = SkStatus.isTunnelActive();

        if (starterButton != null) {
            int resId;

            SharedPreferences prefsPrivate = new Settings(activity).getPrefsPrivate();

            if (ConfigParser
                    .isValidadeExpirou(prefsPrivate.getLong(Settings.CONFIG_VALIDADE_KEY, 0))) {
                resId = R.string.expired;
                starterButton.setEnabled(false);
                starterButton.setImageDrawable(
                        ContextCompat.getDrawable(MainActivity.this, R.drawable.ic_play));

                if (isRunning) {
                    startOrStopTunnel(activity);
                }
            } else if (prefsPrivate.getBoolean(Settings.BLOQUEAR_ROOT_KEY, false)
                    && ConfigParser.isDeviceRooted(activity)) {
                resId = R.string.blocked;
                starterButton.setEnabled(false);

                Toast.makeText(activity, R.string.error_root_detected, Toast.LENGTH_SHORT).show();

                if (isRunning) {
                    startOrStopTunnel(activity);
                }
            } else if (SkStatus.SSH_INICIANDO.equals(state)) {
                resId = R.string.stop;
                starterButton.setEnabled(false);
                Intent intent1 = new Intent(MainActivity.this, MainLogger.class);
                startActivity(intent1);
            } else if (SkStatus.SSH_PARANDO.equals(state)) {
                resId = R.string.state_stopping;
                starterButton.setEnabled(false);

                // stopdns();

            } else {
                resId = isRunning ? R.string.stop : R.string.start;
                starterButton.setEnabled(true);

            }

            // starterButton.setText(resId);
        }
    }

    private Context getActivity() {
        return null;
    }

    @Override
    public void onPostCreate(Bundle savedInstanceState, PersistableBundle persistentState) {
        super.onPostCreate(savedInstanceState, persistentState);

    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

    }

    private boolean isMostrarSenha = false;

    @Override
    public void onClick(View p1) {
        SharedPreferences prefs = mConfig.getPrefsPrivate();

        switch (p1.getId()) {
            case R.id.activity_starterButtonMain:
                doSaveData();
                startOrStopTunnel(this);
                break;

            case R.id.activity_mainInputProxyLayout:
                if (!prefs.getBoolean(Settings.CONFIG_PROTEGER_KEY, false)) {
                    doSaveData();

                    DialogFragment fragProxy = new ProxyRemoteDialogFragment();
                    fragProxy.show(getSupportFragmentManager(), "proxyDialog");
                }
                break;

        }
    }

    @Override
    public void onCheckedChanged(RadioGroup p1, int p2) {
        if (mUpdatingLayout) {
            return;
        }

        if (mConfig.getPrefsPrivate().getBoolean(Settings.CONFIG_PROTEGER_KEY, false)) {
            doUpdateLayout();
            return;
        }

        if (p2 == -1) {
            return;
        }

        SharedPreferences.Editor edit = mConfig.getPrefsPrivate().edit();

        switch (p1.getCheckedRadioButtonId()) {
            case R.id.activity_mainSSHDirectRadioButton:
                edit.putInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_DIRECT);
                proxyInputLayout.setVisibility(View.GONE);
                payloadLayout.setVisibility(View.VISIBLE);
                ViewGone.setVisibility(View.GONE);
                cmodsniLayout.setVisibility(View.GONE);
                customPayloadSwitch.setClickable(true);
                payload_menu.setVisibility(View.VISIBLE);
                customPayloadSwitch.setVisibility(View.VISIBLE);
                // activitymainTextView1.setText("SSH DIRECT");
                break;

            case R.id.activity_mainSSHProxyRadioButton:
                edit.putInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_PROXY);
                proxyInputLayout.setVisibility(View.VISIBLE);
                payloadLayout.setVisibility(View.VISIBLE);
                ViewGone.setVisibility(View.GONE);
                cmodsniLayout.setVisibility(View.GONE);
                customPayloadSwitch.setClickable(true);
                payload_menu.setVisibility(View.VISIBLE);
                customPayloadSwitch.setVisibility(View.VISIBLE);
                // activitymainTextView1.setText("SSH + HTTP PROXY");
                break;
            case R.id.activity_mainSSLProxyRadioButton:
                edit.putInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_SSLTUNNEL);
                edit.putBoolean(Settings.PROXY_USAR_DEFAULT_PAYLOAD, true).apply();
                customPayloadSwitch.setClickable(false);
                customPayloadSwitch.setChecked(false);
                proxyInputLayout.setVisibility(View.GONE);
                payloadLayout.setVisibility(View.VISIBLE);
                ViewGone.setVisibility(View.VISIBLE);
                payload_menu.setVisibility(View.GONE);
                cmodsniLayout.setVisibility(View.VISIBLE);
                customPayloadSwitch.setVisibility(View.GONE);
                // activitymainTextView1.setText("SSL/TLS");
                break;
            case R.id.activity_mainSSLPayloadRadioButton:
                edit.putInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_PAY_SSL);
                proxyInputLayout.setVisibility(View.GONE);
                payloadLayout.setVisibility(View.VISIBLE);
                ViewGone.setVisibility(View.VISIBLE);
                cmodsniLayout.setVisibility(View.VISIBLE);
                payload_menu.setVisibility(View.VISIBLE);
                customPayloadSwitch.setClickable(true);
                customPayloadSwitch.setVisibility(View.VISIBLE);
                // activitymainTextView1.setText("SSL + HTTP PAYLOAD");
                break;
        }

        edit.apply();

        doSaveData();
        doUpdateLayout();
    }

    @Override
    public void onCheckedChanged(CompoundButton p1, boolean p2) {
        SharedPreferences prefs = mConfig.getPrefsPrivate();
        SharedPreferences.Editor edit = prefs.edit();

        switch (p1.getId()) {
            case R.id.activity_mainCustomPayloadSwitch:
                edit.putBoolean(Settings.PROXY_USAR_DEFAULT_PAYLOAD, !p2);
                setPayloadSwitch(
                        prefs.getInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_DIRECT),
                        p2);
                break;
        }

        edit.apply();

        doSaveData();
    }

    protected void showBoasVindas() {
        new AlertDialog.Builder(this).setTitle(R.string.attention)
                .setMessage(R.string.first_start_msg)
                .setPositiveButton(R.string.ok, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface di, int p) {
                        // ok
                    }
                }).setCancelable(false).show();
    }

    protected void dev() {
        new AlertDialog.Builder(this).setTitle("Developers")
                .setMessage("This application was developed By Toxic Dee Modder and Joe D'kota.Application is not intended to any modifications if found modified, that person will be responsible for any legal actions outcome, Application projected to Alysium Corporation Studios ZA inc produc under any legal formats and Copyright.")
                .setPositiveButton(R.string.ok, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface di, int p) {
                        // ok
                    }
                }).setCancelable(false).show();
    }

    protected void tele() {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_telegram_promo, null);

        final AlertDialog dialog = new AlertDialog.Builder(this).setView(view).setCancelable(false)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        view.findViewById(R.id.btn_official_channel).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openTelegram(CHANNEL_URL);
                dialog.dismiss();
            }
        });

        view.findViewById(R.id.btn_chat_group).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openTelegram(CHAT_GROUP_URL);
                dialog.dismiss();
            }
        });

        view.findViewById(R.id.btn_later).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        dialog.show();
    }

    private void openTelegram(String link) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(link));
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(MainActivity.this, "Unable to open Telegram", Toast.LENGTH_SHORT).show();
        }
    }

    /*
     * protected void tele() { new AlertDialog.Builder(this).setTitle("Telegram Update") .setMessage("Our Telegram Channel Provides Updates, Configs, and more, " + "Join below.") .setPositiveButton("OK", new DialogInterface.OnClickListener() {
     * 
     * @Override public void onClick(DialogInterface di, int p) { // OK } }).setNeutralButton("Telegram", new DialogInterface.OnClickListener() {
     * 
     * @Override public void onClick(DialogInterface di, int p) { try { Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/AceInjectorVPN")); startActivity(intent); } catch (Exception e) { Toast.makeText(MainActivity.this, "Unable to open Telegram", Toast.LENGTH_SHORT).show(); } } }).setCancelable(false).show(); }
     */

    @Override
    public void updateState(final String state, String msg, int localizedResId,
            final ConnectionStatus level, Intent intent) {
        mHandler.post(new Runnable() {
            @Override
            public void run() {
                doUpdateLayout();
                // free-plan time accounting (consumes time only while connected)
                try { ConnectionTimeManager.onState(MainActivity.this, state); } catch (Throwable ignored) {}
                if (SkStatus.SSH_CONECTADO.equals(state)) {
                    traffic.start();
                    try {
                        TrafficNotification.show(MainActivity.this);
                    } catch (Throwable ignored) {
                    }
                    LauncherAd.showOnConnect(MainActivity.this);
                } else {
                    if (SkStatus.SSH_PARANDO.equals(state)) {
                        LauncherAd.resetForNextConnection();
                    }
                    if (!SkStatus.isTunnelActive()) {
                        traffic.stop();
                        try {
                            TrafficNotification.hide();
                        } catch (Throwable ignored) {
                        }
                    }
                }
                updateFreeTimeChip();
            }
        });
    }

    /**
     * Recebe locais Broadcast
     */

    private BroadcastReceiver mActivityReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (action == null)
                return;

            if (action.equals(UPDATE_VIEWS) && !isFinishing()) {
                doUpdateLayout();
            } else if (action.equals(OPEN_LOGS)) {
                if (mDrawer != null && !isFinishing()) {
                    DrawerLayout drawerLayout = mDrawer.getDrawerLayout();

                    if (!drawerLayout.isDrawerOpen(GravityCompat.START)) {
                        drawerLayout.openDrawer(GravityCompat.START);
                    }
                }
            }
        }
    };

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        boolean prepared = super.onPrepareOptionsMenu(menu);
        int white = ContextCompat.getColor(this, R.color.white);
        for (int i = 0; i < menu.size(); i++) {
            MenuItem item = menu.getItem(i);
            if (item.getIcon() != null) {
                android.graphics.drawable.Drawable icon = item.getIcon().mutate();
                androidx.core.graphics.drawable.DrawableCompat.setTint(icon, white);
                item.setIcon(icon);
            }
        }
        return prepared;
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.main_menu, menu);
        // unread badge on the notifications bell
        try {
            MenuItem bell = menu.findItem(R.id.miNotifications);
            if (bell != null) {
                java.util.List<com.nusantara.injector.util.NotificationsRepo.Item> items =
                        com.nusantara.injector.util.NotificationsRepo.visible(this,
                                com.nusantara.injector.util.NotificationsRepo.cached(this));
                int unread = com.nusantara.injector.util.NotificationsRepo.unreadCount(this, items);
                if (unread > 0) {
                    bell.setIcon(bellBadgeIcon(unread));
                }
            }
        } catch (Throwable ignored) {
        }
        return true;
    }

    /** Bell icon with a red count dot for unread notifications. */
    private android.graphics.drawable.Drawable bellBadgeIcon(int unread) {
        android.graphics.drawable.Drawable bell = ContextCompat.getDrawable(this,
                R.drawable.ic_bell);
        float d = getResources().getDisplayMetrics().density;
        android.graphics.drawable.GradientDrawable dot =
                new android.graphics.drawable.GradientDrawable();
        dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        dot.setColor(0xFFFF3355);
        dot.setStroke((int) (2 * d), 0xFF191725);
        android.graphics.drawable.LayerDrawable badge = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{bell, dot});
        int size = (int) (16 * d);
        badge.setLayerSize(1, size, size);
        badge.setLayerInset(1, (int) (16 * d), 0, 0, (int) (16 * d));
        return badge;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {

        // Menu Itens
        switch (item.getItemId()) {
            case R.id.miAspireAi:
                com.nusantara.injector.activities.AspireAiChatActivity.open(MainActivity.this);
                break;

            case R.id.miPaygen:
                SharedPreferences jprefs = mConfig.getPrefsPrivate();
                if (SkStatus.isTunnelActive()) {
                    Toast.makeText(this, R.string.error_tunnel_service_execution,
                            Toast.LENGTH_SHORT).show();
                } else if (jprefs.getBoolean(Settings.CONFIG_PROTEGER_KEY, false)) {
                    Toast.makeText(this, R.string.payload_locked_msg, Toast.LENGTH_SHORT).show();
                } else {
                    generator();
                }
                break;

            case R.id.miLimparConfig:
                if (!SkStatus.isTunnelActive()) {
                    DialogFragment dialog = new ClearConfigDialogFragment();
                    dialog.show(getSupportFragmentManager(), "alertClearConf");
                } else {
                    Toast.makeText(this, R.string.error_tunnel_service_execution,
                            Toast.LENGTH_SHORT).show();
                }
                break;

            case R.id.miSettings:
                Intent intent = new Intent(MainActivity.this, ConfigGeralActivity.class);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                MainActivity.this.startActivity(intent);
                break;

            case R.id.miAdvanced:
                startActivity(new Intent(MainActivity.this,
                        com.nusantara.injector.activities.AdvancedActivity.class));
                break;

            case R.id.CheckUpdate:
                com.nusantara.injector.util.UpdateCard.checkAndShow(this);
                break;

            case R.id.miAboutt:
                Intent intent7 = new Intent(this, AboutActivity.class);
                startActivity(intent7);
                break;

            case R.id.miAccount:
                startActivity(new Intent(this, AccountActivity.class));
                break;

            case R.id.miNotifications:
                startActivity(new Intent(this,
                        com.nusantara.injector.ui.NotificationsActivity.class));
                break;

            case R.id.miCommunity:
                startActivity(new Intent(this,
                        com.nusantara.injector.ui.CommunityActivity.class));
                break;

            case R.id.miUsage:
                startActivity(new Intent(this,
                        com.nusantara.injector.ui.DataUsageActivity.class));
                break;

            case R.id.miPremium:
                startActivity(new Intent(this, PremiumActivity.class));
                break;

            case R.id.miSecurityCheck:
                PremiumGate.showSecurityReport(this);
                break;

            case R.id.miSettingImportar:
                if (SkStatus.isTunnelActive()) {
                    Toast.makeText(this, R.string.error_tunnel_service_execution,
                            Toast.LENGTH_SHORT).show();
                } else {
                    Intent intentImport = new Intent(this, ConfigImportFileActivity.class);
                    startActivity(intentImport);
                }
                break;

            case R.id.miHostChecker:
                Intent intent6 = new Intent(this, HostChecker.class);
                startActivity(intent6);
                break;

            case R.id.miSettingExportar:
                SharedPreferences prefs = mConfig.getPrefsPrivate();

                if (SkStatus.isTunnelActive()) {
                    Toast.makeText(this, R.string.error_tunnel_service_execution,
                            Toast.LENGTH_SHORT).show();
                } else if (prefs.getBoolean(Settings.CONFIG_PROTEGER_KEY, false)) {
                    Toast.makeText(this, R.string.error_settings_blocked, Toast.LENGTH_SHORT)
                            .show();
                } else {
                    Intent intentExport = new Intent(this, ConfigExportFileActivity.class);
                    startActivity(intentExport);
                }
                break;

            // logs opções
            case R.id.miLimparLogs:
                mDrawer.clearLogs();
                break;

            case R.id.Share_Logs:
                Intent sharingIntent = new Intent(android.content.Intent.ACTION_SEND);
                sharingIntent.setType("text/plain");
                sharingIntent.putExtra(Intent.EXTRA_TEXT, SkStatus.CopyLogs());
                sharingIntent.putExtra(android.content.Intent.EXTRA_SUBJECT, SkStatus.CopyLogs());
                startActivity(Intent.createChooser(sharingIntent, "Share via"));
                break;

            case R.id.miCopyLogs:
                int sdk = android.os.Build.VERSION.SDK_INT;
                if (sdk < android.os.Build.VERSION_CODES.HONEYCOMB) {
                    android.text.ClipboardManager clipboard = (android.text.ClipboardManager) getSystemService(
                            Context.CLIPBOARD_SERVICE);
                    clipboard.setText(getLog());
                } else {
                    android.content.ClipboardManager clipboard = (android.content.ClipboardManager) getSystemService(
                            Context.CLIPBOARD_SERVICE);
                    android.content.ClipData clip = android.content.ClipData
                            .newPlainText("text label", getLog());
                    clipboard.setPrimaryClip(clip);
                }
                Toast.makeText(MainActivity.this, "log copied", Toast.LENGTH_SHORT).show();

                break;

            case R.id.miExit:
                if (Build.VERSION.SDK_INT >= 16) {
                    finishAffinity();
                }

                System.exit(0);
                break;

        }

        return super.onOptionsItemSelected(item);
    }

    private String getLog() {
        StringBuilder str = new StringBuilder();
        for (int i = 0; i < mLogAdapter.getItemCount(); i++) {
            str.append(SkStatus.getSafeLogText(this, mLogAdapter.getItem(i))).append("\n");
        }
        return str.toString();
    }

    @Override
    public void onBackPressed() {
        DrawerLayout layout = mDrawer.getDrawerLayout();

        showExitDialog();

    }

    @Override
    public void onResume() {
        super.onResume();
        // Polar subscription: sync plan state whenever the app comes to front
        if (AccountManager.isAuthenticated(this)) {
            com.nusantara.injector.account.SupabaseAccountClient.refreshPlan(this, (ok, msg) ->
                    updateFreeTimeChip());
        }
        // parked device-limit sheet (registered from MainApp at process start)
        if (getSharedPreferences("ace_features", MODE_PRIVATE)
                .getBoolean("devices_limit_pending", false) && !isFinishing()) {
            getSharedPreferences("ace_features", MODE_PRIVATE).edit()
                    .putBoolean("devices_limit_pending", false).apply();
            mHandler.postDelayed(() -> {
                if (!isFinishing()) {
                    com.nusantara.injector.util.DeviceRegistry.showLimitSheet(MainActivity.this);
                }
            }, 600);
        }
        // auto-connect on launch (Premium): connect with the last used server
        if (AccountManager.isPremium(this)
                && getSharedPreferences("ace_features", MODE_PRIVATE)
                .getBoolean("auto_connect_launch", false)
                && !SkStatus.isTunnelActive()
                && com.nusantara.injector.account.ConnectionTimeManager.canConnect(this)) {
            mHandler.postDelayed(() -> {
                if (!SkStatus.isTunnelActive() && !isFinishing()) {
                    doSaveData();
                    Intent intent = new Intent(MainActivity.this, LaunchVpn.class);
                    intent.setAction(Intent.ACTION_MAIN);
                    startActivity(intent);
                }
            }, 800);
        }
        // refresh the notification bell badge
        try { invalidateOptionsMenu(); } catch (Throwable ignored) { }
        try {
            com.nusantara.injector.util.ConfigExpiry.showIfConfigured(this);
        } catch (Throwable ignored) {
        }

        mDrawer.onResume();

        doUpdateLayout();
        SkStatus.addStateListener(this);
        if (SkStatus.isTunnelActive())
            traffic.start();
        else
            traffic.stop();
        new Timer().schedule(new TimerTask() {
            @Override
            public void run() {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        // updateHeaderCallback();
                        // free-plan enforcement + countdown, then network checks
                        ConnectionTimeManager.enforceExpiry(MainActivity.this);
                        updateFreeTimeChip();
                        checkNetwork();
                    }
                });
            }
        }, 0, 1000);

    }

    @Override
    protected void onPause() {
        super.onPause();

        doSaveData();

        SkStatus.removeStateListener(this);
        if (traffic != null)
            traffic.detach();

    }

    @Override
    protected void onDestroy() {
        try {
            mConfigHandler.removeCallbacksAndMessages(null);
        } catch (Throwable ignored) {
        }
        super.onDestroy();

        mDrawer.onDestroy();

        LocalBroadcastManager.getInstance(this).unregisterReceiver(mActivityReceiver);
        if (traffic != null)
            traffic.detach();
        BannerAd.detach(this);

    }

    /**
     * DrawerLayout Listener
     */

    @Override
    public void onDrawerOpened(View view) {

    }

    @Override
    public void onDrawerClosed(View view) {

    }

    @Override
    public void onDrawerStateChanged(int stateId) {
    }

    @Override
    public void onDrawerSlide(View view, float p2) {
    }

    /**
     * Utils
     */

    public static void updateMainViews(Context context) {
        Intent updateView = new Intent(UPDATE_VIEWS);
        LocalBroadcastManager.getInstance(context).sendBroadcast(updateView);
    }

    public void logger(View v) {
        Intent intent1 = new Intent(MainActivity.this, MainLogger.class);
        startActivity(intent1);
        overridePendingTransition(R.anim.up_enter, R.anim.up_exit);
    }

    public void showExitDialog() {
        AlertDialog dialog = new AlertDialog.Builder(this).create();
        dialog.setTitle(getString(R.string.attention));
        dialog.setMessage(getString(R.string.alert_exit));

        dialog.setButton(DialogInterface.BUTTON_POSITIVE, getString(R.string.exit),
                new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Utils.exitAll(MainActivity.this);
                    }
                });

        dialog.setButton(DialogInterface.BUTTON_NEGATIVE, getString(R.string.minimize),
                new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        // minimiza app
                        Intent startMain = new Intent(Intent.ACTION_MAIN);
                        startMain.addCategory(Intent.CATEGORY_HOME);
                        startMain.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(startMain);
                    }
                });

        dialog.show();
    }
}
