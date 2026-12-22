package com.nusantara.injector;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.provider.Settings;
import android.view.View;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.ViewCompat;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.nusantara.injector.activities.BaseActivity;
import com.nusantara.injector.account.AccountManager;
import com.nusantara.injector.account.OnboardingActivity;

import vpn.aceinjector.by.toxicdeemodder.R;

public class LauncherActivity extends BaseActivity {

  private static final int NOTIFICATION_PERMISSION_REQUEST = 1001;
  private static final int MANAGE_STORAGE_REQUEST = 1002;
  private static final int LEGACY_STORAGE_REQUEST = 1003;

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
    getWindow().setStatusBarColor(android.graphics.Color.TRANSPARENT);
    getWindow().setNavigationBarColor(android.graphics.Color.TRANSPARENT);
    MainActivity.enforceOriginalPackage(this);
    setContentView(R.layout.activity_splash_screen);
    View splashRoot = findViewById(R.id.splash_root);
    ViewCompat.setOnApplyWindowInsetsListener(splashRoot, (view, insets) -> {
      androidx.core.graphics.Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
      view.setPadding(view.getPaddingLeft(), bars.top, view.getPaddingRight(), bars.bottom);
      return insets;
    });
    ViewCompat.requestApplyInsets(splashRoot);

    animateSplashIn();
    
    // DELAY 5 seconds so user can see launcher UI
    new Handler().postDelayed(() -> {
        if (!AccountManager.isOnboarded(this)) {
          startActivity(new Intent(this, OnboardingActivity.class));
          finish();
        } else {
          requestPermissionsIfNeeded();
        }
    }, 5000);
  }

  private void animateSplashIn() {
    ImageView logo = (ImageView) findViewById(R.id.splash_logo);
    TextView appName = (TextView) findViewById(R.id.splash_app_name);
    TextView tagline = (TextView) findViewById(R.id.splash_tagline);
    ProgressBar progress = (ProgressBar) findViewById(R.id.splash_progress);
    TextView footer = (TextView) findViewById(R.id.splash_footer);

    if (logo != null) {
      logo.setAlpha(0f);
      logo.setScaleX(0.85f);
      logo.setScaleY(0.85f);
      logo.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(420)
          .setInterpolator(new AccelerateDecelerateInterpolator()).start();
    }

    fadeUpWithDelay(appName, 180);
    fadeUpWithDelay(tagline, 260);
    fadeUpWithDelay(progress, 380);
    fadeUpWithDelay(footer, 380);
  }

  private void fadeUpWithDelay(View view, long delayMs) {
    if (view == null) return;
    view.setAlpha(0f);
    view.setTranslationY(16f);
    view.animate().alpha(1f).translationY(0f).setStartDelay(delayMs).setDuration(320)
        .setInterpolator(new AccelerateDecelerateInterpolator()).start();
  }

  private void requestPermissionsIfNeeded() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      if (!Environment.isExternalStorageManager()) {
        requestManageStorage();
        return;
      }
    } else {
      if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
        requestPermissions(new String[] { Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE }, LEGACY_STORAGE_REQUEST);
        return;
      }
    }
    requestNotificationPermissionIfNeeded();
  }

  private void requestManageStorage() {
    try {
      Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
      intent.setData(Uri.parse("package:" + getPackageName()));
      startActivityForResult(intent, MANAGE_STORAGE_REQUEST);
    } catch (Exception e) {
      Intent fallback = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
      startActivityForResult(fallback, MANAGE_STORAGE_REQUEST);
    }
  }

  private void requestNotificationPermissionIfNeeded() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
        requestPermissions(new String[] { Manifest.permission.POST_NOTIFICATIONS },
            NOTIFICATION_PERMISSION_REQUEST);
        return;
      }
    }
    openMainActivity();
  }

  @Override
  protected void onActivityResult(int requestCode, int resultCode, Intent data) {
    super.onActivityResult(requestCode, resultCode, data);
    if (requestCode == MANAGE_STORAGE_REQUEST) {
      requestNotificationPermissionIfNeeded();
    }
  }

  @Override
  public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
    super.onRequestPermissionsResult(requestCode, permissions, grantResults);
    if (requestCode == LEGACY_STORAGE_REQUEST) {
      requestNotificationPermissionIfNeeded();
    } else if (requestCode == NOTIFICATION_PERMISSION_REQUEST) {
      openMainActivity();
    }
  }

  @Override
  public void onBackPressed() {
    finish();
  }

  private void openMainActivity() {
    Intent intent = new Intent(this, MainActivity.class);
    intent.setFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
    startActivity(intent);
    finish();
  }
}
