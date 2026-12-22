package com.nusantara.injector;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.preference.PreferenceManager;
import android.provider.Settings;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.Toolbar;
import android.text.TextUtils;
import android.text.method.ScrollingMovementMethod;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.nusantara.injector.util.TutorialHelper;
import com.nusantara.injector.util.Worker2;
import com.nusantara.injector.util.WorkerAction;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import vpn.aceinjector.by.toxicdeemodder.R;

public class HostChecker extends AppCompatActivity {
    private static final String TAG = "HostChecker";
    private static final String AGENT_URL = "https://deepimagix-self-trained2.hf.space/agent/stream";

    private ArrayAdapter<String> adapter;
    private ArrayList<String> arrayList;
    private Button btnSubmit;
    private Button btnAskAI;
    private EditText bugHost;
    private android.widget.CompoundButton direct;
    private String domain;
    private String ipProxy;
    private ListView list;
    private LinearLayout main;
    private String method;
    private String portProxy;
    private EditText proxy;
    private SharedPreferences sp;
    private Spinner spinner;
    private Handler mHandler = new Handler();
    private int night_mode;
    private TextView tvResultSummary;
    private TextView tvAiResponse;
    private View aiDivider;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private String lastFullLog = "";
    private int lastCode = -1;
    private long lastLatency = 0;
    private String lastIP = "";

    @Override
    public void onPause() {
        super.onPause();
        savePreferences("hostChecker", this.bugHost.getText().toString().trim());
        savePreferences("proxyChecker", this.proxy.getText().toString().trim());
    }

    @Override
    public void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        setContentView(R.layout.activity_hc);
        Toolbar mToolbar = (Toolbar) findViewById(R.id.toolbar_main);
        setSupportActionBar(mToolbar);
        if (getSupportActionBar()!= null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("Host Checker Pro");
        }
        if (mToolbar!= null) mToolbar.setNavigationOnClickListener(v -> finish());

        this.main = (LinearLayout) findViewById(R.id.mainV);
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(this);
        setModoNoturno(this);

        this.list = (ListView) findViewById(R.id.listLogs);
        this.arrayList = new ArrayList();
        this.adapter = new ArrayAdapter(getApplicationContext(), R.layout.list_text, this.arrayList);
        this.list.setAdapter(this.adapter);

        tvResultSummary = (TextView) findViewById(R.id.tvResultSummary);
        tvAiResponse = (TextView) findViewById(R.id.tvAiResponse);
        btnAskAI = (Button) findViewById(R.id.buttonAskAI);
        aiDivider = findViewById(R.id.aiDivider);

        this.bugHost = (EditText) findViewById(R.id.editTextUrl);
        this.proxy = (EditText) findViewById(R.id.editTextProxy);
        this.spinner = (Spinner) findViewById(R.id.spinnerRequestMethod);
        // Themed spinner: readable text, rounded popup and the selected item highlighted
        // (the stock adapter drew a black popup with no sign of what was picked).
        final String[] methods = getResources().getStringArray(R.array.request);
        ArrayAdapter<String> methodAdapter = new ArrayAdapter<String>(this,
                R.layout.item_hc_spinner, methods) {
            @Override
            public View getDropDownView(int position, View convertView,
                                        android.view.ViewGroup parent) {
                TextView t = (TextView) LayoutInflater.from(getContext())
                        .inflate(R.layout.item_hc_spinner_dropdown, parent, false);
                boolean sel = position == spinner.getSelectedItemPosition();
                t.setText((sel ? "\u2713  " : "      ") + getItem(position));
                if (sel) {
                    t.setTypeface(null, android.graphics.Typeface.BOLD);
                    t.setTextColor(getResources().getColor(R.color.accent_blue));
                    t.setBackgroundColor(0x1F04D000);
                }
                return t;
            }
        };
        methodAdapter.setDropDownViewResource(R.layout.item_hc_spinner_dropdown);
        this.spinner.setAdapter(methodAdapter);
        this.direct = (android.widget.CompoundButton) findViewById(R.id.checkBoxDirectRequest);
        this.btnSubmit = (Button) findViewById(R.id.buttonSearch);

