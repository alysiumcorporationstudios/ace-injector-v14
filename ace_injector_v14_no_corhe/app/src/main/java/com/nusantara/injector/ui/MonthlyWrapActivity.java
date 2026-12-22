package com.nusantara.injector.ui;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.nusantara.injector.account.AccountManager;
import com.nusantara.injector.account.PremiumPaywall;
import com.nusantara.injector.account.ThemeBars;
import com.nusantara.injector.util.AceUi;
import com.nusantara.injector.util.MonthlyWrapManager;
import com.nusantara.injector.util.StatsReporter;
import com.nusantara.injector.util.UsageStore;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

import vpn.aceinjector.by.toxicdeemodder.R;

/** A self-contained, previous-calendar-month connection summary for Premium users. */
public class MonthlyWrapActivity extends com.nusantara.injector.activities.BaseActivity {
    private LinearLayout card;
    private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + .5f); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ThemeBars.apply(this);
        if (!AccountManager.isPremium(this)) { PremiumPaywall.show(this, "Monthly Wrap", this::finish); return; }
        if (!MonthlyWrapManager.enabled(this)) { MonthlyWrapManager.requestEnable(this, this::render); return; }
        render();
    }

    private TextView text(String value, float size, int color) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color);
        t.setFontFeatureSettings("kern"); return t;
    }

    private GradientDrawable gradient(int a, int b) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{a,b});
        d.setCornerRadius(dp(28)); return d;
    }

    private void render() {
        Calendar previous = Calendar.getInstance(); previous.add(Calendar.MONTH, -1);
        String month = new SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(previous.getTime());
        String key = new SimpleDateFormat("yyyy-MM", Locale.US).format(previous.getTime());
        String from = key + "-01";
        Calendar end = (Calendar) previous.clone(); end.set(Calendar.DAY_OF_MONTH, end.getActualMaximum(Calendar.DAY_OF_MONTH));
        String to = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(end.getTime());
        UsageStore store = UsageStore.get(this); long[] bytes = store.totals(from, to);
        long seconds = store.totalSeconds(from, to); int sessions = store.sessionCount(from, to);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(AceUi.bg(this));
        LinearLayout bar = new LinearLayout(this); bar.setGravity(Gravity.CENTER_VERTICAL); bar.setPadding(dp(16), dp(12), dp(16), dp(8));
        TextView back = text("‹", 32, AceUi.txt(this)); back.setOnClickListener(v -> finish()); bar.addView(back, new LinearLayout.LayoutParams(dp(44), dp(48)));
        TextView title = text("Monthly Wrap", 21, AceUi.txt(this)); title.setTypeface(null, 1); bar.addView(title, new LinearLayout.LayoutParams(0, dp(48), 1));
        root.addView(bar);
        ScrollView scroll = new ScrollView(this); LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL); body.setPadding(dp(16), 0, dp(16), dp(28)); scroll.addView(body); root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setPadding(dp(24), dp(26), dp(24), dp(26)); card.setBackground(gradient(Color.rgb(105,76,255), Color.rgb(60,43,158))); body.addView(card, new LinearLayout.LayoutParams(-1, -2));
        TextView eyebrow = text("ACE INJECTOR • YOUR MONTH", 12, Color.WHITE); eyebrow.setAlpha(.82f); card.addView(eyebrow);
        TextView hero = text(month, 31, Color.WHITE); hero.setTypeface(null, 1); hero.setPadding(0, dp(12), 0, dp(6)); card.addView(hero);
        TextView intro = text("A month of staying connected.", 15, Color.WHITE); intro.setAlpha(.9f); card.addView(intro);
        addMetric(body, "Connection time", formatTime(seconds), "Every connected minute counts.", Color.rgb(49,31,108));
        addMetric(body, "Data moved", formatBytes(bytes[0] + bytes[1]), "Download + upload across your sessions.", Color.rgb(21,105,91));
        addMetric(body, "Sessions", String.valueOf(sessions), "Connection starts recorded this month.", Color.rgb(133,64,97));
        Button share = new Button(this); share.setText("Share as image"); share.setAllCaps(false); share.setOnClickListener(v -> shareCard()); body.addView(share, lp(0, dp(16), 0, 0));
        setContentView(root); card.setAlpha(0f); card.animate().alpha(1f).setDuration(550).start();
        StatsReporter.trackEvent("monthly_wrap_view", null, null, null);
    }

    private void addMetric(LinearLayout body, String label, String value, String sub, int color) {
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(20), dp(18), dp(20), dp(18)); box.setBackground(gradient(color, Color.rgb(30,30,45))); body.addView(box, lp(0, dp(14), 0, 0));
        TextView l = text(label.toUpperCase(Locale.getDefault()), 11, Color.WHITE); l.setAlpha(.7f); box.addView(l);
        TextView v = text(value, 28, Color.WHITE); v.setTypeface(null, 1); v.setPadding(0, dp(5), 0, dp(2)); box.addView(v);
        TextView s = text(sub, 13, Color.WHITE); s.setAlpha(.75f); box.addView(s);
    }

    private LinearLayout.LayoutParams lp(int l, int t, int r, int b) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.setMargins(l,t,r,b); return p; }
    private String formatTime(long sec) { long h=sec/3600, m=(sec%3600)/60; return h + "h " + m + "m"; }
    private String formatBytes(long b) { if (b >= 1073741824L) return String.format(Locale.US, "%.2f GB", b/1073741824d); return String.format(Locale.US, "%.1f MB", b/1048576d); }

    private void shareCard() {
        card.setDrawingCacheEnabled(true); card.measure(View.MeasureSpec.makeMeasureSpec(card.getWidth(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(card.getHeight(), View.MeasureSpec.EXACTLY)); card.layout(0,0,card.getMeasuredWidth(),card.getMeasuredHeight()); Bitmap b=Bitmap.createBitmap(card.getWidth(),card.getHeight(),Bitmap.Config.ARGB_8888); card.draw(new Canvas(b));
        java.io.File path = new java.io.File(getCacheDir(), "monthly_wrap.png"); try { java.io.FileOutputStream out=new java.io.FileOutputStream(path); b.compress(Bitmap.CompressFormat.PNG,100,out); out.close(); android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(this, getPackageName()+".fileprovider", path); Intent i=new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); startActivity(Intent.createChooser(i,"Share your Monthly Wrap")); StatsReporter.trackEvent("monthly_wrap_share", null, null, null); } catch (Throwable e) { android.widget.Toast.makeText(this,"Could not create share image",android.widget.Toast.LENGTH_SHORT).show(); }
    }
}
