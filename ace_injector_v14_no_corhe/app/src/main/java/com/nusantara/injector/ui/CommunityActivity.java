package com.nusantara.injector.ui;

import android.annotation.SuppressLint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.nusantara.injector.account.AccountManager;
import com.nusantara.injector.account.OnboardingActivity;
import com.nusantara.injector.account.PremiumPaywall;
import com.nusantara.injector.account.ThemeBars;
import com.nusantara.injector.util.AceApi;
import com.nusantara.injector.util.AceUi;
import com.nusantara.injector.util.DeviceRegistry;
import com.nusantara.injector.util.FontSetting;
import com.nusantara.injector.util.SupabasePatch;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import vpn.aceinjector.by.toxicdeemodder.R;

/**
 * Community feed: everyone reads, Premium posts, signed-in users vote.
 * Filters (All/Feedback/Requests/Bugs/Ideas), infinite scroll, optimistic vote
 * toggles with bounce, developer replies and the public-username sheet.
 *
 * Feed contract (matching the server): get_feedback_feed answers with a JSON
 * ARRAY at the top level; "All" sends p_category = null (never "all"/""),
 * and the first page sends p_before_id = null (a number like -1 would make
 * the keyset filter `id < p_before_id` match nothing). admin_reply /
 * premium_since can be JSON null; a broken row never empties the list.
 */
public class CommunityActivity extends com.nusantara.injector.activities.BaseActivity {

    public static final String LOG_TAG = "Community";

    private static final String[] CATEGORIES = {"", "feedback", "request", "bug", "idea"};
    private static final int[] CATEGORY_LABELS = {R.string.community_filter_all,
            R.string.community_filter_feedback, R.string.community_filter_requests,
            R.string.community_filter_bugs, R.string.community_filter_ideas};

    /** Avatar palette — named colour resources, same values in both modes. */
    private static final int[] AVATAR_COLORS = {
            R.color.ace_avatar_1, R.color.ace_avatar_2, R.color.ace_avatar_3,
            R.color.ace_avatar_4, R.color.ace_avatar_5, R.color.ace_avatar_6,
            R.color.ace_avatar_7, R.color.ace_avatar_8,
    };

    private LinearLayout rows;
    private LinearLayout chipRow;
    private TextView[] chipViews;
    private int selectedFilter = 0; // 0 = All (the default chip)
    private final List<JSONObject> posts = new ArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean loading;
    private boolean endReached;
    private FloatingActionButton compose;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        FontSetting.apply(this);
        ThemeBars.apply(this);
        AceApi.debugTag = LOG_TAG; // logcat "Community": HTTP status + raw body

