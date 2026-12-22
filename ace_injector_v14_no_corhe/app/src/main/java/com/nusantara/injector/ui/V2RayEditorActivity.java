package com.nusantara.injector.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.widget.Toolbar;

import com.nusantara.injector.activities.BaseActivity;
import com.nusantara.injector.util.AceUi;
import com.nusantara.mdevz.config.Settings;
import com.nusantara.mdevz.logger.SkStatus;
import com.nusantara.mdevz.tunnel.TunnelManagerHelper;
import com.nusantara.mdevz.v2ray.Uuid5;
import com.nusantara.mdevz.v2ray.V2RayConfigBuilder;
import com.nusantara.mdevz.v2ray.V2RayLinkImporter;
import com.nusantara.mdevz.v2ray.V2RayProfile;
import com.nusantara.mdevz.v2ray.V2RayProfileStore;
import com.nusantara.mdevz.v2ray.V2RayTemplates;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import vpn.aceinjector.by.toxicdeemodder.R;

/**
 * V2Ray/Xray config editor — complete Form tab:
 *  - every setting for Trojan / VLESS / VMess / Shadowsocks over tcp, ws,
 *    httpupgrade, grpc, xhttp, kcp, h2 and none / tls / reality;
 *  - Basic fields first, an Advanced expander for the rest;
 *  - per-field inline validation, UUIDv5 conversion for the ID field,
 *    allow-insecure risk dialog, JSON tab kept in sync both ways;
 *  - Save / Test connection / Connect / Import / Export / Duplicate / Delete;
 *  - share-link import/export (trojan:// vless:// vmess:// ss://) and JSON
 *    files; links are never logged;
 *  - passwords/UUIDs are persisted only in the Keystore-encrypted store.
 *
 * Theming: BaseActivity + AppTheme tokens only (?attr / tok_*) — follows the
 * in-app Light/Dark setting, edge-to-edge insets handled by BaseActivity.
 */
public class V2RayEditorActivity extends BaseActivity {

    private static final int REQ_EXPORT_FILE = 42;

    // basic
    private EditText etName, etAddress, etPort, etSecret, etJson;
    // transport
    private EditText etWsPath, etWsHost, etGrpc;
    // per-protocol auth
    private EditText etAlterId;
    // advanced
    private EditText etLevel, etEmail, etGrpcAuthority, etTcpHosts, etTcpPath,
            etKcpHeader, etKcpSeed, etMaxEarlyData, etMuxConcurrency,
            etFragLength, etFragInterval, etDns, etProxyHost, etProxyPort, etPayload;
    // tls / reality
    private EditText etSni, etPbk, etSid, etSpx;

    private TextView chipTrojan, chipVless, chipVmess, chipSs;
    private TextView chipTabForm, chipTabJson, tvStatus, tvJsonError;
    private TextView chipSecNone, chipSecTls, chipSecReality;
    private TextView chipNetTcp, chipNetWs, chipNetHttpUpgrade, chipNetGrpc,
            chipNetXhttp, chipNetKcp, chipNetH2;
    private TextView chipVcAuto, chipVcAes128, chipVcCha20, chipVcNone, chipVcZero;
    private TextView chipSsCha20, chipSsAes256, chipSsAes128,
            chipSs2022Aes256, chipSs2022Aes128, chipSs2022Cha20;
    private TextView chipFlowNone, chipFlowVision;
    private TextView chipGrpcGun, chipGrpcMulti;
    private TextView chipTcpNone, chipTcpHttp;
    private TextView chipAlpnH2, chipAlpnHttp11, chipAlpnH3;
    private TextView chipFpNone, chipFpChrome, chipFpFirefox, chipFpSafari,
            chipFpIos, chipFpAndroid, chipFpEdge, chipFpRandom, chipFpRandomized;
    private TextView chipFragTlsHello, chipFrag123;
    private TextView chipSnHttp, chipSnTls, chipSnQuic;
    private TextView chipLogNone, chipLogError, chipLogWarning, chipLogInfo, chipLogDebug;

    private TextView lblAuth, lblPath, lblHost, lblVmessCipher, lblCipher, lblFlow;
    private TextView tvIdRule, tvAdvancedArrow;
    private TextView tvHintPath, tvHintHost; // ACE: provider hints for path transports
    private TextView tvErrAddress, tvErrPort, tvErrSecret, tvErrPath, tvErrGrpc, tvErrPbk;
    private View rowAlterId, rowVmessCipher, rowCipher, rowUot, rowFlow,
            rowPathHost, rowGrpc, rowGrpcAuthority, rowTcpHeader, rowTcpHttpFields,
            rowKcp, rowMaxEarlyData, rowMuxConcurrency, rowFragmentFields,
            rowSniffProtos, rowEmail, llTls, llReality;
    private LinearLayout llForm, llJson, containerAdvanced;
    private View rowAdvancedToggle;
    private Button btnConvertUuid;

    private androidx.appcompat.widget.SwitchCompat swMux, swInsecure, swUot,
            swFragment, swSniffing, swBypassLan;
    private Button btnSave, btnTest, btnConnect, btnImport, btnExport,
            btnDuplicate, btnDelete;

    /** In-memory source of truth for the JSON tab. */
    private JSONObject configJson;
    private V2RayProfile profile;
    private boolean syncingFormToConfig = false;
    private boolean syncingJsonToForm = false;
    private boolean jsonValid = false;
    private boolean advancedOpen = false;

