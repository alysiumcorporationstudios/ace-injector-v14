package com.nusantara.injector.view;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.View.OnClickListener;
import android.widget.AdapterView;
import android.widget.AdapterView.OnItemSelectedListener;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.RelativeLayout;
import android.widget.Spinner;
import android.widget.Toast;
import java.net.URL;
import java.util.Random;
import vpn.aceinjector.by.toxicdeemodder.R;

public class PayloadGenerator extends RelativeLayout
        implements OnClickListener, OnItemSelectedListener, RadioGroup.OnCheckedChangeListener,
        CompoundButton.OnCheckedChangeListener {
    public interface OnDismissListener {
        void onDismiss(String payload);
    }

    public static final String URL_HOST = "URL_HOST";
    public static final String INJECT_METHOD = "SELECTED_INJECT_METHOD";
    public static final String REQUEST_METHOD = "SELECTED_REQUEST_METHOD";
    public static final String METHOD = "METHOD";
    public static final String QUERY_MODE = "QUERY_MODE";
    public static final String ONLINE_HOST = "ONLINE_HOST";
    public static final String FORWARD_HOST = "FORWARD_HOST";
    public static final String REVERSE_PROXY = "REVERSE_PROXY";
    public static final String KEEP_ALIVE = "KEEP_ALIVE";
    public static final String DUAL_CONNECT = "DUAL_CONNECT";
    public static final String FULL_HOST = "FULL_HOST";
    public static final String SPLIT_MODE = "SPLIT_MODE";
    public static final String USER_AGENT = "USER_AGENT";
    public static final String PAYLOAD_PRESET = "PAYLOAD_PRESET";

    private Context context;
    private OnDismissListener listener;
    private SharedPreferences prefs;
    private SharedPreferences.Editor editor;
    private EditText url_host;
    private Spinner request_method, inject_method, preset_spinner;
    private RadioGroup query_mode, split_mode;
    private android.widget.CompoundButton online_host, forward_host, reverse_proxy, keep_alive, full_host, dual_connect;
    private android.widget.CompoundButton cb_user_agent, cb_random_case;
    private Button generate_btn;

    private String[] PRESETS = { "Custom", "SA Vodacom", "SA MTN", "SA Telkom", "SA CellC",
            "Universal", "Gaming" };
    private String[][] PRESET_HOSTS = { { "" }, { "internet.vodacom.co.za", "cdn.vodacom.co.za" },
            { "mtn.co.za", "zero.mtn.co.za", "cdn.whatsapp.net" },
            { "telkom.co.za", "secure.telkom.co.za" }, { "cellc.co.za" },
            { "google.com", "gstatic.com", "youtube.com" },
            { "play.googleapis.com", "pubgmobile.live.com" } };

    public PayloadGenerator(Context context) {
        super(context);
        this.context = context;
        init();
    }

    public void setDismissListener(OnDismissListener l) {
        listener = l;
    }

    private void init() {
        prefs = PreferenceManager.getDefaultSharedPreferences(context);
        editor = prefs.edit();
        View v = LayoutInflater.from(context).inflate(R.layout.payload_generator_dialog, null);
        url_host = (EditText) findId(v, R.id.url_host);
        split_mode = (RadioGroup) findId(v, R.id.split_group);
        request_method = (Spinner) findId(v, R.id.request_method);
        inject_method = (Spinner) findId(v, R.id.inject_method);
        query_mode = (RadioGroup) findId(v, R.id.query_mode);
        online_host = (android.widget.CompoundButton) findId(v, R.id.online_host);
        forward_host = (android.widget.CompoundButton) findId(v, R.id.forward_host);
        reverse_proxy = (android.widget.CompoundButton) findId(v, R.id.reverse_proxy);
        keep_alive = (android.widget.CompoundButton) findId(v, R.id.keep_alive);
        full_host = (android.widget.CompoundButton) findId(v, R.id.full_host);
        dual_connect = (android.widget.CompoundButton) findId(v, R.id.dual_connect);
        cb_user_agent = (android.widget.CompoundButton) findId(v, R.id.cb_user_agent);
        cb_random_case = (android.widget.CompoundButton) findId(v, R.id.cb_random_case);
        preset_spinner = (Spinner) findId(v, R.id.preset_spinner);
        generate_btn = (Button) findId(v, R.id.generate_payload);

        request_method.setAdapter(getRequestAdapter());
        inject_method.setAdapter(getInjectAdapter());

        if (preset_spinner != null) {
            preset_spinner.setAdapter(getPresetAdapter());
            preset_spinner.setOnItemSelectedListener(new OnItemSelectedListener() {
                public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                    if (pos > 0 && pos < PRESET_HOSTS.length) {
                        String[] h = PRESET_HOSTS[pos];
                        String rh = h[new Random().nextInt(h.length)];
                        if (url_host.getText().toString().trim().isEmpty())
                            url_host.setText(rh);
                        applyPreset(pos);
                    }
                    editor.putInt(PAYLOAD_PRESET, pos).apply();
                }

                public void onNothingSelected(AdapterView<?> p) {
                }
            });
            preset_spinner.setSelection(prefs.getInt(PAYLOAD_PRESET, 0));
        }

        url_host.setText(prefs.getString(URL_HOST, ""));
        request_method.setSelection(prefs.getInt(REQUEST_METHOD, 2));
        inject_method.setSelection(prefs.getInt(INJECT_METHOD, 1));
        online_host.setChecked(prefs.getBoolean(ONLINE_HOST, true));
        forward_host.setChecked(prefs.getBoolean(FORWARD_HOST, true));
        reverse_proxy.setChecked(prefs.getBoolean(REVERSE_PROXY, false));
        keep_alive.setChecked(prefs.getBoolean(KEEP_ALIVE, true));
        full_host.setChecked(prefs.getBoolean(FULL_HOST, false));
        dual_connect.setChecked(prefs.getBoolean(DUAL_CONNECT, true));
        if (cb_user_agent != null)
            cb_user_agent.setChecked(prefs.getBoolean(USER_AGENT, true));

        split_mode.setOnCheckedChangeListener(this);
        request_method.setOnItemSelectedListener(this);
        inject_method.setOnItemSelectedListener(this);
        query_mode.setOnCheckedChangeListener(this);
        generate_btn.setOnClickListener(this);
        addView(v);
    }

    private void applyPreset(int p) {
        if (p == 1 || p == 2) {
            online_host.setChecked(true);
            forward_host.setChecked(true);
            dual_connect.setChecked(true);
            keep_alive.setChecked(true);
        } else if (p == 3 || p == 4) {
            online_host.setChecked(true);
            forward_host.setChecked(true);
            keep_alive.setChecked(true);
            dual_connect.setChecked(false);
        } else if (p == 6) {
            online_host.setChecked(false);
            forward_host.setChecked(false);
            dual_connect.setChecked(true);
            keep_alive.setChecked(true);
        }
    }

    private View findId(View v, int id) {
        return v.findViewById(id);
    }

    public void onClick(View p1) {
        String url = url_host.getText().toString().trim();
        if (TextUtils.isEmpty(url)) {
            showToast("Bug Host empty");
            return;
        }
        String clean = url.replace("http://", "").replace("https://", "").split("/")[0];
        if (!clean.contains(".")) {
            showToast("Invalid host");
            return;
        }
        editor.putString(URL_HOST, url);
        editor.putBoolean(ONLINE_HOST, online_host.isChecked());
        editor.putBoolean(FORWARD_HOST, forward_host.isChecked());
        editor.putBoolean(REVERSE_PROXY, reverse_proxy.isChecked());
        editor.putBoolean(KEEP_ALIVE, keep_alive.isChecked());
        editor.putBoolean(FULL_HOST, full_host.isChecked());
        editor.putBoolean(DUAL_CONNECT, dual_connect.isChecked());
        if (cb_user_agent != null)
            editor.putBoolean(USER_AGENT, cb_user_agent.isChecked());
        editor.putInt(INJECT_METHOD, inject_method.getSelectedItemPosition());
        editor.apply();
        String payload = getPayload();
        if (listener != null)
            listener.onDismiss(payload);
        showToast("Payload generated!");
    }

    private String getHost() {
        String i = url_host.getText().toString().trim();
        if (!i.startsWith("http"))
            i = "http://" + i;
        return i;
    }

    private String getHostHeader() {
        String input = url_host.getText().toString().trim();
        String hostOnly = input.replace("http://", "").replace("https://", "").split("/")[0];
        try {
            URL u = new URL("http://" + input);
            hostOnly = full_host.isChecked() ? "http://" + u.getHost() + "/" : u.getHost();
            if (TextUtils.isEmpty(hostOnly))
                hostOnly = input.split("/")[0];
        } catch (Exception e) {
        }
        return hostOnly.trim();
    }

    private String getPayload() {
        String urlHeader = getHostHeader();
        String fullUrl = getHost();
        String server = "[host_port]";
        String crlf = "[crlf]";
        String proto = "[protocol]";
        String split = "";
        if (split_mode != null && split_mode.getCheckedRadioButtonId() == R.id.split_delay)
            split = "[delay_split]";

        boolean randomCase = cb_random_case != null && cb_random_case.isChecked();

        String hostHead = buildHeader("Host", urlHeader, randomCase);
        String onlineHead = online_host.isChecked()
                ? buildHeader("X-Online-Host", urlHeader, randomCase)
                : "";
        String forwardHead = forward_host.isChecked()
                ? buildHeader("X-Forward-Host", urlHeader, randomCase)
                : "";
        String reverseHead = reverse_proxy.isChecked()
                ? buildHeader("X-Forwarded-For", urlHeader, randomCase)
                : "";
        String uaHead = (cb_user_agent != null && cb_user_agent.isChecked())
                ? buildHeader("User-Agent", getRandomUA(), randomCase)
                : "";
        String keepAliveHead = keep_alive.isChecked()
                ? buildHeader("Connection", "Keep-Alive", randomCase) + crlf
                        + buildHeader("Keep-Alive", "timeout=30", randomCase)
                : buildHeader("Connection", "close", randomCase);
        String dualConnect = dual_connect.isChecked()
                ? "CONNECT " + server + " " + proto + crlf + crlf
                : crlf;

        String reqMethod = (String) request_method.getSelectedItem();
        if (TextUtils.isEmpty(reqMethod))
            reqMethod = "GET";
        if (randomCase)
            reqMethod = randomCase(reqMethod);

        int mQuery = 0;
        if (query_mode != null && query_mode.getCheckedRadioButtonId() != -1)
            mQuery = query_mode.indexOfChild(findViewById(query_mode.getCheckedRadioButtonId()));
        String serverLine = setup(server, mQuery, urlHeader, crlf);

        int injectPos = inject_method.getSelectedItemPosition();
        String httpVer = injectPos == 0 ? "HTTP/1.0" : injectPos == 2 ? "HTTP/2.0" : "HTTP/1.1";
        if (randomCase)
            httpVer = randomCase(httpVer);

        String methodLine;
        if (reqMethod.equalsIgnoreCase("CONNECT") || reqMethod.equalsIgnoreCase("HTTP-BUG")) {
            methodLine = reqMethod + " " + serverLine;
        } else {
            String target = full_host.isChecked() ? fullUrl : "/";
            if (mQuery == 1)
                target = "http://" + urlHeader + "@" + server + "/";
            else if (mQuery == 2)
                target = "http://" + server + "@" + urlHeader + "/";
            methodLine = reqMethod + " " + target + " " + httpVer + crlf;
        }

        StringBuilder payload = new StringBuilder();
        payload.append(methodLine);
        if (!methodLine.endsWith(crlf))
            payload.append(crlf);
        payload.append(hostHead).append(crlf);
        if (!onlineHead.isEmpty())
            payload.append(onlineHead).append(crlf);
        if (!forwardHead.isEmpty())
            payload.append(forwardHead).append(crlf);
        if (!reverseHead.isEmpty())
            payload.append(reverseHead).append(crlf);
        if (!uaHead.isEmpty())
            payload.append(uaHead).append(crlf);
        payload.append(keepAliveHead).append(crlf);
        if (!split.isEmpty())
            payload.append(split).append(crlf);
        payload.append(dualConnect);
        return payload.toString();
    }

    private String buildHeader(String k, String v, boolean rc) {
        if (rc)
            k = randomCase(k);
        return k + ": " + v;
    }

    private String randomCase(String s) {
        Random r = new Random();
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray())
            sb.append(r.nextBoolean() ? Character.toUpperCase(c) : Character.toLowerCase(c));
        return sb.toString();
    }

    private String getRandomUA() {
        String[] uas = {
                "Mozilla/5.0 (Linux; Android 13; SM-A536B) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile",
                "WhatsApp/2.23.20.76 A", "Dalvik/2.1.0 (Linux; U; Android 13)" };
        return uas[new Random().nextInt(uas.length)];
    }

    private String setup(String server, int mQuery, String url, String crlf) {
        String proto = "[protocol]";
        if (mQuery == 1)
            return url + "@" + server + " " + proto + crlf;
        if (mQuery == 2)
            return server + "@" + url + " " + proto + crlf;
        return server + " " + proto + crlf;
    }

    public void onItemSelected(AdapterView<?> p1, View p2, int p3, long p4) {
        if (p1.getId() == R.id.request_method) {
            editor.putInt(REQUEST_METHOD, p3).apply();
            editor.putString(METHOD, (String) p1.getSelectedItem()).apply();
        }
    }

    public void onNothingSelected(AdapterView<?> p1) {
    }

    public void onCheckedChanged(RadioGroup p1, int p2) {
        int idx = p1.indexOfChild((RadioButton) p1.findViewById(p2));
        if (idx >= 0) {
            if (p1.getId() == R.id.query_mode)
                editor.putInt(QUERY_MODE, idx).apply();
            else
                editor.putInt(SPLIT_MODE, idx).apply();
        }
    }

    public void onCheckedChanged(CompoundButton p1, boolean p2) {
    }

    private ArrayAdapter<String> getInjectAdapter() {
        String[] i = { "HTTP/1.0", "HTTP/1.1", "HTTP/2.0" };
        ArrayAdapter<String> a = new ArrayAdapter<>(context, R.layout.item, i);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return a;
    }

    private ArrayAdapter<String> getRequestAdapter() {
        String[] r = { "HTTP-BUG", "CONNECT", "GET", "POST", "HEAD", "PUT", "OPTIONS", "DELETE" };
        ArrayAdapter<String> a = new ArrayAdapter<>(context, R.layout.item, r);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return a;
    }

    private ArrayAdapter<String> getPresetAdapter() {
        ArrayAdapter<String> a = new ArrayAdapter<>(context, R.layout.item, PRESETS);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return a;
    }

    private void showToast(String m) {
        Toast.makeText(context, m, Toast.LENGTH_SHORT).show();
    }
}