        // frame wrapper so the compose FAB can sit bottom-end over the feed
        android.widget.FrameLayout wrapper = new android.widget.FrameLayout(this);
        wrapper.setBackgroundColor(AceUi.bg(this));
        setContentView(wrapper);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(AceUi.bg(this));
        wrapper.addView(root, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        int pad = dp(16);
        header.setPadding(0, dp(8), 0, dp(4));
        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView back = text("‹", 22, AceUi.txt(this), true);
        back.setBackgroundResource(R.drawable.tok_chip_bg);
        back.setGravity(Gravity.CENTER);
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        ((LinearLayout.LayoutParams) back.getLayoutParams()).leftMargin = pad;
        header.addView(back);
        back.setOnClickListener(v -> finish());

        TextView title = text(getString(R.string.community_title), 18, AceUi.txt(this), true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tl.leftMargin = dp(12);
        title.setLayoutParams(tl);
        header.addView(title);

        TextView sub = text(getString(R.string.community_header), 12.5f, AceUi.mut(this), false);
        sub.setPadding(pad, 0, pad, dp(6));
        root.addView(sub, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // filter chips — the ONE chip style; "All" (index 0) is selected first
        HorizontalScrollView chips = new HorizontalScrollView(this);
        chips.setHorizontalScrollBarEnabled(false);
        chipRow = new LinearLayout(this);
        chipRow.setPadding(pad, dp(8), pad, dp(4));
        chips.addView(chipRow);
        root.addView(chips, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        chipViews = new TextView[CATEGORY_LABELS.length];
        for (int i = 0; i < CATEGORY_LABELS.length; i++) {
            final int idx = i;
            TextView chip = chip(getString(CATEGORY_LABELS[i]));
            chip.setOnClickListener(v -> {
                selectedFilter = idx;
                selectChip();
                reload();
            });
            chipRow.addView(chip);
            ((LinearLayout.LayoutParams) chip.getLayoutParams()).rightMargin = dp(8);
            chipViews[i] = chip;
        }
        selectChip();

        // feed
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(pad, dp(4), pad, dp(96));
        scroll.addView(rows, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // infinite scroll: near the bottom, fetch the next page
        scroll.getViewTreeObserver().addOnScrollChangedListener(() -> {
            View child = scroll.getChildAt(0);
            if (child == null || loading || endReached) return;
            int bottom = scroll.getScrollY() + scroll.getHeight();
            if (bottom >= child.getHeight() - dp(400)) {
                loadMore();
            }
        });

        // compose button
        compose = new FloatingActionButton(this);
        compose.setImageResource(R.drawable.ic_clipboard_text);
        compose.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                AceUi.accent(this)));
        compose.setImageTintList(android.content.res.ColorStateList.valueOf(
                AceUi.onAccent(this)));
        compose.setOnClickListener(v -> onComposeTap());
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(
                dp(56), dp(56), Gravity.BOTTOM | Gravity.END);
        lp.rightMargin = dp(20);
        lp.bottomMargin = dp(24);
        wrapper.addView(compose, lp);

        skeleton(3);
        reload();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (LOG_TAG.equals(AceApi.debugTag)) {
            AceApi.debugTag = null;
        }
    }

    /** THE chip: tok_chip_bg selector + chipText ColorStateList. */
    private TextView chip(String text) {
        TextView chip = new TextView(this);
        chip.setText(text);
        chip.setTextSize(12.5f);
        chip.setPadding(dp(16), dp(8), dp(16), dp(8));
        chip.setBackgroundResource(R.drawable.tok_chip_bg);
        chip.setTextColor(AceUi.chipText(this));
        return chip;
    }

    private void selectChip() {
        for (int i = 0; i < chipViews.length; i++) {
            chipViews[i].setActivated(i == selectedFilter);
        }
    }

    private void skeleton(int count) {
        for (int i = 0; i < count; i++) {
            View s = new View(this);
            s.setBackgroundResource(R.drawable.tok_card);
            s.setAlpha(0.45f);
            AceUi.shimmer(s);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(120));
            lp.topMargin = dp(10);
            rows.addView(s, lp);
        }
    }

    // ---------------- feed loading ----------------

    private void reload() {
        posts.clear();
        endReached = false;
        rows.removeAllViews();
        skeleton(3);
        fetchPage(-1, true);
    }

    private void loadMore() {
        if (posts.isEmpty()) {
            fetchPage(-1, true);
            return;
        }
        long oldest = posts.get(posts.size() - 1).optLong("id", -1);
        fetchPage(oldest, false);
    }

    private void fetchPage(final long beforeId, final boolean replace) {
        if (loading) return;
        loading = true;
        JSONObject body = new JSONObject();
        try {
            body.put("p_limit", 20);
            // the first page MUST send null: the server filters id < p_before_id,
            // so a placeholder number (-1) returns an empty 200 with no rows
            if (beforeId > 0) {
                body.put("p_before_id", beforeId);
            } else {
                body.put("p_before_id", JSONObject.NULL);
            }
            // "All" sends null — never "all" or "" (the server returns nothing)
            String cat = CATEGORIES[selectedFilter];
            if (cat.isEmpty()) {
                body.put("p_category", JSONObject.NULL);
            } else {
                body.put("p_category", cat);
            }
        } catch (Throwable ignored) {
        }
        AceApi.rpcAsync(this, "get_feedback_feed", body, (ok, result, error) -> {
            loading = false;
            try {
                if (replace) rows.removeAllViews(); // shimmer + old cards go away
                if (!ok) {
                    Log.w(LOG_TAG, "feed error: " + (error == null ? "?" : error.getMessage()));
                    handleRpcError(error, "Community feed");
                    if (replace && posts.isEmpty()) {
                        rows.addView(emptyView());
                    }
                    return;
                }
                // the RPC answers with a JSON ARRAY at the top level (200 OK)
                JSONArray data = result instanceof JSONArray ? (JSONArray) result
                        : result instanceof JSONObject
                                ? ((JSONObject) result).optJSONArray("data") != null
                                        ? ((JSONObject) result).optJSONArray("data")
                                        : ((JSONObject) result).optJSONArray("rows")
                                : null;
                int count = data == null ? 0 : data.length();
                Log.i(LOG_TAG, "feed parsed: " + count + " rows (replace=" + replace + ")");
                if (count < 20) endReached = true;
                for (int i = 0; i < count; i++) {
                    JSONObject o = data.optJSONObject(i);
                    if (o != null) posts.add(o);
                }
                if (replace) rows.removeAllViews();
                if (posts.isEmpty()) {
                    rows.addView(emptyView()); // empty state only when truly empty
                    return;
                }
                renderPosts();
                AceUi.enter(rows, 0);
            } catch (Throwable t) {
                Log.e(LOG_TAG, "feed render failed", t);
                if (posts.isEmpty()) {
                    rows.removeAllViews();
                    rows.addView(emptyView());
                }
            }
        });
    }

    /** Renders every post card; one broken row is skipped, never the list. */
    private void renderPosts() {
        rows.removeAllViews();
        int index = 0;
        for (JSONObject post : posts) {
            try {
                rows.addView(postCard(post, index++));
            } catch (Throwable rowError) {
                Log.w(LOG_TAG, "skipping broken post row", rowError);
            }
        }
    }

    /** JSON null-safe string read: optString returns the text "null" for JSON
     *  null, which would render literally — map it to the fallback instead. */
    private static String safe(JSONObject o, String key, String fallback) {
        if (o == null || o.isNull(key)) return fallback;
        String v = o.optString(key, fallback);
        return (v == null || "null".equals(v)) ? fallback : v;
    }

    // ---------------- post cards ----------------

    @SuppressLint("SetTextI18n")
    private View postCard(final JSONObject post, int index) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.tok_card);
        int pad = dp(14);
        card.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        card.setLayoutParams(lp);

