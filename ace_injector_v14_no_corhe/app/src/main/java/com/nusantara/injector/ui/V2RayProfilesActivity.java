package com.nusantara.injector.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.widget.Toolbar;

import com.nusantara.injector.activities.BaseActivity;
import com.nusantara.mdevz.config.Settings;
import com.nusantara.mdevz.config.SettingsConstants;
import com.nusantara.mdevz.v2ray.V2RayProfile;
import com.nusantara.mdevz.v2ray.V2RayProfileStore;
import com.nusantara.mdevz.v2ray.V2RayLinkImporter;
import com.nusantara.mdevz.v2ray.V2RayConfigBuilder;
import vpn.aceinjector.by.toxicdeemodder.R;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/**
 * "My V2Ray profiles" list: name, protocol badge, address; open/edit, delete
 * and set-as-active. The active profile is what the V2Ray tunnel method uses.
 * Rows are theme-token cards (no hardcoded colours).
 *
 * ACE: Import lives HERE (next to Create), not in the editor — an imported
 * config is saved straight into the encrypted store as a LOCKED profile:
 * no editing, no viewing of details (the editor shows only a lock card with
 * FLAG_SECURE). Nothing from the file ever lands in editable form fields.
 */
public class V2RayProfilesActivity extends BaseActivity {

    private static final int REQ_IMPORT_FILE = 71;