        if (tvAiResponse!= null) {
            tvAiResponse.setMovementMethod(new ScrollingMovementMethod());
        }

        bugHost.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
            }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });
        proxy.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
            }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });

        list.setOnItemLongClickListener((parent, view, position, id) -> {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip = ClipData.newPlainText("Log", ((TextView) view).getText());
            clipboard.setPrimaryClip(clip);
            Toast.makeText(HostChecker.this, "Copied", Toast.LENGTH_SHORT).show();
            return true;
        });

        this.direct.setOnClickListener(v -> {
            SharedPreferences.Editor edit = PreferenceManager.getDefaultSharedPreferences(getApplicationContext()).edit();
            edit.putBoolean("Xen", direct.isChecked());
            edit.apply();
            proxy.setEnabled(!direct.isChecked());
        });

        this.btnSubmit.setOnClickListener(v -> {
            if (bugHost.getText().toString().trim().isEmpty()) {
                Toast.makeText(getApplicationContext(), "Please fill the URL", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!direct.isChecked() && proxy.getText().toString().trim().isEmpty()) {
                Toast.makeText(getApplicationContext(), "Fill proxy or select direct", Toast.LENGTH_SHORT).show();
                return;
            }
            startCheck();
        });

        btnAskAI.setOnClickListener(v -> {
            if (lastFullLog.isEmpty()) {
                Toast.makeText(this, "Run a check first", Toast.LENGTH_SHORT).show();
                return;
            }
            askAiSummary();
        });

        if (sharedPreferences.getBoolean("Xen", false)) {
            this.direct.setChecked(true);
            this.proxy.setEnabled(false);
        }

        // ===== TUTORIAL FIXED - NO LIBRARY, WORKS WITH SDK 34 / 31 / SUPPORT 25 =====
        String[] titles = {"Bug Host / SNI", "Proxy", "Direct Mode", "Method", "Check Host", "Ask AI"};
        String[] descs = {
                "Press here to enter your bug host. Ex: cdn.whatsapp.net\nThis will be used as SNI / Host header.",
                "Press here to enter proxy IP:PORT\nEx: 102.132.XXX.XXX:8080\nLeave empty if using Direct.",
                "Check here for DIRECT request without proxy.\nGood for testing if host is open.",
                "Press here to select GET, HEAD, etc.",
                "Press here to start checking if host is injectable.\n200, 301, 302 = Good!",
                "After check, press here to let ASPIRE AI explain if host is good for VPN.\nAI will tell you if it's injectable, what code means, best payload."
        };
        TutorialHelper.show(this, "host_checker_tutorial_shown", titles, descs);
    }

    private SharedPreferences getPrefs() {
        return PreferenceManager.getDefaultSharedPreferences(this);
    }

    private void askAiSummary() {
        btnAskAI.setEnabled(false);
        btnAskAI.setText("Asking...");
        if (aiDivider!= null) aiDivider.setVisibility(View.VISIBLE);
        tvAiResponse.setVisibility(View.VISIBLE);
        tvAiResponse.setText("ASPIRE AI is analyzing...\n\n" + lastFullLog.substring(0, Math.min(600, lastFullLog.length())));

        executor.execute(() -> {
            HttpURLConnection connection = null;
            try {
                String goal = "Summarize this Host Checker result for VPN injection. Host: " + domain +
                        " Code: " + lastCode + " Latency: " + lastLatency + "ms IP: " + lastIP +
                        "\n\nFull logs:\n" + lastFullLog +
                        "\n\nExplain: 1) Is it injectable? 2) What does code mean? 3) Best payload type? 4) Quick fix. Keep short 5 lines max.";

                JSONObject body = new JSONObject();
                body.put("user_id", phoneId(this));
                body.put("goal", goal);
                body.put("context", "You are ASPIRE AI inside Nusantara ACE Injector. Analyze ONLY VPN host checker logs. Tell if host good for SNI bug. 200,301,302,101 = injectable. Be concise with emoji. Max 100 words.");
                body.put("model_id", "neurones-flash-2.0");
                body.put("max_steps", 2);

                connection = (HttpURLConnection) new URL(AGENT_URL).openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(60000);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                byte[] req = body.toString().getBytes("UTF-8");
                connection.setFixedLengthStreamingMode(req.length);
                OutputStream out = connection.getOutputStream();
                out.write(req);
                out.close();

                int code = connection.getResponseCode();
                InputStream stream = code >= 200 && code < 300? connection.getInputStream() : connection.getErrorStream();
                if (stream == null) throw new Exception("HTTP " + code);
                BufferedReader reader = new BufferedReader(new InputStreamReader(stream, "UTF-8"));
                StringBuilder result = new StringBuilder();
                String line;
                while ((line = reader.readLine())!= null) {
                    if (!line.startsWith("data: ")) continue;
                    String payload = line.substring(6).trim();
                    try {
                        JSONObject event = new JSONObject(payload);
                        String type = event.optString("type");
                        if ("result".equals(type)) result.append(event.optString("content"));
                        else if ("done".equals(type) && event.has("content")) {
                            result.setLength(0);
                            result.append(event.optString("content"));
                        } else if ("error".equals(type)) {
                            result.setLength(0);
                            result.append(event.optString("content", "Agent error"));
                        }
                    } catch (Exception ignored) {}
                }
                final String answer = result.length() == 0? "No AI response." : result.toString();
                runOnUiThread(() -> {
                    tvAiResponse.setText(answer);
                    btnAskAI.setEnabled(true);
                    btnAskAI.setText("Ask AI");
                });

            } catch (Exception e) {
                runOnUiThread(() -> {
                    tvAiResponse.setText("AI Error: " + e.getMessage() + "\nRaw: " + lastCode + " in " + lastLatency + "ms");
                    btnAskAI.setEnabled(true);
                    btnAskAI.setText("Ask AI");
                });
            } finally {
                if (connection!= null) connection.disconnect();
            }
        });
    }

    private static String phoneId(Context context) {
        String id = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);
        return TextUtils.isEmpty(id)? "android-unknown" : id;
    }

    public final void showMessage(String str) {
        Toast.makeText(getApplicationContext(), str, Toast.LENGTH_SHORT).show();
    }

    private void savePreferences(String key, String value) {
        if (this.sp == null) sp = PreferenceManager.getDefaultSharedPreferences(this);
        sp.edit().putString(key, value).apply();
    }

    public void setModoNoturno(Context context) {
        night_mode = new com.nusantara.mdevz.config.Settings(this).getModoNoturno().equals("on")? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO;
        AppCompatDelegate.setDefaultNightMode(night_mode);
    }

    public void startCheck() {
        String obj = this.spinner.getSelectedItem().toString();
        this.btnSubmit.setEnabled(false);
        btnAskAI.setAlpha(0.5f);
        if (aiDivider!= null) aiDivider.setVisibility(View.GONE);
        tvAiResponse.setVisibility(View.GONE);
        this.arrayList.clear();

        String trim = this.proxy.getText().toString().trim();
        if (trim.contains(":")) {
            String[] split = trim.split(":");
            this.ipProxy = split[0].trim();
            this.portProxy = split.length > 1? split[1].trim() : "80";
        } else {
            this.ipProxy = trim;
            this.portProxy = "80";
        }

        String editable = bugHost.getText().toString().trim();
        String cleanHost = editable.replace("http://", "").replace("https://", "").split("/")[0].trim();
        this.domain = cleanHost;

        arrayList.add("Target: " + domain);
        arrayList.add("Method: " + obj);
        arrayList.add(direct.isChecked()? "Mode: DIRECT" : "Proxy: " + ipProxy + ":" + portProxy);
        adapter.notifyDataSetChanged();

        if (tvResultSummary!= null) tvResultSummary.setText("Checking " + domain + "...");

        new Worker2(new WorkerAction() {
            private HttpURLConnection conn;
            String fullLog = "";
            int responseCode = -1;
            String responseMessage = "";
            long latency = 0;
            String resolvedIP = "unknown";
            String finalResult = "";

            @Override
            public void runLast() {
                mHandler.post(() -> {
                    lastFullLog = fullLog;
                    lastCode = responseCode;
                    lastLatency = latency;
                    lastIP = resolvedIP;

                    if (fullLog.isEmpty() && responseCode == -1) {
                        arrayList.add("❌ FAILED TO CONNECT");
                        adapter.notifyDataSetChanged();
                        if (tvResultSummary!= null) tvResultSummary.setText("❌ FAILED");
                    } else {
                        for (String line : fullLog.split("\n")) if (!line.trim().isEmpty()) arrayList.add(line);
                        arrayList.add("━━━━━━━━━━━━━━━━━━━━━━━");
                        arrayList.add("📊 " + finalResult + " • " + responseCode + " in " + latency + "ms");
                        arrayList.add("Stopped");
                        adapter.notifyDataSetChanged();
                        if (tvResultSummary!= null) tvResultSummary.setText(finalResult + " • " + responseCode + " • " + latency + "ms");

                        btnAskAI.setEnabled(true);
                        btnAskAI.setAlpha(1f);
                    }
                    btnSubmit.setEnabled(true);
                });
            }

            @Override
            public void runFirst() {
                long startTime = System.currentTimeMillis();
                try {
                    try {
                        resolvedIP = InetAddress.getByName(domain).getHostAddress();
                        fullLog += "DNS: " + domain + " → " + resolvedIP + "\n";
                    } catch (Exception e) {
                        fullLog += "DNS: Failed - " + e.getMessage() + "\n";
                    }
                    URL url = new URL("http://" + domain);
                    method = spinner.getSelectedItem().toString().toUpperCase();

                    if (direct.isChecked()) conn = (HttpURLConnection) url.openConnection();
                    else {
                        int pPort = 80;
                        try { pPort = Integer.parseInt(portProxy); } catch (Exception ignored) {}
                        Proxy proxyObj = new Proxy(Proxy.Type.HTTP, new InetSocketAddress(ipProxy, pPort));
                        conn = (HttpURLConnection) url.openConnection(proxyObj);
                    }
                    conn.setRequestMethod(method);
                    conn.setRequestProperty("Host", domain);
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0 Chrome/120.0.0.0");
                    conn.setReadTimeout(8000);
                    conn.setConnectTimeout(8000);
                    conn.setInstanceFollowRedirects(false);
                    conn.connect();

                    responseCode = conn.getResponseCode();
                    responseMessage = conn.getResponseMessage();
                    latency = System.currentTimeMillis() - startTime;

                    fullLog += "Status: " + responseCode + " " + responseMessage + "\n";
                    fullLog += "Latency: " + latency + " ms\n---------------------------\n";
                    for (Map.Entry<String, List<String>> entry : conn.getHeaderFields().entrySet()) {
                        String k = entry.getKey();
                        String v = entry.getValue().toString().replace("[", "").replace("]", "");
                        if (k == null) fullLog += v + "\n";
                        else fullLog += k + ": " + v + "\n";
                    }
                    if (responseCode == 200) finalResult = "✅ INJECTABLE - 200 OK";
                    else if (responseCode == 301 || responseCode == 302) finalResult = "✅ INJECTABLE - Redirect " + responseCode;
                    else if (responseCode == 101) finalResult = "✅ INJECTABLE - 101 Switching";
                    else finalResult = "ℹ️ Code " + responseCode;
                } catch (Exception e) {
                    latency = System.currentTimeMillis() - startTime;
                    fullLog += "ERROR: " + e.getMessage() + "\n";
                    finalResult = "❌ FAILED";
                } finally {
                    if (conn!= null) conn.disconnect();
                }
            }
        }, this).execute(new Void[0]);
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }
}