        // author row
        LinearLayout author = new LinearLayout(this);
        author.setOrientation(LinearLayout.HORIZONTAL);
        author.setGravity(Gravity.CENTER_VERTICAL);

        String username = safe(post, "username", getString(R.string.community_user_fallback));
        TextView avatar = text(initial(username), 15, AceUi.onWhite(this), true);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        bg.setColor(colorForName(username));
        avatar.setBackground(bg);
        avatar.setGravity(Gravity.CENTER);
        author.addView(avatar, new LinearLayout.LayoutParams(dp(38), dp(38)));
        ((LinearLayout.LayoutParams) avatar.getLayoutParams()).rightMargin = dp(10);

        LinearLayout authorText = new LinearLayout(this);
        authorText.setOrientation(LinearLayout.VERTICAL);
        authorText.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = text(username, 14, AceUi.txt(this), true);
        nameRow.addView(name);
        if (post.optBoolean("is_premium", false)) {
            // gold Premium chip: premiumGold background + dark text, both modes
            TextView premiumChip = text("★", 11, AceUi.onGold(this), true);
            premiumChip.setBackgroundResource(R.drawable.bg_ace_badge_gold);
            premiumChip.setPadding(dp(7), dp(1), dp(7), dp(1));
            nameRow.addView(premiumChip);
            ((LinearLayout.LayoutParams) premiumChip.getLayoutParams()).leftMargin = dp(6);
        }
        authorText.addView(nameRow);

        String premiumSince = safe(post, "premium_since", "");
        String joinedAt = safe(post, "joined_at", "");
        String meta;
        if (post.optBoolean("is_premium", false) && premiumSince.length() > 0) {
            meta = getString(R.string.community_premium_for,
                    premiumDuration(premiumSince), joinedLabel(joinedAt));
        } else {
            meta = getString(R.string.community_joined, joinedLabel(joinedAt));
        }
        TextView metaView = text(meta, 11, AceUi.mut(this), false);
        metaView.setPadding(0, dp(2), 0, 0);
        authorText.addView(metaView);
        author.addView(authorText);

        if (post.optBoolean("is_mine", false)) {
            TextView menu = text("⋮", 16, AceUi.mut(this), false);
            menu.setOnClickListener(v -> showMyPostMenu(post));
            author.addView(menu);
        }
        card.addView(author);