    private LinearLayout list;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_v2ray_profiles);
        com.nusantara.injector.util.DialogWindow.apply(this);

        Toolbar toolbar = findViewById(R.id.v2rayProfilesToolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("My V2Ray profiles");
        }
        toolbar.setNavigationOnClickListener(v -> finish());

        list = findViewById(R.id.v2rayProfilesList);
        findViewById(R.id.btnV2rayNew).setOnClickListener(v -> {
            startActivity(new Intent(this, V2RayEditorActivity.class));
        });
        findViewById(R.id.btnV2rayImport).setOnClickListener(v -> showImportDialog());
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        list.removeAllViews();
        List<V2RayProfile> profiles = V2RayProfileStore.list(this);
        String activeId = null;
        try {
            activeId = V2RayProfileStore.activeId(this);
        } catch (Exception ignored) {
        }

        if (profiles.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No V2Ray profiles yet.\nTap \"Create V2Ray config\" to build one, "
                    + "or \"Import config\" to bring in a .acei file or a "
                    + "trojan:// / vless:// / vmess:// / ss:// link (imported profiles "
                    + "are locked).");
            empty.setTextColor(getColor(R.color.tok_text_secondary));
            empty.setPadding(0, 40, 0, 0);
            list.addView(empty);
            return;
        }

        for (final V2RayProfile p : profiles) {
            View row = LayoutInflater.from(this)
                    .inflate(R.layout.item_v2ray_profile, list, false);

            TextView name = row.findViewById(R.id.v2ProfileName);
            TextView badge = row.findViewById(R.id.v2ProfileBadge);
            TextView active = row.findViewById(R.id.v2ProfileActive);
            TextView address = row.findViewById(R.id.v2ProfileAddress);
            Button use = row.findViewById(R.id.v2ProfileUse);
            Button delete = row.findViewById(R.id.v2ProfileDelete);

            name.setText(p.name == null || p.name.length() == 0
                    ? "(unnamed) " + p.badge() : p.name);
            badge.setText(p.locked ? p.badge() + " · LOCKED" : p.badge());
            if (p.locked) {
                // ACE: locked (imported) profiles never show their details
                address.setText(R.string.v2_profile_details_hidden);
                address.setTextColor(getColor(R.color.tok_text_secondary));
            } else {
                address.setText(p.address + ":" + p.port);
            }

            boolean isActive = p.id.equals(activeId);
            active.setVisibility(isActive ? View.VISIBLE : View.GONE);
            use.setText(isActive ? "Active" : "Use");
            use.setEnabled(!isActive);

            // Imported/server-locked profiles are connect/delete only. Do not
            // make the row clickable: opening an editor, even a guarded one,
            // is an unnecessary path toward exposing setup details.
            if (p.locked) {
                row.setClickable(false);
                row.setFocusable(false);
                row.setContentDescription((p.name == null ? "Locked V2Ray profile" : p.name)
                        + ". Locked. Use or Delete are available.");
            } else {
                row.setOnClickListener(v -> {
                    Intent i = new Intent(this, V2RayEditorActivity.class);
                    i.putExtra("profile_id", p.id);
                    startActivity(i);
                });
                row.setContentDescription((p.name == null ? "V2Ray profile" : p.name)
                        + ". Double tap to edit.");
            }

            use.setOnClickListener(v -> {
                V2RayProfileStore.setActive(this, p.id);
                // Selecting a profile selects the V2Ray method with it.
                new Settings(this).getPrefsPrivate().edit()
                        .putInt(SettingsConstants.TUNNELTYPE_KEY,
                                SettingsConstants.bTUNNEL_TYPE_V2RAY)
                        .commit();
                Toast.makeText(this, "Active tunnel: "
                        + (p.locked ? p.name : p.summary()), Toast.LENGTH_SHORT).show();
                render();
            });

            delete.setOnClickListener(v -> {
                new androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("Delete profile?")
                        .setMessage(p.locked ? p.name : p.summary())
                        .setPositiveButton("Delete", (d, w) -> {
                            V2RayProfileStore.delete(this, p.id);
                            render();
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            });

            list.addView(row);
        }
    }

    // ------------------------------------------------------------------
    // ACE: import (locked) — here, not in the editor
    // ------------------------------------------------------------------

    private void showImportDialog() {
        final CharSequence[] options = {"Import .acei config file",
                "Paste share link / JSON"};
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Import V2Ray config (locked)")
                .setMessage("Imported profiles are locked: you can connect and delete "
                        + "them, but their details stay hidden and cannot be edited "
                        + "or exported.")
                .setItems(options, (d, w) -> {
                    if (w == 0) openImportFile();
                    else showPasteDialog();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openImportFile() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(
                    Intent.createChooser(i, "Import .acei config"), REQ_IMPORT_FILE);
        } catch (Exception e) {
            toast("No file picker available");
        }
    }

    private void showPasteDialog() {
        final EditText input = new EditText(this);
        input.setHint("vless://… / vmess://… / trojan://… / ss://… or config JSON");
        input.setTextSize(13);
        input.setPadding(48, 32, 48, 32);
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Paste config (will be locked)")
                .setView(input, 40, 20, 40, 8)
                .setPositiveButton("Import", (d, w) -> {
                    String text = input.getText() == null ? "" : input.getText().toString().trim();
                    if (text.length() == 0) return;
                    importLockedFromText(text, null);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Saves an imported link/JSON as a NEW locked profile (never opened in
     *  the editor, details never rendered). */
    private void importLockedFromText(String text, String fileName) {
        // Several links pasted at once, or a subscription URL / base64 list
        String t = text == null ? "" : text.trim();
        if (fileName == null && t.matches("(?i)https?://\\S+")) {
            importSubscription(t);
            return;
        }
        if (fileName == null && !t.startsWith("{") && !t.startsWith("ACEI3:")) {
            java.util.List<String> links = V2RayLinkImporter.extractLinks(t);
            if (links.size() > 1) {
                importManyLinks(links);
                return;
            }
        }
        importOne(text, fileName);
    }

    private void importManyLinks(java.util.List<String> links) {
        int ok = 0, bad = 0;
        String firstError = null;
        for (String link : links) {
            try {
                V2RayProfile p = V2RayLinkImporter.parse(link);
                p.locked = true;
                V2RayProfileStore.save(this, p);
                ok++;
                com.nusantara.injector.util.FeatureStats.track("v2ray_import_ok");
            } catch (Exception e) {
                bad++;
                if (firstError == null) firstError = e.getMessage();
                com.nusantara.injector.util.FeatureStats.trackError("v2ray_import_fail", e.getMessage());
            }
        }
        toast(ok + " imported (locked)" + (bad > 0 ? ", " + bad + " failed: " + firstError : ""));
        render();
    }

    /** Downloads a subscription (plain list or base64) and imports every link in it. */
    private void importSubscription(final String url) {
        toast("Fetching subscription...");
        new Thread(() -> {
            String body = null;
            String err = null;
            java.net.HttpURLConnection c = null;
            try {
                c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(15000);
                c.setRequestProperty("User-Agent", "v2rayNG/1.9");
                if (c.getResponseCode() / 100 != 2) {
                    err = "server answered " + c.getResponseCode();
                } else {
                    java.io.InputStream in = c.getInputStream();
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n, total = 0;
                    while ((n = in.read(buf)) > 0 && total < 2_000_000) {
                        bo.write(buf, 0, n);
                        total += n;
                    }
                    in.close();
                    body = bo.toString("UTF-8");
                }
            } catch (Exception e) {
                err = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            } finally {
                if (c != null) c.disconnect();
            }
            final String fBody = body;
            final String fErr = err;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (fBody == null) {
                    afterImport(false, "could not fetch subscription (" + fErr + ")");
                    return;
                }
                java.util.List<String> links = V2RayLinkImporter.linksFromSubscription(fBody);
                if (links.isEmpty()) {
                    afterImport(false, "subscription has no vmess/vless/trojan/ss links");
                } else {
                    importManyLinks(links);
                }
            });
        }).start();
    }

    private void importOne(String text, String fileName) {
        // .acei payload (file bytes or pasted ACEI3 text) → ConfigParser
        String proto = V2RayLinkImporter.protocolOf(text);
        boolean looksAcei = (fileName != null && fileName.toLowerCase(java.util.Locale.US)
                .endsWith("." + com.nusantara.mdevz.config.ConfigParser.FILE_EXTENSAO))
                || text.startsWith("ACEI3:")
                || (proto == null && !text.trim().startsWith("{"));
        if (looksAcei) {
            try {
                boolean ok = com.nusantara.mdevz.config.ConfigParser.convertInputAndSave(
                        new ByteArrayInputStream(text.getBytes(
                                java.nio.charset.StandardCharsets.UTF_8)), this);
                afterImport(ok, "Imported .acei config — locked");
            } catch (Exception e) {
                afterImport(false, e.getMessage());
            }
            return;
        }
        try {
            V2RayProfile p;
            if (proto != null) {
                p = V2RayLinkImporter.parse(text);
            } else {
                // raw config JSON
                JSONObject root = V2RayConfigBuilder.parseStrict(text);
                p = new V2RayProfile();
                p.configJson = root.toString();
                V2RayConfigBuilder.readForm(root, p);
            }
            p.locked = true; // ACE: imported = locked from editing AND viewing
            V2RayProfileStore.save(this, p);
            afterImport(true, "Imported — locked from viewing and editing");
        } catch (V2RayLinkImporter.LinkException e) {
            afterImport(false, e.getMessage());
        } catch (V2RayConfigBuilder.InvalidConfigException e) {
            afterImport(false, "invalid JSON: " + e.getMessage());
        } catch (Exception e) {
            afterImport(false, e.getMessage());
        }
    }

    private void afterImport(boolean ok, String message) {
        if (ok) com.nusantara.injector.util.FeatureStats.track("v2ray_import_ok"); else com.nusantara.injector.util.FeatureStats.trackError("v2ray_import_fail", message);
        if (ok) {
            toast(message != null ? message : "Imported — locked");
            render();
        } else {
            toast("Import failed: " + (message != null ? message : "unknown error"));
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_IMPORT_FILE) return;
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try (InputStream in = getContentResolver().openInputStream(uri);
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            String fileName = null;
            try {
                android.database.Cursor c = getContentResolver()
                        .query(uri, null, null, null, null);
                if (c != null) {
                    try {
                        int idx = c.getColumnIndexOrThrow(
                                android.provider.OpenableColumns.DISPLAY_NAME);
                        if (c.moveToFirst()) fileName = c.getString(idx);
                    } finally {
                        c.close();
                    }
                }
            } catch (Exception ignored) {
            }
            importLockedFromText(
                    new String(out.toByteArray(), "UTF-8").trim(), fileName);
        } catch (Exception e) {
            toast("Could not read file: " + e.getMessage());
        }
    }
}
