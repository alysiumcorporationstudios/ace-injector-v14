package com.nusantara.injector.activities;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.appcompat.widget.Toolbar;

import vpn.aceinjector.by.toxicdeemodder.R;

public class AboutActivity extends BaseActivity {

  private static final long STAGGER_DELAY_MS = 90;
  private static final long FADE_DURATION_MS = 320;
  private static final long EXPAND_DURATION_MS = 220;

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);

    setContentView(R.layout.activity_about);

    Toolbar mToolbar = (Toolbar) findViewById(R.id.toolbar_main);
    setSupportActionBar(mToolbar);

    if (getSupportActionBar() != null) {
      getSupportActionBar().setDisplayHomeAsUpEnabled(true);
    }

    View imageview4 = findViewById(R.id.imageview4);
    View YouTube = findViewById(R.id.YouTube);
    View imageview5 = findViewById(R.id.imageview5);

    // TELEGRAM (now opens directly, no ad)
    imageview4.setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View _view) {
        openTelegram();
      }
    });

    // YOUTUBE
    YouTube.setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View _view) {
        startActivity(
            new Intent(Intent.ACTION_VIEW, Uri.parse("https://youtube.com/@toxicdeemodder")));
      }
    });

    // EMAIL
    imageview5.setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View _view) {
        Intent email = new Intent(Intent.ACTION_VIEW);
        email.setData(Uri.parse("mailto:alysium.corporation.studios@gmail.com"));
        email.putExtra("android.intent.extra.SUBJECT", "Feedback");
        email.putExtra("android.intent.extra.TEXT",
            "Tell us what can we improve and fix in our apps:");
        startActivity(email);
      }
    });

    animateCardsIn();
    setupExpandable(R.id.header_changelog, R.id.content_changelog, R.id.arrow_changelog);
    applyBuildInfo();
    setupExpandable(R.id.header_credits, R.id.content_credits, R.id.arrow_credits);
    setupExpandable(R.id.header_licenses, R.id.content_licenses, R.id.arrow_licenses);
  }

  private void openTelegram() {
    try {
      Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/alysium_updates"));
      startActivity(intent);
    } catch (Exception e) {
      // Nothing to do if Telegram/browser cannot handle the link.
    }
  }

  /**
   * Staggered fade + slide-up entrance for the header and links row.
   */
  private void animateCardsIn() {
    int[] sectionIds = { R.id.imageview1, R.id.header_changelog, R.id.header_credits,
        R.id.header_licenses };

    for (int i = 0; i < sectionIds.length; i++) {
      View section = findViewById(sectionIds[i]);
      if (section == null)
        continue;

      section.setAlpha(0f);
      section.setTranslationY(24f);

      section.animate().alpha(1f).translationY(0f).setStartDelay(i * STAGGER_DELAY_MS)
          .setDuration(FADE_DURATION_MS).setInterpolator(new AccelerateDecelerateInterpolator())
          .start();
    }
  }

  /**
   * Wires a header row to toggle its content section with a fade + arrow rotation.
   */
  private void setupExpandable(int headerId, final int contentId, final int arrowId) {
    LinearLayout header = (LinearLayout) findViewById(headerId);
    if (header == null)
      return;

    header.setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) {
        LinearLayout content = (LinearLayout) findViewById(contentId);
        ImageView arrow = (ImageView) findViewById(arrowId);

        boolean expanding = content.getVisibility() != View.VISIBLE;

        if (expanding) {
          content.setAlpha(0f);
          content.setVisibility(View.VISIBLE);
          content.animate().alpha(1f).setDuration(EXPAND_DURATION_MS)
              .setInterpolator(new AccelerateDecelerateInterpolator()).start();

          arrow.animate().rotation(180f).setDuration(EXPAND_DURATION_MS).start();
        } else {
          content.animate().alpha(0f).setDuration(EXPAND_DURATION_MS)
              .setInterpolator(new AccelerateDecelerateInterpolator())
              .withEndAction(new Runnable() {
                @Override
                public void run() {
                  content.setVisibility(View.GONE);
                }
              }).start();

          arrow.animate().rotation(0f).setDuration(EXPAND_DURATION_MS).start();
        }
      }
    });
  }

  @Override
  public boolean onSupportNavigateUp() {
    onBackPressed();
    return true;
  }

    private void applyBuildInfo() {
        String ver = "";
        try {
            android.content.pm.PackageInfo pi = getPackageManager()
                    .getPackageInfo(getPackageName(), 0);
            ver = pi.versionName + " (" + pi.versionCode + ")";
        } catch (Throwable ignored) {
        }
        try {
            androidx.appcompat.widget.Toolbar tb =
                    (androidx.appcompat.widget.Toolbar) findViewById(R.id.toolbar_main);
            if (tb != null) {
                tb.setSubtitle(ver.length() > 0 ? "Version " + ver : "");
            }
        } catch (Throwable ignored) {
        }
    }

}