        // category + status chips (coloured token text on the glass surface)
        LinearLayout chipsLine = new LinearLayout(this);
        chipsLine.setOrientation(LinearLayout.HORIZONTAL);
        chipsLine.setGravity(Gravity.CENTER_VERTICAL);
        chipsLine.setPadding(0, dp(8), 0, 0);
        chipsLine.addView(chip(categoryLabel(safe(post, "category", "feedback")),
                AceUi.accent(this)));
        String status = safe(post, "status", "open");
        if (!"open".equals(status)) {
            int statusColor = "done".equals(status) ? AceUi.success(this)
                    : "declined".equals(status) ? AceUi.danger(this) : AceUi.warning(this);
            TextView statusChip = chip(statusLabel(status), statusColor);
            ((LinearLayout.LayoutParams) statusChip.getLayoutParams()).leftMargin = dp(6);
            chipsLine.addView(statusChip);
        }
        card.addView(chipsLine);

        TextView body = text(safe(post, "body", ""), 13.5f, AceUi.txt(this), false);
        body.setPadding(0, dp(10), 0, 0);
        card.addView(body);

        String reply = safe(post, "admin_reply", "");
        if (reply.length() > 0) {
            LinearLayout quote = new LinearLayout(this);
            quote.setOrientation(LinearLayout.VERTICAL);
            quote.setBackgroundResource(R.drawable.tok_input);
            quote.setPadding(dp(12), dp(10), dp(12), dp(10));
            TextView replyTitle = text(getString(R.string.community_dev_reply), 11.5f,
                    AceUi.accent(this), true);
            quote.addView(replyTitle);
            TextView replyBody = text(reply, 13, AceUi.txt(this), false);
            replyBody.setPadding(0, dp(4), 0, 0);
            quote.addView(replyBody);
            LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            qlp.topMargin = dp(10);
            quote.setLayoutParams(qlp);
            card.addView(quote);
        }

        // footer: time + vote pills
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(0, dp(12), 0, 0);

        TextView time = text(DeviceRegistry.relTime(safe(post, "created_at", "")),
                11, AceUi.mut(this), false);
        time.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        footer.addView(time);

        int myVote = post.optInt("my_vote", 0);
        TextView up = votePill("👍 " + post.optInt("up", 0),
                myVote == 1 ? AceUi.success(this) : AceUi.mut(this));
        up.setOnClickListener(v -> toggleVote(post, 1));
        footer.addView(up);
        ((LinearLayout.LayoutParams) up.getLayoutParams()).leftMargin = dp(8);

        TextView down = votePill("👎 " + post.optInt("down", 0),
                myVote == -1 ? AceUi.danger(this) : AceUi.mut(this));
        down.setOnClickListener(v -> toggleVote(post, -1));
        footer.addView(down);
        ((LinearLayout.LayoutParams) down.getLayoutParams()).leftMargin = dp(6);

