package com.nusantara.injector.activities;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import androidx.appcompat.widget.Toolbar;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.nusantara.injector.util.MarkdownRenderer;
import com.nusantara.injector.account.AccountManager;
import com.nusantara.injector.account.AccountActivity;
import com.nusantara.injector.account.OnboardingActivity;
import android.widget.VideoView;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import vpn.aceinjector.by.toxicdeemodder.R;

public class AspireAiChatActivity extends BaseActivity {

    public static final String EXTRA_ERROR = "aspire_error";
    private static final String AGENT_URL = "https://deepimagix-self-trained2.hf.space/agent/stream";
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private LinearLayout messages;
    private ScrollView scroll;
    private EditText input;
    private Button send;
    private View emptyState;
    private VideoView botVideo;

    public static void open(Context context) {
        context.startActivity(new Intent(context, AspireAiChatActivity.class));
    }

    public static void openWithError(Context context, String error) {
        Intent intent = new Intent(context, AspireAiChatActivity.class);
        intent.putExtra(EXTRA_ERROR, error == null ? "" : error);
        context.startActivity(intent);
    }

    /** One-time notice: Neuraprompt AI is now ASPIRE AI. */
    private void showRenameNoticeOnce() {
        try {
            final android.content.SharedPreferences sp = getSharedPreferences("ace_features", MODE_PRIVATE);
            if (sp.getBoolean("aspire_rename_seen", false)) return;
            new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("Neuraprompt AI is now ASPIRE AI")
                    .setMessage("Same assistant, new name. ASPIRE AI still reads your connection logs and "
                            + "helps you fix errors, and your premium access works as before.")
                    .setCancelable(false)
                    .setPositiveButton("Got it", (d, w) ->
                            sp.edit().putBoolean("aspire_rename_seen", true).apply())
                    .show();
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        // Render the chat behind the paywall so the blur has real content,
        // then gate it with the premium bottom sheet.
        setContentView(R.layout.activity_aspire_chat);
        if (!AccountManager.isPremium(this)) {
            com.nusantara.injector.account.PremiumGate.showPaywall(this, "ASPIRE AI",
                    () -> finish());
            return;
        }

        showRenameNoticeOnce();

        Toolbar toolbar = (Toolbar) findViewById(R.id.aspire_toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("ASPIRE AI");
        }
        toolbar.setNavigationOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        messages = (LinearLayout) findViewById(R.id.aspire_messages);
        scroll = (ScrollView) findViewById(R.id.aspire_scroll);
        input = (EditText) findViewById(R.id.aspire_input);
        send = (Button) findViewById(R.id.aspire_send);
        emptyState = findViewById(R.id.aspire_empty_state);
        botVideo = (VideoView) findViewById(R.id.aspire_bot_video);

        setupBotVideo();

        send.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendMessage();
            }
        });

        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                sendMessage();
                return true;
            }
        });

        updateEmptyState();

        String error = getIntent().getStringExtra(EXTRA_ERROR);
        if (!TextUtils.isEmpty(error)) {
            input.setText("Analyze this VPN error and give a direct fix:\n\n" + error);
            input.setSelection(input.length());
        }
    }

    private void setupBotVideo() {
        try {
            String path = "android.resource://" + getPackageName() + "/" + R.raw.bot;
            botVideo.setVideoPath(path);
            botVideo.setOnPreparedListener(new android.media.MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(android.media.MediaPlayer mp) {
                    mp.setLooping(true);
                    mp.setVideoScalingMode(
                            android.media.MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT);
                }
            });
            botVideo.setOnCompletionListener(new android.media.MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(android.media.MediaPlayer mp) {
                    botVideo.start();
                }
            });
            botVideo.setOnErrorListener(new android.media.MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(android.media.MediaPlayer mp, int what, int extra) {
                    android.util.Log.e("AspireAiChat",
                            "Video error what=" + what + " extra=" + extra);
                    return true; // mark as handled so it doesn't crash
                }
            });
            botVideo.start();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void updateEmptyState() {
        if (messages.getChildCount() == 0) {
            emptyState.setVisibility(View.VISIBLE);
            if (botVideo != null && !botVideo.isPlaying()) {
                botVideo.start();
            }
        } else {
            emptyState.setVisibility(View.GONE);
            if (botVideo != null)
                botVideo.pause();
        }
    }

    private void sendMessage() {
        final String text = input.getText().toString().trim();
        if (text.isEmpty())
            return;
        input.setText("");
        addMessage(true, text);
        send.setEnabled(false);
        final TextView reply = addMessage(false, "Analyzing…");
        executor.execute(new Runnable() {
            @Override
            public void run() {
                requestAgent(text, reply);
            }
        });
    }

    private void requestAgent(String text, TextView reply) {
        HttpURLConnection connection = null;
        try {
            JSONObject body = new JSONObject();
            body.put("user_id", phoneId(this));
            body.put("goal", "Analyze this VPN software issue only. Do not general-chat. " + text);
            body.put("context",
                    "This is a VPN diagnostic chat inside Nusantara/ASPIRE AI. Analyze only VPN connection errors, logs, protocol settings, TLS, WebSocket, Trojan, VLESS, VMess, import, or tunnel behavior. If unrelated, refuse briefly.");
            body.put("model_id", "neurones-flash-2.0");
            body.put("max_steps", 2);

            connection = (HttpURLConnection) new URL(AGENT_URL).openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(60000);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            byte[] request = body.toString().getBytes("UTF-8");
            connection.setFixedLengthStreamingMode(request.length);
            OutputStream out = connection.getOutputStream();
            out.write(request);
            out.close();

            int code = connection.getResponseCode();
            InputStream stream = code >= 200 && code < 300 ? connection.getInputStream()
                    : connection.getErrorStream();
            if (stream == null)
                throw new Exception("HTTP " + code);
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, "UTF-8"));
            StringBuilder result = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.startsWith("data: "))
                    continue;
                String payload = line.substring(6).trim();
                try {
                    JSONObject event = new JSONObject(payload);
                    String type = event.optString("type");
                    if ("result".equals(type))
                        result.append(event.optString("content"));
                    else if ("done".equals(type) && event.has("content")) {
                        result.setLength(0);
                        result.append(event.optString("content"));
                    } else if ("error".equals(type)) {
                        result.setLength(0);
                        result.append(event.optString("content", "Agent error"));
                    }
                } catch (Exception ignored) {
                }
            }
            final String answer = result.length() == 0 ? "No diagnostic response was returned."
                    : result.toString();
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    reply.setText(MarkdownRenderer.render(answer, getResources().getColor(R.color.on_surface)));
                    reply.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
                    send.setEnabled(true);
                    scroll.post(new Runnable() {
                        @Override
                        public void run() {
                            scroll.fullScroll(View.FOCUS_DOWN);
                        }
                    });
                }
            });
        } catch (Exception error) {
            final String message = "Could not reach ASPIRE AI: " + error.getMessage();
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    reply.setText(message);
                    send.setEnabled(true);
                }
            });
        } finally {
            if (connection != null)
                connection.disconnect();
        }
    }

    private TextView addMessage(boolean user, String text) {
        TextView view = new TextView(this);
        if (user) {
            view.setText(text);
        } else {
            view.setText(MarkdownRenderer.render(text, getResources().getColor(R.color.on_surface)));
            view.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        }
        view.setTextSize(15);
        // user bubble sits on the sage colorPrimary in both themes; follow the theme text colour
        view.setTextColor(getResources().getColor(R.color.on_surface));
        view.setPadding(18, 13, 18, 13);
        view.setGravity(Gravity.START);
        view.setBackgroundResource(
                user ? R.drawable.bg_aspire_user : R.drawable.bg_aspire_agent);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(user ? 42 : 0, 5, user ? 0 : 42, 5);
        view.setLayoutParams(params);
        messages.addView(view);
        scroll.post(new Runnable() {
            @Override
            public void run() {
                scroll.fullScroll(View.FOCUS_DOWN);
            }
        });
        updateEmptyState();
        return view;
    }

    private static String phoneId(Context context) {
        String id = Settings.Secure.getString(context.getContentResolver(),
                Settings.Secure.ANDROID_ID);
        return TextUtils.isEmpty(id) ? "android-unknown" : id;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (emptyState != null && emptyState.getVisibility() == View.VISIBLE && botVideo != null) {
            botVideo.resume();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (botVideo != null)
            botVideo.pause();
    }

    @Override
    protected void onDestroy() {
        if (botVideo != null)
            botVideo.stopPlayback();
        executor.shutdownNow();
        super.onDestroy();
    }
}