    // ACE: server-delivered profile modes (locked-profile rules).
    /** True when this profile came from the backend server list. */
    private boolean serverManaged = false;
    /** True when locked: no editor, no tabs, no export, no copy, details hidden. */
    private boolean serverLocked = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_v2ray_editor);
        com.nusantara.injector.util.DialogWindow.apply(this);

        Toolbar toolbar = findViewById(R.id.v2rayToolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("V2Ray config");
        }
        toolbar.setNavigationOnClickListener(v -> finish());

        bindViews();

        profile = new V2RayProfile();
        String editId = getIntent() != null ? getIntent().getStringExtra("profile_id") : null;
        if (editId != null && editId.length() > 0) {
            V2RayProfile existing = V2RayProfileStore.get(this, editId);
            if (existing != null) profile = existing;
        }
        serverManaged = profile.isServerManaged();
        // A locked profile is connect/delete only regardless of its origin.
        // .acei imports are local profiles, but must receive the same
        // sensitive-data protections as server-managed profiles.
        serverLocked = profile.locked;
        if (profile.locked) {
            // Locked profile: nothing on this screen may be captured
            // or leave via screenshots / screen recording.
            getWindow().setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE,
                    android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }

        setupChips();
        setupSwitches();
        setupWatchers();
        setupButtons();

        loadProfileIntoUi();
        applyServerModeUi();
        showTab(true);
        refreshButtons();
    }

    private void bindViews() {
        etName = findViewById(R.id.etV2Name);
        etAddress = findViewById(R.id.etV2Address);
        etPort = findViewById(R.id.etV2Port);
        etSecret = findViewById(R.id.etV2Secret);
        etSni = findViewById(R.id.etV2Sni);
        etWsPath = findViewById(R.id.etV2WsPath);
        etWsHost = findViewById(R.id.etV2WsHost);
        etGrpc = findViewById(R.id.etV2Grpc);
        etAlterId = findViewById(R.id.etV2AlterId);
        etLevel = findViewById(R.id.etV2Level);
        etEmail = findViewById(R.id.etV2Email);
        etGrpcAuthority = findViewById(R.id.etV2GrpcAuthority);
        etTcpHosts = findViewById(R.id.etV2TcpHosts);
        etTcpPath = findViewById(R.id.etV2TcpPath);
        etKcpHeader = findViewById(R.id.etV2KcpHeader);
        etKcpSeed = findViewById(R.id.etV2KcpSeed);
        etMaxEarlyData = findViewById(R.id.etV2MaxEarlyData);
        etMuxConcurrency = findViewById(R.id.etV2MuxConcurrency);
        etFragLength = findViewById(R.id.etV2FragLength);
        etFragInterval = findViewById(R.id.etV2FragInterval);
        etDns = findViewById(R.id.etV2Dns);
        etProxyHost = findViewById(R.id.etV2ProxyHost);
        etProxyPort = findViewById(R.id.etV2ProxyPort);
        etPayload = findViewById(R.id.etV2Payload);
        etPbk = findViewById(R.id.etV2Pbk);
        etSid = findViewById(R.id.etV2Sid);
        etSpx = findViewById(R.id.etV2Spx);
        etJson = findViewById(R.id.etV2Json);

        chipTrojan = findViewById(R.id.chipProtoTrojan);
        chipVless = findViewById(R.id.chipProtoVless);
        chipVmess = findViewById(R.id.chipProtoVmess);
        chipSs = findViewById(R.id.chipProtoSs);
        chipTabForm = findViewById(R.id.chipTabForm);
        chipTabJson = findViewById(R.id.chipTabJson);
        chipSecNone = findViewById(R.id.chipSecNone);
        chipSecTls = findViewById(R.id.chipSecTls);
        chipSecReality = findViewById(R.id.chipSecReality);
        chipNetTcp = findViewById(R.id.chipNetTcp);
        chipNetWs = findViewById(R.id.chipNetWs);
        chipNetHttpUpgrade = findViewById(R.id.chipNetHttpUpgrade);
        chipNetGrpc = findViewById(R.id.chipNetGrpc);
        chipNetXhttp = findViewById(R.id.chipNetXhttp);
        chipNetKcp = findViewById(R.id.chipNetKcp);
        chipNetH2 = findViewById(R.id.chipNetH2);
        chipVcAuto = findViewById(R.id.chipVcAuto);
        chipVcAes128 = findViewById(R.id.chipVcAes128);
        chipVcCha20 = findViewById(R.id.chipVcCha20);
        chipVcNone = findViewById(R.id.chipVcNone);
        chipVcZero = findViewById(R.id.chipVcZero);
        chipSsCha20 = findViewById(R.id.chipSsCha20);
        chipSsAes256 = findViewById(R.id.chipSsAes256);
        chipSsAes128 = findViewById(R.id.chipSsAes128);
        chipSs2022Aes256 = findViewById(R.id.chipSs2022Aes256);
        chipSs2022Aes128 = findViewById(R.id.chipSs2022Aes128);
        chipSs2022Cha20 = findViewById(R.id.chipSs2022Cha20);
        chipFlowNone = findViewById(R.id.chipFlowNone);
        chipFlowVision = findViewById(R.id.chipFlowVision);
        chipGrpcGun = findViewById(R.id.chipGrpcGun);
        chipGrpcMulti = findViewById(R.id.chipGrpcMulti);
        chipTcpNone = findViewById(R.id.chipTcpNone);
        chipTcpHttp = findViewById(R.id.chipTcpHttp);
        chipAlpnH2 = findViewById(R.id.chipAlpnH2);
        chipAlpnHttp11 = findViewById(R.id.chipAlpnHttp11);
        chipAlpnH3 = findViewById(R.id.chipAlpnH3);
        chipFpNone = findViewById(R.id.chipFpNone);
        chipFpChrome = findViewById(R.id.chipFpChrome);
        chipFpFirefox = findViewById(R.id.chipFpFirefox);
        chipFpSafari = findViewById(R.id.chipFpSafari);
        chipFpIos = findViewById(R.id.chipFpIos);
        chipFpAndroid = findViewById(R.id.chipFpAndroid);
        chipFpEdge = findViewById(R.id.chipFpEdge);
        chipFpRandom = findViewById(R.id.chipFpRandom);
        chipFpRandomized = findViewById(R.id.chipFpRandomized);
        chipFragTlsHello = findViewById(R.id.chipFragTlsHello);
        chipFrag123 = findViewById(R.id.chipFrag123);
        chipSnHttp = findViewById(R.id.chipSnHttp);
        chipSnTls = findViewById(R.id.chipSnTls);
        chipSnQuic = findViewById(R.id.chipSnQuic);
        chipLogNone = findViewById(R.id.chipLogNone);
        chipLogError = findViewById(R.id.chipLogError);
        chipLogWarning = findViewById(R.id.chipLogWarning);
        chipLogInfo = findViewById(R.id.chipLogInfo);
        chipLogDebug = findViewById(R.id.chipLogDebug);

        lblAuth = findViewById(R.id.lblV2Auth);
        lblPath = findViewById(R.id.lblV2Path);
        lblHost = findViewById(R.id.lblV2Host);
        lblVmessCipher = findViewById(R.id.lblV2VmessCipher);
        lblCipher = findViewById(R.id.lblV2Cipher);
        lblFlow = findViewById(R.id.lblV2Flow);
        tvIdRule = findViewById(R.id.tvV2IdRule);
        tvAdvancedArrow = findViewById(R.id.tvAdvancedArrow);
        tvErrAddress = findViewById(R.id.tvErrAddress);
        tvErrPort = findViewById(R.id.tvErrPort);
        tvErrSecret = findViewById(R.id.tvErrSecret);
        tvErrPath = findViewById(R.id.tvErrPath);
        tvErrGrpc = findViewById(R.id.tvErrGrpc);
        tvErrPbk = findViewById(R.id.tvErrPbk);

        // ACE: ws/httpupgrade/h2/xhttp hints — informational only, never
        // change what the user typed.
        tvHintPath = findViewById(R.id.tvHintPath);
        tvHintHost = findViewById(R.id.tvHintHost);

        rowAlterId = findViewById(R.id.rowV2AlterId);
        rowVmessCipher = findViewById(R.id.rowV2VmessCipher);
        rowCipher = findViewById(R.id.rowV2Cipher);
        rowUot = findViewById(R.id.rowV2Uot);
        rowFlow = findViewById(R.id.rowV2Flow);
        rowPathHost = findViewById(R.id.rowV2PathHost);
        rowGrpc = findViewById(R.id.rowV2Grpc);
        rowGrpcAuthority = findViewById(R.id.rowV2GrpcAuthority);
        rowTcpHeader = findViewById(R.id.rowV2TcpHeader);
        rowTcpHttpFields = findViewById(R.id.rowV2TcpHttpFields);
        rowKcp = findViewById(R.id.rowV2Kcp);
        rowMaxEarlyData = findViewById(R.id.rowV2MaxEarlyData);
        rowMuxConcurrency = findViewById(R.id.rowV2MuxConcurrency);
        rowFragmentFields = findViewById(R.id.rowV2FragmentFields);
        rowSniffProtos = findViewById(R.id.rowV2SniffProtos);
        rowEmail = findViewById(R.id.rowV2Email);
        llTls = findViewById(R.id.llTls);
        llReality = findViewById(R.id.llReality);
        llForm = findViewById(R.id.llForm);
        llJson = findViewById(R.id.llJson);
        containerAdvanced = findViewById(R.id.containerAdvanced);
        rowAdvancedToggle = findViewById(R.id.rowAdvancedToggle);

        btnConvertUuid = findViewById(R.id.btnV2ConvertUuid);

        swMux = findViewById(R.id.swV2Mux);
        swInsecure = findViewById(R.id.swV2Insecure);
        swUot = findViewById(R.id.swV2Uot);
        swFragment = findViewById(R.id.swV2Fragment);
        swSniffing = findViewById(R.id.swV2Sniffing);
        swBypassLan = findViewById(R.id.swV2BypassLan);

        tvStatus = findViewById(R.id.tvV2Status);
        tvJsonError = findViewById(R.id.tvV2JsonError);

        btnSave = findViewById(R.id.btnV2Save);
        btnTest = findViewById(R.id.btnV2Test);
        btnConnect = findViewById(R.id.btnV2Connect);
        btnImport = findViewById(R.id.btnV2Import);
        btnExport = findViewById(R.id.btnV2Export);
        btnDuplicate = findViewById(R.id.btnV2Duplicate);
        btnDelete = findViewById(R.id.btnV2Delete);
    }

    // ------------------------------------------------------------------
    // Setup
    // ------------------------------------------------------------------

    private void setupChips() {
        // protocol
        View.OnClickListener protoClick = v -> {
            String proto = V2RayProfile.PROTOCOL_TROJAN;
            if (v == chipVless) proto = V2RayProfile.PROTOCOL_VLESS;
            else if (v == chipVmess) proto = V2RayProfile.PROTOCOL_VMESS;
            else if (v == chipSs) proto = V2RayProfile.PROTOCOL_SHADOWSOCKS;
            selectProtocol(proto);
        };
        chipTrojan.setOnClickListener(protoClick);
        chipVless.setOnClickListener(protoClick);
        chipVmess.setOnClickListener(protoClick);
        chipSs.setOnClickListener(protoClick);

        chipTabForm.setOnClickListener(v -> showTab(true));
        chipTabJson.setOnClickListener(v -> showTab(false));
        rowAdvancedToggle.setOnClickListener(v -> toggleAdvanced());

        // security
        View.OnClickListener secClick = v -> {
            if (v == chipSecNone) profile.security = "none";
            else if (v == chipSecTls) profile.security = "tls";
            else profile.security = "reality";
            afterProfileEdit();
        };
        chipSecNone.setOnClickListener(secClick);
        chipSecTls.setOnClickListener(secClick);
        chipSecReality.setOnClickListener(secClick);

        // transport
        View.OnClickListener netClick = v -> {
            if (v == chipNetTcp) profile.network = "tcp";
            else if (v == chipNetWs) profile.network = "ws";
            else if (v == chipNetHttpUpgrade) profile.network = "httpupgrade";
            else if (v == chipNetGrpc) profile.network = "grpc";
            else if (v == chipNetXhttp) profile.network = "xhttp";
            else if (v == chipNetKcp) profile.network = "kcp";
            else profile.network = "h2";
            afterProfileEdit();
        };
        for (TextView c : new TextView[]{chipNetTcp, chipNetWs, chipNetHttpUpgrade,
                chipNetGrpc, chipNetXhttp, chipNetKcp, chipNetH2}) {
            c.setOnClickListener(netClick);
        }

        // vmess cipher
        View.OnClickListener vcClick = v -> {
            if (v == chipVcAuto) profile.encryption = "auto";
            else if (v == chipVcAes128) profile.encryption = "aes-128-gcm";
            else if (v == chipVcCha20) profile.encryption = "chacha20-poly1305";
            else if (v == chipVcNone) profile.encryption = "none";
            else profile.encryption = "zero";
            afterProfileEdit();
        };
        for (TextView c : new TextView[]{chipVcAuto, chipVcAes128, chipVcCha20,
                chipVcNone, chipVcZero}) {
            c.setOnClickListener(vcClick);
        }

        // ss method
        View.OnClickListener ssClick = v -> {
            if (v == chipSsCha20) profile.encryption = "chacha20-ietf-poly1305";
            else if (v == chipSsAes256) profile.encryption = "aes-256-gcm";
            else if (v == chipSsAes128) profile.encryption = "aes-128-gcm";
            else if (v == chipSs2022Aes256) profile.encryption = "2022-blake3-aes-256-gcm";
            else if (v == chipSs2022Aes128) profile.encryption = "2022-blake3-aes-128-gcm";
            else profile.encryption = "2022-blake3-chacha20-poly1305";
            afterProfileEdit();
        };
        for (TextView c : new TextView[]{chipSsCha20, chipSsAes256, chipSsAes128,
                chipSs2022Aes256, chipSs2022Aes128, chipSs2022Cha20}) {
            c.setOnClickListener(ssClick);
        }

        // flow (vless / trojan)
        View.OnClickListener flowClick = v -> {
            profile.flow = (v == chipFlowVision) ? "xtls-rprx-vision" : "";
            afterProfileEdit();
        };
        chipFlowNone.setOnClickListener(flowClick);
        chipFlowVision.setOnClickListener(flowClick);

        // grpc mode
        View.OnClickListener grpcModeClick = v -> {
            profile.grpcMode = (v == chipGrpcMulti) ? "multi" : "gun";
            afterProfileEdit();
        };
        chipGrpcGun.setOnClickListener(grpcModeClick);
        chipGrpcMulti.setOnClickListener(grpcModeClick);

        // tcp header type
        View.OnClickListener tcpClick = v -> {
            profile.tcpHeaderType = (v == chipTcpHttp) ? "http" : "none";
            afterProfileEdit();
        };
        chipTcpNone.setOnClickListener(tcpClick);
        chipTcpHttp.setOnClickListener(tcpClick);

        // alpn (multi-select)
        chipAlpnH2.setOnClickListener(v -> toggleCsvValue("alpn", "h2"));
        chipAlpnHttp11.setOnClickListener(v -> toggleCsvValue("alpn", "http/1.1"));
        chipAlpnH3.setOnClickListener(v -> toggleCsvValue("alpn", "h3"));

        // fingerprint (single-select incl. none)
        View.OnClickListener fpClick = v -> {
            profile.fingerprint = (v == chipFpNone) ? "" : chipText(v);
            afterProfileEdit();
        };
        for (TextView c : new TextView[]{chipFpNone, chipFpChrome, chipFpFirefox,
                chipFpSafari, chipFpIos, chipFpAndroid, chipFpEdge,
                chipFpRandom, chipFpRandomized}) {
            c.setOnClickListener(fpClick);
        }

        // fragment packets
        View.OnClickListener fragClick = v -> {
            profile.fragmentPackets = (v == chipFrag123) ? "1-3" : "tlshello";
            afterProfileEdit();
        };
        chipFragTlsHello.setOnClickListener(fragClick);
        chipFrag123.setOnClickListener(fragClick);

        // sniffing protocols (multi-select)
        chipSnHttp.setOnClickListener(v -> toggleCsvValue("sniffingProtos", "http"));
        chipSnTls.setOnClickListener(v -> toggleCsvValue("sniffingProtos", "tls"));
        chipSnQuic.setOnClickListener(v -> toggleCsvValue("sniffingProtos", "quic"));

        // log level
        View.OnClickListener logClick = v -> {
            profile.logLevel = chipText(v);
            afterProfileEdit();
        };
        for (TextView c : new TextView[]{chipLogNone, chipLogError, chipLogWarning,
                chipLogInfo, chipLogDebug}) {
            c.setOnClickListener(logClick);
        }

        // UUID conversion (ID rules: UUID or free text <= 30 bytes)
        btnConvertUuid.setOnClickListener(v -> {
            String text = etSecret.getText().toString().trim();
            if (text.length() == 0) return;
            String uuid = Uuid5.fromName(text);
            etSecret.setText(uuid);
            etSecret.setSelection(uuid.length());
            syncFormToConfig();
            toast("Converted to UUIDv5 (zero namespace)");
        });
    }

    private void toggleAdvanced() {
        advancedOpen = !advancedOpen;
        containerAdvanced.setVisibility(advancedOpen ? View.VISIBLE : View.GONE);
        tvAdvancedArrow.setText(advancedOpen ? "▾" : "▸");
    }

    private String chipText(View v) {
        return ((TextView) v).getText().toString().trim();
    }

    /** Multi-select chip toggle for CSV fields ("alpn", "sniffingProtos"). */
    private void toggleCsvValue(String field, String value) {
        String current = "alpn".equals(field) ? profile.alpn : profile.sniffingProtos;
        List<String> values = new ArrayList<>();
        for (String s : current.split("[,]")) {
            String t = s.trim();
            if (t.length() > 0 && !t.equals(value)) values.add(t);
        }
        boolean had = ("alpn".equals(field) ? profile.alpn : profile.sniffingProtos)
                .contains(value);
        if (!had) values.add(value);
        String joined = android.text.TextUtils.join(", ", values);
        if ("alpn".equals(field)) profile.alpn = joined;
        else profile.sniffingProtos = joined;
        afterProfileEdit();
    }

    /** A chip/switch changed the profile: regenerate JSON + refresh UI. */
    private void afterProfileEdit() {
        syncFormToConfig();
        refreshChipVisuals();
        updateProtocolUi();
    }

    private void setupSwitches() {
        swMux.setOnCheckedChangeListener((b, checked) -> {
            profile.muxEnabled = checked;
            afterProfileEdit();
        });
        // allowInsecure defaults to OFF; enabling it always shows the risk
        // warning first.
        swInsecure.setOnCheckedChangeListener((b, checked) -> {
            if (checked && !profile.allowInsecure) {
                // revert until the user accepts the dialog
                swInsecure.setChecked(false);
                new androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("Allow insecure TLS?")
                        .setMessage("This disables certificate verification for this "
                                + "profile only. An attacker between you and the server "
                                + "could read or modify your traffic.\n\nEnable it only "
                                + "for servers with self-signed certificates.")
                        .setPositiveButton("I understand — enable", (d, w) -> {
                            profile.allowInsecure = true;
                            swInsecure.setChecked(true);
                            afterProfileEdit();
                        })
                        .setNegativeButton("Keep OFF", null)
                        .show();
            } else {
                profile.allowInsecure = checked;
                afterProfileEdit();
            }
        });
        swUot.setOnCheckedChangeListener((b, checked) -> {
            profile.uot = checked;
            afterProfileEdit();
        });
        swFragment.setOnCheckedChangeListener((b, checked) -> {
            profile.fragmentEnabled = checked;
            afterProfileEdit();
        });
        swSniffing.setOnCheckedChangeListener((b, checked) -> {
            profile.sniffingEnabled = checked;
            afterProfileEdit();
        });
        swBypassLan.setOnCheckedChangeListener((b, checked) -> {
            profile.bypassLan = checked;
            afterProfileEdit();
        });
    }

    private void setupWatchers() {
        // Form edits -> config JSON
        TextWatcher formWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (syncingFormToConfig) return;
                syncFormToConfig();
            }
        };
        for (EditText e : new EditText[]{etAddress, etPort, etSecret, etSni, etWsPath,
                etWsHost, etGrpc, etAlterId, etLevel, etEmail, etGrpcAuthority,
                etTcpHosts, etTcpPath, etKcpHeader, etKcpSeed, etMaxEarlyData,
                etMuxConcurrency, etFragLength, etFragInterval, etDns,
                etProxyHost, etProxyPort, etPayload, etPbk, etSid, etSpx}) {
            e.addTextChangedListener(formWatcher);
        }

        // JSON edits -> form (debounced)
        etJson.addTextChangedListener(new TextWatcher() {
            private final Runnable apply = V2RayEditorActivity.this::applyJsonTab;

            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (syncingJsonToForm) return;
                etJson.removeCallbacks(apply);
                etJson.postDelayed(apply, 600);
            }
        });
    }

    private void setupButtons() {
        btnSave.setOnClickListener(v -> saveProfile(true));
        btnTest.setOnClickListener(v -> testConnection());
        btnConnect.setOnClickListener(v -> connectNow());
        // ACE: no Import here — it moved to the profiles list (next to
        // Create); loading a config into these fields would expose it.
        btnImport.setVisibility(View.GONE);
        btnImport.setOnClickListener(null);
        btnExport.setOnClickListener(v -> showExportDialog());
        btnDuplicate.setOnClickListener(v -> {
            if (!ensureValidForActions()) return;
            saveProfile(false);
            V2RayProfileStore.duplicate(this, profile);
            toast("Duplicated as \"" + profile.name + " (copy)\"");
        });
        btnDelete.setOnClickListener(v -> {
            new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("Delete profile?")
                    .setMessage(profile.name)
                    .setPositiveButton("Delete", (d, w) -> {
                        V2RayProfileStore.delete(this, profile.id);
                        toast("Profile deleted");
                        finish();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
    }

    // ------------------------------------------------------------------
    // Load / render
    // ------------------------------------------------------------------

    private void loadProfileIntoUi() {
        syncingFormToConfig = true;
        syncingJsonToForm = true;

        // ACE: server-delivered configs are TEXT with (possibly unquoted)
        // $SOCKS5_LISTEN_* / $HTTP_LISTEN_* placeholders and must be kept
        // EXACTLY as delivered — no template merge, no placeholder migration,
        // no form round-trip (V2RayConfigBuilder.buildRuntime replaces the
        // placeholders at start time). Parsing before replacement would fail
        // and the template fallback would destroy the config.
        if (serverManaged) {
            try {
                configJson = V2RayConfigBuilder.parseStrict(profile.configJson);
                jsonValid = true;
            } catch (Exception rawError) {
                // placeholders or otherwise not-yet-parseable JSON — keep the
                // raw text; validity is not required to connect
                configJson = null;
                jsonValid = false;
            }
            etName.setText(profile.name);
            etJson.setText(profile.configJson == null ? "" : profile.configJson);
            syncingFormToConfig = false;
            syncingJsonToForm = false;
            refreshButtons();
            return;
        }

        // Do not parse, migrate, or copy an imported secret into editable
        // controls. The encrypted JSON remains in profile for Connect.
        if (profile.locked) {
            etName.setText(profile.name == null ? "Locked imported profile" : profile.name);
            etJson.setText("");
            jsonValid = false;
            syncingFormToConfig = false;
            syncingJsonToForm = false;
            refreshButtons();
            return;
        }

        if (profile.configJson == null || profile.configJson.trim().length() == 0) {
            try {
                JSONObject tpl = new JSONObject(V2RayTemplates.forProtocol(profile.protocol));
                // Merge the profile's own fields into the protocol template so
                // a profile without stored JSON (imported link, server row)
                // still gets a complete, valid config.
                V2RayConfigBuilder.applyForm(tpl, profile);
                profile.configJson = tpl.toString();
            } catch (Exception ignored) {
            }
        }
        // Auto-migrate profiles saved by older builds: they carried the bare
        // $SOCKS5_LISTEN_* tokens (unparseable JSON). Replace them with the
        // numeric defaults — real ports are allocated at connect time anyway.
        if (profile.configJson != null
                && (profile.configJson.contains("$SOCKS5_LISTEN_PORT")
                        || profile.configJson.contains("$HTTP_LISTEN_PORT"))) {
            profile.configJson = profile.configJson
                    .replace("$SOCKS5_LISTEN_HOST", "127.0.0.1")
                    .replace("$SOCKS5_LISTEN_PORT", "10808")
                    .replace("$HTTP_LISTEN_HOST", "127.0.0.1")
                    .replace("$HTTP_LISTEN_PORT", "10809");
        }
        try {
            JSONObject root = new JSONObject(profile.configJson);
            V2RayConfigBuilder.readForm(root, profile);
            configJson = root;
        } catch (Exception e) {
            // Stored JSON unusable: fall back to the template merged with the
            // profile's fields (keeps address/secret the user already typed).
            try {
                JSONObject tpl = new JSONObject(V2RayTemplates.forProtocol(profile.protocol));
                V2RayConfigBuilder.applyForm(tpl, profile);
                configJson = tpl;
                profile.configJson = tpl.toString();
            } catch (Exception ignored) {
            }
        }

        reloadFormFromProfile();

        renderJsonTab();
        refreshChipVisuals();
        updateProtocolUi();
        syncingFormToConfig = false;
        syncingJsonToForm = false;
    }

    // ------------------------------------------------------------------
    // ACE: server-delivered profile UI rules
    // ------------------------------------------------------------------

    /**
     * Applies the locked-profile rules for all protected profiles:
     *  - locked: no editor, no JSON/Form tab, no export/copy/duplicate/test;
     *    details hidden behind a lock banner, FLAG_SECURE already set.
     *  - unlocked: details viewable (JSON tab, read-only, copy blocked) but
     *    never exportable as plain text.
     */
    private void applyServerModeUi() {
        // no plain-text export path for ANY protected or server-delivered profile
        btnExport.setVisibility(View.GONE);
        if (serverLocked) {
            btnDuplicate.setVisibility(View.GONE);
            btnTest.setVisibility(View.GONE);
            btnSave.setVisibility(View.GONE);
            // no editor, no tabs, no copyable fields
            llForm.setVisibility(View.GONE);
            llJson.setVisibility(View.GONE);
            chipTabForm.setVisibility(View.GONE);
            chipTabJson.setVisibility(View.GONE);
            etName.setEnabled(false);
            etName.setFocusable(false);
            showLockBanner();
        } else if (serverManaged) {
            // details viewable but not editable / not copyable / not exportable
            chipTabForm.setVisibility(View.GONE);
            etJson.setKeyListener(null);
            etJson.setTextIsSelectable(false);
            etJson.setLongClickable(false);
            showManagedBanner(false);
        }
    }

    /** Inserts the "locked server profile" banner above everything else. */
    private void showLockBanner() {
        android.view.ViewGroup content = findViewById(android.R.id.content);
        android.widget.TextView banner = new android.widget.TextView(this);
        banner.setText(serverManaged
                ? "\uD83D\uDD12 Managed server profile\nDetails are hidden by the server — editing, export and copy are disabled."
                : "\uD83D\uDD12 Locked imported profile\nDetails are hidden — editing, export and copy are disabled.");
        banner.setTextSize(13);
        banner.setTextColor(AceUi.success(this));
        banner.setBackgroundColor(0x223DDC84);
        int pad = (int) (12 * getResources().getDisplayMetrics().density);
        banner.setPadding(pad, pad / 2, pad, pad / 2);
        content.addView(banner, 1, new android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        status(serverManaged
                ? "Managed server profile — press Connect to use it"
                : "Locked imported profile — press Connect to use it", true);
    }

    /** Subtle banner for unlocked server profiles (viewable, not exportable). */
    private void showManagedBanner(boolean locked) {
        android.view.ViewGroup content = findViewById(android.R.id.content);
        android.widget.TextView banner = new android.widget.TextView(this);
        banner.setText("Server-managed profile — viewable here, export is disabled.");
        banner.setTextSize(12);
        banner.setTextColor(AceUi.accent(this));
        banner.setBackgroundColor(0x225B8DEF);
        int pad = (int) (10 * getResources().getDisplayMetrics().density);
        banner.setPadding(pad, pad / 2, pad, pad / 2);
        content.addView(banner, 1, new android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** Selected/unselected look for every chip row — selected chips use the
     *  accent-checked drawable. */
    private void refreshChipVisuals() {
        boolean ss = V2RayProfile.PROTOCOL_SHADOWSOCKS.equals(profile.protocol);
        boolean vmess = V2RayProfile.PROTOCOL_VMESS.equals(profile.protocol);
        boolean vless = V2RayProfile.PROTOCOL_VLESS.equals(profile.protocol);
        boolean trojan = V2RayProfile.PROTOCOL_TROJAN.equals(profile.protocol);

        styleChip(chipTrojan, trojan);
        styleChip(chipVless, vless);
        styleChip(chipVmess, vmess);
        styleChip(chipSs, ss);
        styleChip(chipTabForm, llForm.getVisibility() == View.VISIBLE);
        styleChip(chipTabJson, llJson.getVisibility() == View.VISIBLE);
        styleChip(chipSecNone, "none".equals(profile.security));
        styleChip(chipSecTls, "tls".equals(profile.security));
        styleChip(chipSecReality, "reality".equals(profile.security));

        styleChip(chipNetTcp, "tcp".equals(profile.network));
        styleChip(chipNetWs, "ws".equals(profile.network));
        styleChip(chipNetHttpUpgrade, "httpupgrade".equals(profile.network));
        styleChip(chipNetGrpc, "grpc".equals(profile.network));
        styleChip(chipNetXhttp, "xhttp".equals(profile.network));
        styleChip(chipNetKcp, "kcp".equals(profile.network));
        styleChip(chipNetH2, "h2".equals(profile.network));

        String enc = profile.encryption == null ? "" : profile.encryption;
        styleChip(chipVcAuto, vmess && "auto".equals(enc));
        styleChip(chipVcAes128, vmess && "aes-128-gcm".equals(enc));
        styleChip(chipVcCha20, vmess && "chacha20-poly1305".equals(enc));
        styleChip(chipVcNone, vmess && "none".equals(enc));
        styleChip(chipVcZero, vmess && "zero".equals(enc));
        styleChip(chipSsCha20, ss && ("chacha20-ietf-poly1305".equals(enc)
                || "chacha20-poly1305".equals(enc)));
        styleChip(chipSsAes256, ss && "aes-256-gcm".equals(enc));
        styleChip(chipSsAes128, ss && "aes-128-gcm".equals(enc));
        styleChip(chipSs2022Aes256, ss && "2022-blake3-aes-256-gcm".equals(enc));
        styleChip(chipSs2022Aes128, ss && "2022-blake3-aes-128-gcm".equals(enc));
        styleChip(chipSs2022Cha20, ss && "2022-blake3-chacha20-poly1305".equals(enc));

        styleChip(chipFlowNone, "xtls-rprx-vision".equals(profile.flow) ? false : true);
        styleChip(chipFlowVision, "xtls-rprx-vision".equals(profile.flow));
        styleChip(chipGrpcGun, !"multi".equals(profile.grpcMode));
        styleChip(chipGrpcMulti, "multi".equals(profile.grpcMode));
        styleChip(chipTcpNone, !"http".equals(profile.tcpHeaderType));
        styleChip(chipTcpHttp, "http".equals(profile.tcpHeaderType));

        styleChip(chipAlpnH2, csvHas(profile.alpn, "h2"));
        styleChip(chipAlpnHttp11, csvHas(profile.alpn, "http/1.1"));
        styleChip(chipAlpnH3, csvHas(profile.alpn, "h3"));

        String fp = profile.fingerprint == null ? "" : profile.fingerprint;
        styleChip(chipFpNone, fp.length() == 0);
        styleChip(chipFpChrome, "chrome".equals(fp));
        styleChip(chipFpFirefox, "firefox".equals(fp));
        styleChip(chipFpSafari, "safari".equals(fp));
        styleChip(chipFpIos, "ios".equals(fp));
        styleChip(chipFpAndroid, "android".equals(fp));
        styleChip(chipFpEdge, "edge".equals(fp));
        styleChip(chipFpRandom, "random".equals(fp));
        styleChip(chipFpRandomized, "randomized".equals(fp));

        styleChip(chipFragTlsHello, !"1-3".equals(profile.fragmentPackets));
        styleChip(chipFrag123, "1-3".equals(profile.fragmentPackets));
        styleChip(chipSnHttp, csvHas(profile.sniffingProtos, "http"));
        styleChip(chipSnTls, csvHas(profile.sniffingProtos, "tls"));
        styleChip(chipSnQuic, csvHas(profile.sniffingProtos, "quic"));

        String ll = profile.logLevel == null ? "warning" : profile.logLevel;
        styleChip(chipLogNone, "none".equals(ll));
        styleChip(chipLogError, "error".equals(ll));
        styleChip(chipLogWarning, "warning".equals(ll) || ll.length() == 0);
        styleChip(chipLogInfo, "info".equals(ll));
        styleChip(chipLogDebug, "debug".equals(ll));
    }

    private boolean csvHas(String csv, String value) {
        if (csv == null) return false;
        for (String s : csv.split("[,]")) {
            if (s.trim().equals(value)) return true;
        }
        return false;
    }

    private void styleChip(TextView chip, boolean selected) {
        chip.setBackground(getResources().getDrawable(selected
                ? R.drawable.tok_chip_checked : R.drawable.tok_chip_bg));
        chip.setTextColor(selected ? AceUi.onAccent(this) : AceUi.txt(this));
    }

    /**
     * Visibility engine: fields not relevant to the chosen protocol /
     * transport / security are hidden; labels and hints follow the protocol.
     */
    private void updateProtocolUi() {
        boolean ss = V2RayProfile.PROTOCOL_SHADOWSOCKS.equals(profile.protocol);
        boolean vmess = V2RayProfile.PROTOCOL_VMESS.equals(profile.protocol);
        boolean vless = V2RayProfile.PROTOCOL_VLESS.equals(profile.protocol);
        boolean trojan = V2RayProfile.PROTOCOL_TROJAN.equals(profile.protocol);
        String net = profile.network;
        boolean tls = "tls".equals(profile.security);
        boolean reality = "reality".equals(profile.security);

        // auth label + id rules + convert button
        if (ss) {
            lblAuth.setText("Password");
            etSecret.setHint("Password (Shadowsocks)");
        } else if (vmess || vless) {
            lblAuth.setText(vmess ? "ID (UUID)" : "ID (UUID)");
            etSecret.setHint("UUID or free text (≤ 30 bytes)");
        } else {
            lblAuth.setText("Password");
            etSecret.setHint("Password (trojan)");
        }
        boolean idField = vmess || vless;
        tvIdRule.setVisibility(idField ? View.VISIBLE : View.GONE);
        String secretText = etSecret.getText().toString().trim();
        boolean showConvert = idField && secretText.length() > 0
                && !Uuid5.isUuid(secretText);
        btnConvertUuid.setVisibility(showConvert ? View.VISIBLE : View.GONE);

        // per-protocol rows
        rowAlterId.setVisibility(vmess ? View.VISIBLE : View.GONE);
        lblVmessCipher.setVisibility(vmess ? View.VISIBLE : View.GONE);
        rowVmessCipher.setVisibility(vmess ? View.VISIBLE : View.GONE);
        lblCipher.setVisibility(ss ? View.VISIBLE : View.GONE);
        rowCipher.setVisibility(ss ? View.VISIBLE : View.GONE);
        rowUot.setVisibility(ss ? View.VISIBLE : View.GONE);
        lblFlow.setVisibility(vless || trojan ? View.VISIBLE : View.GONE);
        rowFlow.setVisibility(vless || trojan ? View.VISIBLE : View.GONE);
        rowEmail.setVisibility(trojan ? View.VISIBLE : View.GONE);

        // transport rows
        boolean pathTransport = "ws".equals(net) || "httpupgrade".equals(net)
                || "h2".equals(net) || "xhttp".equals(net);
        rowPathHost.setVisibility(pathTransport ? View.VISIBLE : View.GONE);
        if (pathTransport) {
            lblPath.setText("Path");
            lblHost.setText("ws".equals(net) ? "Host header" : "Host");
            // ACE: provider hints (Path/Host) — visible with the row
            if (tvHintPath != null) tvHintPath.setVisibility(View.VISIBLE);
            if (tvHintHost != null) tvHintHost.setVisibility(View.VISIBLE);
        }
        rowGrpc.setVisibility("grpc".equals(net) ? View.VISIBLE : View.GONE);
        rowGrpcAuthority.setVisibility("grpc".equals(net) ? View.VISIBLE : View.GONE);
        rowTcpHeader.setVisibility("tcp".equals(net) ? View.VISIBLE : View.GONE);
        rowTcpHttpFields.setVisibility("tcp".equals(net)
                && "http".equals(profile.tcpHeaderType) ? View.VISIBLE : View.GONE);
        rowKcp.setVisibility("kcp".equals(net) ? View.VISIBLE : View.GONE);
        rowMaxEarlyData.setVisibility("ws".equals(net) ? View.VISIBLE : View.GONE);

        // security rows — gated by what the core actually supports
        // (verified against Xray v26.11.9):
        //   trojan/vless refuse security=none; REALITY needs tcp/grpc/xhttp;
        //   the h2 transport was removed in v26 (use xhttp instead).
        boolean realityTransportOk = "tcp".equals(net) || "grpc".equals(net)
                || "xhttp".equals(net);
        chipNetH2.setVisibility(View.GONE); // removed transport — never offered
        chipSecNone.setVisibility(trojan || vless ? View.GONE : View.VISIBLE);
        chipSecReality.setVisibility((vless || trojan) && realityTransportOk
                ? View.VISIBLE : View.GONE);
        if ("h2".equals(net)) {
            profile.network = net = "tcp"; // migrate legacy h2 profiles
        }
        if ("none".equals(profile.security) && (trojan || vless)) {
            profile.security = "tls";
        } else if (reality && !((vless || trojan) && realityTransportOk)) {
            profile.security = tls ? "tls" : (trojan || vless ? "tls" : "none");
        }
        // recompute after gating so the panels match the effective security
        tls = "tls".equals(profile.security);
        reality = "reality".equals(profile.security);
        llTls.setVisibility(tls ? View.VISIBLE : View.GONE);
        llReality.setVisibility(reality ? View.VISIBLE : View.GONE);

        // mux / fragment / sniffing sub-rows
        rowMuxConcurrency.setVisibility(profile.muxEnabled ? View.VISIBLE : View.GONE);
        rowFragmentFields.setVisibility(profile.fragmentEnabled
                ? View.VISIBLE : View.GONE);
        rowSniffProtos.setVisibility(profile.sniffingEnabled
                ? View.VISIBLE : View.GONE);

        showInlineErrors();
    }

    /** Per-field inline errors from V2RayConfigBuilder.validateProfile. */
    private void showInlineErrors() {
        List<String> errors = V2RayConfigBuilder.validateProfile(profile);
        setErr(tvErrAddress, errors, "address");
        setErr(tvErrPort, errors, "port");
        setErr(tvErrSecret, errors, "secret", "encryption");
        setErr(tvErrPath, errors, "wsPath", "tcpHosts", "network");
        setErr(tvErrGrpc, errors, "grpcService", "grpcMode");
        setErr(tvErrPbk, errors, "pbk", "sid", "security");
    }

    private void setErr(TextView view, List<String> errors, String... fields) {
        String msg = null;
        for (String e : errors) {
            int c = e.indexOf(':');
            if (c <= 0) continue;
            String f = e.substring(0, c).trim();
            for (String want : fields) {
                if (want.equals(f)) {
                    msg = e.substring(c + 1).trim();
                    break;
                }
            }
            if (msg != null) break;
        }
        if (msg != null) {
            view.setVisibility(View.VISIBLE);
            view.setText(msg);
        } else {
            view.setVisibility(View.GONE);
        }
    }

    /** Pushes the profile into the Form fields (without re-syncing config). */
    private void reloadFormFromProfile() {
        syncingFormToConfig = true;
        try {
            etName.setText(profile.name);
            etAddress.setText(profile.address);
            etPort.setText(profile.port > 0 ? String.valueOf(profile.port) : "");
            etSecret.setText(profile.secret);
            etSni.setText(profile.sni);
            etWsPath.setText(profile.wsPath);
            etWsHost.setText(profile.wsHost);
            etGrpc.setText(profile.grpcService);
            etAlterId.setText(profile.alterId > 0
                    ? String.valueOf(profile.alterId) : "0");
            etLevel.setText(profile.level > 0 ? String.valueOf(profile.level) : "8");
            etEmail.setText(profile.email);
            etGrpcAuthority.setText(profile.grpcAuthority);
            etTcpHosts.setText(profile.tcpHosts);
            etTcpPath.setText(profile.tcpPath);
            etKcpHeader.setText(profile.kcpHeader);
            etKcpSeed.setText(profile.kcpSeed);
            etMaxEarlyData.setText(profile.maxEarlyData > 0
                    ? String.valueOf(profile.maxEarlyData) : "");
            etMuxConcurrency.setText(profile.muxConcurrency > 0
                    ? String.valueOf(profile.muxConcurrency) : "8");
            etFragLength.setText(profile.fragmentLength);
            etFragInterval.setText(profile.fragmentInterval);
            etDns.setText(profile.dnsServers);
            etProxyHost.setText(profile.proxyHost);
            etProxyPort.setText(profile.proxyPort > 0
                    ? String.valueOf(profile.proxyPort) : "");
            etPayload.setText(profile.payload);
            etPbk.setText(profile.pbk);
            etSid.setText(profile.sid);
            etSpx.setText(profile.spx);
            swMux.setChecked(profile.muxEnabled);
            swInsecure.setChecked(profile.allowInsecure);
            swUot.setChecked(profile.uot);
            swFragment.setChecked(profile.fragmentEnabled);
            swSniffing.setChecked(profile.sniffingEnabled);
            swBypassLan.setChecked(profile.bypassLan);
        } finally {
            syncingFormToConfig = false;
        }
    }

    /** Protocol change: load that protocol's template into the JSON tab and
     *  REFRESH the Form tab from it (never push stale fields of the previous
     *  protocol into the new template). */
    private void selectProtocol(String proto) {
        if (proto.equals(profile.protocol)) {
            refreshChipVisuals();
            return;
        }
        // Keep only the profile name and the optional proxy/payload section;
        // everything server-side comes from the new protocol's template.
        String keepName = profile.name;
        String keepProxyHost = profile.proxyHost;
        int keepProxyPort = profile.proxyPort;
        String keepPayload = profile.payload;
        String keepAddress = profile.address;
        int keepPort = profile.port;

        profile = new V2RayProfile();
        profile.name = keepName;
        profile.proxyHost = keepProxyHost;
        profile.proxyPort = keepProxyPort;
        profile.payload = keepPayload;
        // keep address/port too — usually the same server hosts all protocols
        profile.address = keepAddress;
        profile.port = keepPort;
        profile.protocol = proto;
        profile.network = V2RayProfile.PROTOCOL_SHADOWSOCKS.equals(proto) ? "tcp" : "ws";
        profile.security = V2RayProfile.PROTOCOL_SHADOWSOCKS.equals(proto)
                ? "none" : "tls";
        profile.encryption = V2RayProfile.PROTOCOL_SHADOWSOCKS.equals(proto)
                ? "chacha20-ietf-poly1305"
                : (V2RayProfile.PROTOCOL_VMESS.equals(proto) ? "auto" : "");
        profile.wsPath = "/" + proto + "-ws";

        try {
            JSONObject root = new JSONObject(V2RayTemplates.forProtocol(proto));
            V2RayConfigBuilder.applyForm(root, profile);
            configJson = root;
        } catch (Exception e) {
            status("could not load template: " + e.getMessage(), false);
        }
        refreshChipVisuals();
        renderJsonTab();
        reloadFormFromProfile();
        updateProtocolUi();
        refreshButtons();
        status("Switched to " + profile.badge()
                + " — fill in the server address, port and secret", true);
    }

    private void showTab(boolean form) {
        if (serverLocked) {
            llForm.setVisibility(View.GONE);
            llJson.setVisibility(View.GONE);
            return;
        }
        llForm.setVisibility(form ? View.VISIBLE : View.GONE);
        llJson.setVisibility(form ? View.GONE : View.VISIBLE);
        refreshChipVisuals();
        if (!form) {
            renderJsonTab();
        }
    }

    // ------------------------------------------------------------------
    // Two-way sync
    // ------------------------------------------------------------------

    /** Form fields -> profile -> config JSON; refreshes JSON tab + validity. */
    private void syncFormToConfig() {
        if (syncingFormToConfig) return;
        // ACE: for server-delivered profiles the config text is immutable —
        // only the display name is editable; nothing round-trips through the
        // form (the form fields are not even populated).
        if (serverManaged || serverLocked) {
            profile.name = etName.getText().toString().trim();
            return;
        }
        syncingFormToConfig = true;
        try {
            profile.name = etName.getText().toString().trim();
            profile.address = etAddress.getText().toString().trim();
            try {
                profile.port = Integer.parseInt(etPort.getText().toString().trim());
            } catch (Exception e) {
                profile.port = 0;
            }
            profile.secret = etSecret.getText().toString().trim();
            profile.sni = etSni.getText().toString().trim();
            profile.wsPath = etWsPath.getText().toString().trim();
            profile.wsHost = etWsHost.getText().toString().trim();
            profile.grpcService = etGrpc.getText().toString().trim();
            profile.alterId = parseInt(etAlterId.getText().toString(), 0);
            profile.level = parseInt(etLevel.getText().toString(), 8);
            profile.email = etEmail.getText().toString().trim();
            profile.grpcAuthority = etGrpcAuthority.getText().toString().trim();
            profile.tcpHosts = etTcpHosts.getText().toString().trim();
            profile.tcpPath = etTcpPath.getText().toString().trim();
            profile.kcpHeader = etKcpHeader.getText().toString().trim();
            profile.kcpSeed = etKcpSeed.getText().toString().trim();
            profile.maxEarlyData = parseInt(etMaxEarlyData.getText().toString(), 0);
            profile.muxConcurrency = parseInt(etMuxConcurrency.getText().toString(), 8);
            profile.fragmentLength = etFragLength.getText().toString().trim();
            profile.fragmentInterval = etFragInterval.getText().toString().trim();
            profile.dnsServers = etDns.getText().toString().trim();
            profile.proxyHost = etProxyHost.getText().toString().trim();
            profile.proxyPort = parseInt(etProxyPort.getText().toString(), 0);
            profile.payload = etPayload.getText().toString().trim();
            profile.pbk = etPbk.getText().toString().trim();
            profile.sid = etSid.getText().toString().trim();
            profile.spx = etSpx.getText().toString().trim();

            if (configJson == null) {
                configJson = new JSONObject(V2RayTemplates.forProtocol(profile.protocol));
            }
            V2RayConfigBuilder.applyForm(configJson, profile);
            renderJsonTab();
        } catch (Exception e) {
            status("form error: " + e.getMessage(), false);
        } finally {
            syncingFormToConfig = false;
            refreshButtons();
        }
    }

    private int parseInt(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    /** JSON tab -> profile -> Form fields. */
    private void applyJsonTab() {
        if (syncingJsonToForm) return;
        // ACE: the JSON tab is read-only for server-delivered profiles — the
        // config text is never replaced through the editor.
        if (serverManaged) {
            jsonValid = true;
            return;
        }
        String text = etJson.getText().toString();
        try {
            JSONObject root = V2RayConfigBuilder.parseStrict(text);
            syncingJsonToForm = true;
            try {
                V2RayConfigBuilder.readForm(root, profile);
                configJson = root;
                reloadFormFromProfile();
                refreshChipVisuals();
                updateProtocolUi();
            } finally {
                syncingJsonToForm = false;
            }
            tvJsonError.setVisibility(View.GONE);
            jsonValid = true;
        } catch (V2RayConfigBuilder.InvalidConfigException e) {
            jsonValid = false;
            tvJsonError.setVisibility(View.VISIBLE);
            tvJsonError.setText("Invalid JSON — " + e.getMessage()
                    + "\nSave, Test and Connect are disabled until it is fixed.");
        } catch (Exception e) {
            jsonValid = false;
            tvJsonError.setVisibility(View.VISIBLE);
            tvJsonError.setText("Invalid JSON — " + e.getMessage());
        }
        refreshButtons();
    }

    private void renderJsonTab() {
        if (configJson == null) return;
        String pretty = configJson.toString();
        try {
            pretty = new JSONObject(pretty).toString(2);
        } catch (Exception ignored) {
        }
        syncingJsonToForm = true;
        int cursor = etJson.getSelectionStart();
        etJson.setText(pretty);
        try {
            int pos = Math.min(Math.max(0, cursor), pretty.length());
            etJson.setSelection(pos);
        } catch (Exception ignored) {
        }
        syncingJsonToForm = false;
        jsonValid = true;
        tvJsonError.setVisibility(View.GONE);
    }

    private void refreshButtons() {
        if (serverLocked) {
            btnSave.setEnabled(false);
            btnTest.setEnabled(false);
            btnExport.setEnabled(false);
            btnExport.setVisibility(View.GONE);
            btnDuplicate.setEnabled(false);
            btnDelete.setEnabled(true);
            btnConnect.setEnabled(profile.configJson != null
                    && profile.configJson.trim().length() > 0);
            return;
        }
        if (serverManaged) {
            // ACE: server profiles have no address/port form fields — the
            // delivered config text (placeholders resolved at start) decides.
            boolean ok = !serverLocked && profile.configJson != null
                    && profile.configJson.trim().length() > 0;
            btnSave.setEnabled(!serverLocked);
            btnTest.setEnabled(ok);
            btnConnect.setEnabled(profile.configJson != null
                    && profile.configJson.trim().length() > 0);
            btnExport.setEnabled(false);
            btnExport.setVisibility(View.GONE);
            btnDuplicate.setEnabled(false);
            btnDelete.setEnabled(true);
            return;
        }
        boolean ok = jsonValid
                && etAddress.getText().toString().trim().length() > 0
                && profile.port > 0 && profile.port <= 65535;
        btnSave.setEnabled(true);
        btnTest.setEnabled(ok);
        btnConnect.setEnabled(ok);
        btnExport.setEnabled(jsonValid);
        btnDuplicate.setEnabled(jsonValid);
        btnDelete.setEnabled(true);
        int alpha = ok ? 255 : 140;
        btnTest.setAlpha(alpha / 255f);
        btnConnect.setAlpha(alpha / 255f);
    }

    private boolean ensureValidForActions() {
        try {
            V2RayConfigBuilder.validate(configJson == null ? "" : configJson.toString());
        } catch (V2RayConfigBuilder.InvalidConfigException e) {
            status("Invalid JSON — " + e.getMessage(), false);
            return false;
        }
        List<String> fieldErrors = V2RayConfigBuilder.validateProfile(profile);
        if (!fieldErrors.isEmpty()) {
            StringBuilder sb = new StringBuilder("Fix these fields first:");
            for (String e : fieldErrors) {
                sb.append("\n• ").append(e.replaceFirst("^[a-zA-Z]+: ", ""));
            }
            status(sb.toString(), false);
            return false;
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------

    /** @param toastMsg true to show a saved toast. */
    private void saveProfile(boolean toastMsg) {
        if (serverLocked) {
            status("Locked profile — editing is disabled", false);
            return;
        }
        syncFormToConfig();
        // ACE: server-delivered configs (placeholders as text) cannot pass
        // the strict local validator — the core itself validates at start.
        if (!serverManaged && !ensureValidForActions()) return;
        if (profile.name == null || profile.name.trim().length() == 0) {
            profile.name = profile.badge() + " " + profile.address;
        }
        V2RayProfileStore.save(this, profile);
        if (toastMsg) {
            status("Saved — " + profile.summary(), true);
            toast("Profile saved (encrypted on device)");
        }
    }

    private void testConnection() {
        if (serverLocked) {
            status("Locked profile — testing is disabled", false);
            return;
        }
        saveProfile(false);
        if (!ensureValidForActions()) return;
        status("Testing connection…", true);
        btnTest.setEnabled(false);
        // ACE: locked server profiles have no Test — its steps must not run
        // the managed config outside the supervised tunnel flow.
        if (serverLocked) {
            btnTest.setEnabled(true);
            status("Managed server profile — testing is disabled", false);
            return;
        }
        final V2RayProfile snapshot;
        try {
            snapshot = V2RayProfile.fromJson(profile.toJson());
        } catch (org.json.JSONException impossible) {
            // ensureValidForActions() already rejected unparsable JSON.
            btnTest.setEnabled(true);
            return;
        }
        new Thread(() -> {
            String result;
            boolean ok;
            try {
                // ACE: the test now runs through the copied v2rayNG runtime —
                // the Xray core loads the exact runtime JSON the tunnel will
                // use and measures a real request through the outbound.
                int relayPort = 0;
                if (snapshot.usesPayloadProxy()) {
                    relayPort = com.nusantara.mdevz.v2ray.PayloadRelay.start(
                            snapshot.proxyHost, snapshot.proxyPort,
                            snapshot.address, snapshot.port, snapshot.payload);
                }
                String runtimeJson = V2RayConfigBuilder.buildRuntime(
                        snapshot.configJson,
                        com.nusantara.injector.v2ray.AceV2RayBridge.SOCKS_PORT,
                        com.nusantara.injector.v2ray.AceV2RayBridge.HTTP_PORT,
                        relayPort);
                // ACE: geo rules need geoip.dat/geosite.dat — show the
                // user-facing "tap to fix" text instead of a raw Xray error.
                String geoProblem = com.nusantara.injector.v2ray.AceGeoDataManager
                        .precheckForConfig(getApplicationContext(), runtimeJson);
                if (geoProblem != null) {
                    com.nusantara.mdevz.v2ray.PayloadRelay.stop();
                    result = geoProblem;
                    ok = false;
                } else {
                    long ms = com.nusantara.injector.v2ray.AceV2RayBridge.testConfig(runtimeJson);
                    com.nusantara.mdevz.v2ray.PayloadRelay.stop();
                    result = "OK — core accepted the config, delay " + (ms >= 0 ? ms + " ms" : "(no reply)");
                    ok = true;
                }
            } catch (Exception e) {
                com.nusantara.mdevz.v2ray.PayloadRelay.stop();
                String m = e.getMessage();
                if (m == null || m.trim().isEmpty()) m = e.getClass().getSimpleName();
                result = m;
                ok = false;
            }
            final String msg = result;
            final boolean success = ok;
            runOnUiThread(() -> {
                btnTest.setEnabled(true);
                status(msg, success);
            });
        }, "v2ray-test").start();
    }

    private void connectNow() {
        saveProfile(false);
        // ACE: server-delivered configs (placeholders as text) are validated
        // by the core at start — the strict local validator would reject the
        // unparseable placeholder form and block a working config.
        if (!serverManaged && !serverLocked && !ensureValidForActions()) return;
        if (serverManaged
                && (profile.configJson == null || profile.configJson.trim().length() == 0)) {
            toast("No server config stored — tap the server in the list again");
            return;
        }
        if (SkStatus.isTunnelActive()) {
            toast("Disconnect the current tunnel first");
            return;
        }
        V2RayProfileStore.setActive(this, profile.id);
        // Make V2Ray the tunnel type and start through the normal service flow.
        new Settings(this).getPrefsPrivate().edit()
                .putInt(com.nusantara.mdevz.config.SettingsConstants.TUNNELTYPE_KEY,
                        com.nusantara.mdevz.config.SettingsConstants.bTUNNEL_TYPE_V2RAY)
                .commit();
        toast("Connecting — watch the home screen for status (connecting / "
                + "connected / retrying)");
        TunnelManagerHelper.startSocksHttp(this);
        setResult(RESULT_OK);
        finish();
    }

    // ACE: import was REMOVED from the editor on purpose — loading an
    // imported config into the form fields exposed its address/secret.
    // Import now lives in "My V2Ray profiles" next to Create, and imported
    // profiles are saved locked (details never rendered, never editable).

    private void showExportDialog() {
        // ACE: V2Ray profiles export through the .acei format ONLY (locked by
        // default) — raw JSON files and share links are gone. Server-delivered
        // profiles can never be exported.
        if (serverManaged || serverLocked) {
            status("Locked profiles cannot be exported", false);
            return;
        }
        try {
            byte[] payload = com.nusantara.mdevz.config.ConfigParser.buildV2RayAcei(
                    this, profile, null, true);
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/octet-stream");
            String safe = profile.name.replaceAll("[^A-Za-z0-9._-]", "_");
            i.putExtra(Intent.EXTRA_TITLE,
                    (safe.length() > 0 ? safe : "v2ray") + ".acei");
            pendingAceiPayload = payload;
            startActivityForResult(
                    Intent.createChooser(i, "Export .acei config (locked)"),
                    REQ_EXPORT_FILE);
        } catch (Exception e) {
            status("Export failed: " + e.getMessage(), false);
        }
    }

    /** ACE: .acei export payload built before the SAF picker (written on OK). */
    private byte[] pendingAceiPayload = null;

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == REQ_EXPORT_FILE) {
            try (java.io.OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) return;
                if (pendingAceiPayload == null) {
                    status("Nothing to export", false);
                    return;
                }
                out.write(pendingAceiPayload);
                out.flush();
                pendingAceiPayload = null;
                status("Exported .acei file (locked)", true);
            } catch (Exception e) {
                status("could not write file: " + e.getMessage(), false);
            }
        }
    }

    // ------------------------------------------------------------------
    // Small helpers
    // ------------------------------------------------------------------

    private void status(String msg, boolean positive) {
        tvStatus.setVisibility(View.VISIBLE);
        tvStatus.setText(msg);
        tvStatus.setTextColor(positive ? AceUi.success(this) : AceUi.danger(this));
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