        card.addView(footer);
        AceUi.enter(card, Math.min(index, 8));
        return card;
    }

    private TextView votePill(String label, int color) {
        TextView pill = text(label, 12, color, false);
        pill.setBackgroundResource(R.drawable.tok_chip_bg);
        pill.setPadding(dp(12), dp(6), dp(12), dp(6));
        return pill;
    }

    private TextView chip(String label, int color) {
        TextView chip = text(label, 10.5f, color, true);
        chip.setBackgroundResource(R.drawable.tok_input);
        chip.setPadding(dp(9), dp(3), dp(9), dp(3));
        return chip;
    }

    /** Optimistic vote toggle with a bounce; server result replaces the numbers. */
    private void toggleVote(final JSONObject post, final int value) {
        if (!AccountManager.isAuthenticated(this)) {
            startActivity(new android.content.Intent(this, OnboardingActivity.class));
            return;
        }
        int current = post.optInt("my_vote", 0);
        int next = current == value ? 0 : value;
        // optimistic
        applyVote(post, next);
        JSONObject body = new JSONObject();
        try {
            body.put("p_post_id", post.optLong("id", 0));
            body.put("p_value", next);
        } catch (Throwable ignored) {
        }
        AceApi.rpcAsync(this, "vote_feedback", body, (ok, result, error) -> {
            if (ok && result instanceof JSONObject) {
                JSONObject r = (JSONObject) result;
                applyVote(post, r.optInt("my_vote", next),
                        r.optInt("up", post.optInt("up", 0)),
                        r.optInt("down", post.optInt("down", 0)));
            } else {
                applyVote(post, current); // revert
                handleRpcError(error, "Vote");
            }
        });
    }

    private void applyVote(JSONObject post, int myVote) {
        applyVote(post, myVote, -1, -1);
    }

    private void applyVote(JSONObject post, int myVote, int up, int down) {
        try {
            post.put("my_vote", myVote);
            if (up >= 0) post.put("up", up);
            if (down >= 0) post.put("down", down);
        } catch (Throwable ignored) {
        }
        renderPosts();
    }

    private void showMyPostMenu(final JSONObject post) {
        String[] options = {getString(R.string.community_delete)};
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setItems(options, (d, which) -> {
                    JSONObject body = new JSONObject();
                    try {
                        body.put("p_post_id", post.optLong("id", 0));
                    } catch (Throwable ignored) {
                    }
                    AceApi.rpcAsync(this, "delete_my_feedback", body, (ok, result, error) -> {
                        if (ok) {
                            Toast.makeText(this, R.string.community_deleted, Toast.LENGTH_SHORT).show();
                            posts.remove(post);
                            renderPosts();
                        } else {
                            handleRpcError(error, "Delete");
                        }
                    });
                })
                .show();
    }

    // ---------------- compose ----------------

    private void onComposeTap() {
        if (!AccountManager.isAuthenticated(this)) {
            startActivity(new android.content.Intent(this, OnboardingActivity.class));
            return;
        }
        if (!AccountManager.isPremium(this)) {
            PremiumPaywall.show(this, getString(R.string.community_post_paywall), null);
            return;
        }
        maybeAskUsername(this::showComposeSheet);
    }

    private void showComposeSheet() {
        View root = LayoutInflater.from(this).inflate(R.layout.sheet_compose, null);
        final BottomSheetDialog dialog = new BottomSheetDialog(this);
        dialog.setContentView(root);
        stripBackdrop(dialog, root);

        LinearLayout catRow = root.findViewById(R.id.compose_categories);
        final int[] picked = {2}; // request by default: "Top voted requests get built first"
        final TextView[] catChips = new TextView[CATEGORIES.length - 1];
        for (int i = 1; i < CATEGORIES.length; i++) {
            final int catIdx = i;
            TextView chip = chip(getString(CATEGORY_LABELS[i]));
            chip.setOnClickListener(v -> {
                picked[0] = catIdx;
                for (int j = 1; j < CATEGORIES.length; j++) {
                    catChips[j - 1].setActivated(j == catIdx);
                }
            });
            catRow.addView(chip);
            ((LinearLayout.LayoutParams) chip.getLayoutParams()).rightMargin = dp(8);
            catChips[i - 1] = chip;
        }
        catChips[0].setActivated(false);
        catChips[1].setActivated(true);

        EditText input = root.findViewById(R.id.compose_input);
        TextView counter = root.findViewById(R.id.compose_counter);
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                if (s.length() > 500) {
                    s.delete(500, s.length());
                }
                counter.setText(s.length() + "/500");
                root.findViewById(R.id.compose_post).setEnabled(s.length() >= 5);
            }
        });

        Button post = root.findViewById(R.id.compose_post);
        post.setEnabled(false);
        post.setOnClickListener(v -> {
            String body = input.getText().toString().trim();
            if (body.length() < 5) return;
            post.setEnabled(false);
            post.setText(R.string.community_posting);
            JSONObject payload = new JSONObject();
            try {
                payload.put("p_body", body);
                payload.put("p_category", CATEGORIES[picked[0]]);
            } catch (Throwable ignored) {
            }
            AceApi.rpcAsync(this, "submit_feedback", payload, (ok, result, error) -> {
                dialog.dismiss();
                if (ok) {
                    Toast.makeText(this, R.string.community_posted, Toast.LENGTH_LONG).show();
                    reload();
                } else {
                    post.setEnabled(true);
                    post.setText(R.string.community_post);
                    handleRpcError(error, "Post");
                }
            });
        });
        root.findViewById(R.id.compose_cancel).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    /** Before the first post: empty / "Account" / email-like names get the username sheet. */
    private void maybeAskUsername(final Runnable then) {
        String name = AccountManager.displayName(this);
        boolean needsPick = name == null || name.trim().isEmpty()
                || "account".equalsIgnoreCase(name.trim())
                || name.contains("@");
        if (!needsPick || getSharedPreferences("ace_features", MODE_PRIVATE)
                .getBoolean("username_asked", false)) {
            then.run();
            return;
        }
        getSharedPreferences("ace_features", MODE_PRIVATE)
                .edit().putBoolean("username_asked", true).apply();
        View root = LayoutInflater.from(this).inflate(R.layout.sheet_username, null);
        final BottomSheetDialog dialog = new BottomSheetDialog(this);
        dialog.setContentView(root);
        stripBackdrop(dialog, root);

        final EditText input = root.findViewById(R.id.username_input);
        Button save = root.findViewById(R.id.username_save);
        save.setOnClickListener(v -> {
            String pickedName = input.getText().toString().trim();
            if (!pickedName.matches("[A-Za-z0-9_]{3,24}")) {
                Toast.makeText(this, R.string.community_username_bad, Toast.LENGTH_LONG).show();
                return;
            }
            save.setEnabled(false);
            SupabasePatch.patchDisplayName(this, pickedName, (ok, msg) -> {
                if (ok) {
                    AccountManager.setDisplayName(this, pickedName);
                    Toast.makeText(this, R.string.community_username_save, Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                    then.run();
                } else {
                    save.setEnabled(true);
                    Toast.makeText(this, msg == null || msg.isEmpty()
                            ? "Couldn't save the username" : msg, Toast.LENGTH_LONG).show();
                }
            });
        });
        root.findViewById(R.id.username_cancel).setOnClickListener(v -> {
            dialog.dismiss();
            then.run();
        });
        dialog.show();
    }

    // ---------------- error routing ----------------

    /** Routes RPC error codes: SIGN_IN_REQUIRED → sign-in, PREMIUM_REQUIRED → paywall. */
    private void handleRpcError(AceApi.ApiError error, String what) {
        if (error == null) return;
        if (AceApi.CODE_SIGN_IN_REQUIRED.equals(error.code)) {
            Toast.makeText(this, R.string.ace_signin_required, Toast.LENGTH_LONG).show();
            startActivity(new android.content.Intent(this, OnboardingActivity.class));
        } else if (AceApi.CODE_PREMIUM_REQUIRED.equals(error.code)) {
            PremiumPaywall.show(this, getString(R.string.community_post_paywall), null);
        } else {
            String msg = AceApi.CODE_RATE_LIMIT.equals(error.code)
                    ? getString(R.string.ace_rate_limited) : error.getMessage();
            Toast.makeText(this, what + ": " + msg, Toast.LENGTH_LONG).show();
        }
    }

    // ---------------- helpers ----------------

    private View emptyView() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(0, dp(80), 0, 0);
        TextView empty = text(getString(R.string.community_empty), 15, AceUi.txt(this), true);
        empty.setGravity(Gravity.CENTER);
        box.addView(empty);
        return box;
    }

    private String categoryLabel(String cat) {
        switch (cat) {
            case "request":
                return getString(R.string.community_filter_requests);
            case "bug":
                return getString(R.string.community_filter_bugs);
            case "idea":
                return getString(R.string.community_filter_ideas);
            case "feedback":
                return getString(R.string.community_filter_feedback);
            default:
                return getString(R.string.community_filter_all);
        }
    }

    private String statusLabel(String status) {
        if ("done".equals(status)) return getString(R.string.community_status_done);
        if ("declined".equals(status)) return getString(R.string.community_status_declined);
        return getString(R.string.community_status_planned);
    }

    /** "Premium for 4 months · Joined Nov 2025" from ISO timestamps. */
    private String premiumDuration(String iso) {
        long since = DeviceRegistry.parseIso(iso);
        if (since <= 0) return "—";
        long months = (System.currentTimeMillis() - since) / (30L * 24 * 60 * 60 * 1000);
        if (months < 1) return "under a month";
        if (months == 1) return "1 month";
        return months + " months";
    }

    private String joinedLabel(String iso) {
        long at = DeviceRegistry.parseIso(iso);
        if (at <= 0) return "—";
        return new SimpleDateFormat("MMM yyyy", Locale.getDefault()).format(new Date(at));
    }

    private String initial(String name) {
        return name == null || name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.US);
    }

    private int colorForName(String name) {
        int hash = name == null ? 0 : Math.abs(name.hashCode());
        try {
            return androidx.core.content.ContextCompat.getColor(this,
                    AVATAR_COLORS[hash % AVATAR_COLORS.length]);
        } catch (Throwable e) {
            return AceUi.accent(this);
        }
    }

    private void stripBackdrop(BottomSheetDialog dialog, View sheetRoot) {
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        }
        View parent = sheetRoot.getParent() instanceof View ? (View) sheetRoot.getParent() : null;
        if (parent != null) parent.setBackgroundColor(android.graphics.Color.TRANSPARENT);
    }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
