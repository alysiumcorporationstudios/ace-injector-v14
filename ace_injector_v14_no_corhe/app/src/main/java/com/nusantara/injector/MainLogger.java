package com.nusantara.injector;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.appcompat.widget.Toolbar;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import com.nusantara.injector.adapter.LogsAdapter;
import com.nusantara.mdevz.logger.LogItem;
import com.nusantara.mdevz.logger.SkStatus;

import vpn.aceinjector.by.toxicdeemodder.R;

public class MainLogger extends AppCompatActivity implements LogsAdapter.OnItemClickListener {

  private LogsAdapter mLogAdapter;
  private RecyclerView logList;

  @Override
  protected void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    setContentView(R.layout.logger);

    Toolbar toolbar = (Toolbar) findViewById(R.id.toolbar_main);
    setSupportActionBar(toolbar);
    if (getSupportActionBar() != null) {
      getSupportActionBar().setDisplayHomeAsUpEnabled(true);
      getSupportActionBar().setTitle("VPN Logs");
    }

    LinearLayoutManager layoutManager = new LinearLayoutManager(this);
    mLogAdapter = new LogsAdapter(layoutManager, this);
    mLogAdapter.setOnItemClickListener(this);

    logList = (RecyclerView) findViewById(R.id.recyclerLog);
    logList.setLayoutManager(layoutManager);
    logList.setAdapter(mLogAdapter);
    mLogAdapter.scrollToLastPosition();
  }

  @Override
  public boolean onCreateOptionsMenu(Menu menu) {
    getMenuInflater().inflate(R.menu.logs_menu, menu);
    return true;
  }

  @Override
  public boolean onOptionsItemSelected(MenuItem item) {
    switch (item.getItemId()) {
      case R.id.Share_Logs:
        shareLogs();
        return true;

      case R.id.miCopyLogs:
        copyLogs(getLog());
        return true;

      case R.id.miLimparLogs:
        if (mLogAdapter != null) {
          mLogAdapter.clearLog();
        }
        return true;

      case android.R.id.home:
        finish();
        return true;

      default:
        return super.onOptionsItemSelected(item);
    }
  }

  @Override
  public void onItemClick(View view, int position, String logText) {
    showLogActions(logText);
  }

  @Override
  public void onItemLongClick(View view, int position, String logText) {
    showLogActions(logText);
  }

  private void showLogActions(final String logText) {
    final String safeText = logText == null ? "" : logText;

    new AlertDialog.Builder(this).setTitle("VPN log").setMessage(safeText)
        .setNegativeButton("Copy", new DialogInterface.OnClickListener() {
          @Override
          public void onClick(DialogInterface dialog, int which) {
            copyLogs(safeText);
          }
        }).setPositiveButton("Ask ASPIRE AI", new DialogInterface.OnClickListener() {
          @Override
          public void onClick(DialogInterface dialog, int which) {
            com.nusantara.injector.activities.AspireAiChatActivity.openWithError(MainLogger.this,
                safeText);
          }
        }).show();
  }

  private String getLog() {
    StringBuilder log = new StringBuilder();
    if (mLogAdapter == null) {
      return "";
    }

    for (int i = 0; i < mLogAdapter.getItemCount(); i++) {
      LogItem item = mLogAdapter.getItem(i);
      log.append(SkStatus.getSafeLogText(this, item)).append("\n");
    }
    return log.toString();
  }

  private void copyLogs(String text) {
    ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
    clipboard.setPrimaryClip(ClipData.newPlainText("VPN Logs", text == null ? "" : text));
    Toast.makeText(this, "Logs copied", Toast.LENGTH_SHORT).show();
  }

  private void shareLogs() {
    String log = getLog();
    if (log.trim().isEmpty()) {
      Toast.makeText(this, "No logs to share", Toast.LENGTH_SHORT).show();
      return;
    }

    Intent share = new Intent(Intent.ACTION_SEND);
    share.setType("text/plain");
    share.putExtra(Intent.EXTRA_SUBJECT, "VPN Logs");
    share.putExtra(Intent.EXTRA_TEXT, log);
    startActivity(Intent.createChooser(share, "Share VPN logs"));
  }

  @Override
  public boolean onSupportNavigateUp() {
    finish();
    return true;
  }

  @Override
  public void finish() {
    super.finish();
    // overridePendingTransition(R.anim.up_enter, R.anim.up_exit);
  }
}
