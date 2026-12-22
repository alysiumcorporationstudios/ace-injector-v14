package com.nusantara.injector.activities;

import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.appcompat.widget.Toolbar;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.text.InputType;
import android.widget.Toast;
import android.widget.EditText;
import android.widget.ImageButton;

import com.nusantara.injector.MainActivity;
import com.nusantara.injector.adapter.ManagerFilesAdapter;
import com.nusantara.mdevz.config.ConfigParser;
import com.nusantara.mdevz.config.Settings;
import com.nusantara.mdevz.logger.SkStatus;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import vpn.aceinjector.by.toxicdeemodder.R;

public class ConfigImportFileActivity extends BaseActivity
    implements ManagerFilesAdapter.OnItemClickListener {

  private static final String TAG = ConfigImportFileActivity.class.getSimpleName();

  private static final String RESTORE_CURRENT_PATH = "restoreCurrentPath";

  private static final String HOME_PATH = android.os.Environment.getExternalStorageDirectory()
      .toString();

  private static final int PERMISSION_REQUEST_CODE = 1;
  private static final int PICK_CONFIG_REQUEST = 2001;

  private static final String BACK_DIR = "../";

  private RecyclerView rvManagerList;
  private ManagerFilesAdapter adapter;

  private List<ManagerFilesAdapter.ManagerItem> folderList;
  private List<ManagerFilesAdapter.ManagerItem> fileList;

  private String currentPath;
  private File backDir;
  private String pathAbertoPeloInicio;

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);

    if (SkStatus.isTunnelActive()) {
      Toast.makeText(this, R.string.error_tunnel_service_execution, Toast.LENGTH_SHORT).show();

      finish();
      return;
    }

    /*
     * First check whether this Activity was opened by another application with an .acei file.
     */
    Intent intent = getIntent();
    Uri data = intent != null ? intent.getData() : null;

    if (data != null) {
      importFromUri(data);
      return;
    }

    /*
     * Normal import screen.
     */
    setContentView(R.layout.activity_config_import);

    setFinishOnTouchOutside(false);

    rvManagerList = (RecyclerView) findViewById(R.id.rvMain_ManagerList);

    setToolbar();

    /*
     * Android 11+ uses scoped storage. We therefore don't depend on WRITE_EXTERNAL_STORAGE for content:// imports.
     */
    if (savedInstanceState != null) {
      currentPath = savedInstanceState.getString(RESTORE_CURRENT_PATH);

      if (currentPath != null) {
        fileManager(currentPath);
      } else {
        startMainListManager();
      }

    } else {
      startMainListManager();
    }
  }

  @Override
  protected void onSaveInstanceState(Bundle outState) {
    outState.putString(RESTORE_CURRENT_PATH, currentPath);

    super.onSaveInstanceState(outState);
  }

  /*
   * ------------------------------------------------------------ Toolbar ------------------------------------------------------------
   */

  private Toolbar mToolbar;

  private void setToolbar() {
    mToolbar = (Toolbar) findViewById(R.id.toolbar_main);

    if (mToolbar != null) {
      setSupportActionBar(mToolbar);

      if (getSupportActionBar() != null) {
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
      }
    }
  }

  @Override
  public boolean onSupportNavigateUp() {
    onBackPressed();
    return true;
  }

  /*
   * ------------------------------------------------------------ Start screen ------------------------------------------------------------
   */

  private void startMainListManager() {

    folderList = new ArrayList<>();
    fileList = new ArrayList<>();

    // Prefer SAF first: it can access user-selected documents on Android 11+
    // even when the legacy File API cannot enumerate shared-storage folders.
    folderList.add(new ManagerFilesAdapter.ManagerItem(getString(R.string.select_file_setting),
        "SYSTEM_FILE_PICKER", getString(R.string.settings_import)));

    currentPath = null;
    pathAbertoPeloInicio = null;
    backDir = null;

    if (mToolbar != null) {
      mToolbar.setSubtitle(R.string.select_file_setting);
    }

    /*
     * Keep the old custom browser for locations that are accessible, but don't depend on them being accessible.
     */
    String[] listDirs = { HOME_PATH + "/Download", HOME_PATH + "/ACE Injector" };

    for (String path : listDirs) {

      File directory = new File(path);

      if (directory.exists() && directory.isDirectory() && !directory.isHidden()
          && directory.canRead()) {

        String dirName = directory.getName();

        folderList.add(new ManagerFilesAdapter.ManagerItem(dirName, directory.getAbsolutePath(),
            getString(R.string.dir_name)));
      }
    }

    adapter = new ManagerFilesAdapter(this, folderList);

    rvManagerList.setLayoutManager(new LinearLayoutManager(this));

    adapter.setOnItemClickListener(this);

    rvManagerList.setAdapter(adapter);
  }

  /*
   * ------------------------------------------------------------ RecyclerView ------------------------------------------------------------
   */

  @Override
  public void onItemClick(View view, int position) {

    if (folderList == null || position < 0 || position >= folderList.size()) {
      return;
    }

    String selectedPath = folderList.get(position).getDirPath();

    /*
     * Android system file picker.
     */
    if ("SYSTEM_FILE_PICKER".equals(selectedPath)) {
      openConfigPicker();
      return;
    }

    File file = new File(selectedPath);

    if (file.isDirectory()) {
      fileManager(selectedPath);
      return;
    }

    /*
     * File selected directly.
     */
    if (isAceiFile(file)) {

      try {

        InputStream input = new FileInputStream(file);

        importarConfigInputFile(input);

      } catch (FileNotFoundException e) {

        Toast.makeText(this, R.string.error_file_not_found, Toast.LENGTH_SHORT).show();
      }

    } else {

      Toast.makeText(this, R.string.error_file_config_incompatible, Toast.LENGTH_SHORT).show();
    }
  }

  @Override
  public void onItemLongClick(View view, int position) {

    if (folderList == null || position < 0 || position >= folderList.size()) {
      return;
    }

    String path = folderList.get(position).getDirPath();

    if ("SYSTEM_FILE_PICKER".equals(path)) {
      return;
    }

    File file = new File(path);

    if (!file.isDirectory()) {
      showApagarPrompt(file);
    }
  }

  /*
   * ------------------------------------------------------------ Android file picker ------------------------------------------------------------
   */

  private void openConfigPicker() {

    try {

      Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);

      intent.addCategory(Intent.CATEGORY_OPENABLE);

      // .acei is an application-specific extension and many providers report
      // it as octet-stream, XML, or plain text. Keep the wildcard fallback and
      // explicitly advertise the MIME types used by common document providers.
      intent.setType("*/*");
      intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {
          "application/octet-stream",
          "application/xml",
          "text/xml",
          "text/plain",
          "application/zip",
          "*/*"
      });
      intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false);
      startActivityForResult(intent, PICK_CONFIG_REQUEST);

    } catch (Exception e) {

      Toast.makeText(this, "Unable to open file picker", Toast.LENGTH_SHORT).show();
    }
  }

  @Override
  protected void onActivityResult(int requestCode, int resultCode, Intent data) {

    super.onActivityResult(requestCode, resultCode, data);

    if (requestCode != PICK_CONFIG_REQUEST) {
      return;
    }

    if (resultCode != RESULT_OK || data == null || data.getData() == null) {

      return;
    }

    Uri uri = data.getData();

    /*
     * Keep permission for this URI if possible.
     */
    try {

      final int takeFlags = data.getFlags()
          & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);

      getContentResolver().takePersistableUriPermission(uri, takeFlags);

    } catch (Exception ignored) {
      /*
       * Some providers don't support persistable permissions. That's fine because we only need the stream now.
       */
    }

    importFromUri(uri);
  }

  /*
   * ------------------------------------------------------------ URI importer ------------------------------------------------------------
   */

  private void importFromUri(Uri uri) {

    if (uri == null) {
      Toast.makeText(this, R.string.error_file_config_incompatible, Toast.LENGTH_SHORT).show();

      finish();
      return;
    }

    String fileName = getFileName(uri);

    /*
     * Some providers don't expose a filename. In that case check the URI itself.
     */
    if (fileName == null || fileName.trim().isEmpty()) {
      // Document providers commonly encode the actual display name in the
      // document ID, so decode the URI before applying the extension check.
      fileName = Uri.decode(uri.toString());
    }

    if (!isAceiName(fileName)) {

      Toast.makeText(this, R.string.error_file_config_incompatible, Toast.LENGTH_SHORT).show();

      finish();
      return;
    }

    try {

      InputStream input = getContentResolver().openInputStream(uri);

      if (input == null) {
        throw new IOException(getString(R.string.error_file_not_found));
      }

      importarConfigInputFile(input);

    } catch (FileNotFoundException e) {

      Toast.makeText(this, R.string.error_file_not_found, Toast.LENGTH_SHORT).show();

      finish();

    } catch (Exception e) {

      Toast.makeText(this, e.getMessage() != null ? e.getMessage()
          : getString(R.string.error_file_config_incompatible), Toast.LENGTH_SHORT).show();

      finish();
    }
  }

  /*
   * ------------------------------------------------------------ File manager ------------------------------------------------------------
   */

  private void fileManager(String folderPath) {

    if (folderPath == null || folderPath.equals(BACK_DIR)) {

      if (backDir != null && canGoBackFolder()) {

        folderPath = backDir.getPath();

      } else {

        startMainListManager();
        return;
      }
    }

    File path = new File(folderPath);

    if (!path.exists() || !path.isDirectory() || !path.canRead()) {

      Toast.makeText(this, "Unable to access folder", Toast.LENGTH_SHORT).show();

      startMainListManager();
      return;
    }

    folderList = new ArrayList<>();
    fileList = new ArrayList<>();

    if (currentPath == null) {
      pathAbertoPeloInicio = folderPath;
    }

    currentPath = folderPath;

    if (mToolbar != null) {
      mToolbar.setSubtitle(folderPath);
    }

    if (path.getParentFile() != null && !currentPath.equals(pathAbertoPeloInicio)) {

      backDir = path.getParentFile();
    }

    File[] files = path.listFiles();

    if (files == null) {

      Toast.makeText(this, "Unable to read folder", Toast.LENGTH_SHORT).show();

      return;
    }

    for (File file : files) {

      if (file == null || file.isHidden()) {
        continue;
      }

      if (file.isDirectory()) {

        if (!file.canRead()) {
          continue;
        }
        folderList.add(new ManagerFilesAdapter.ManagerItem(file.getName(), file.getPath(),
            getString(R.string.dir_name)));

      } else if (isAceiFile(file)) {

        String dateLastModified = String.format("%s %s",
            android.text.format.DateFormat.getDateFormat(this).format(file.lastModified()),

            android.text.format.DateFormat.getTimeFormat(this).format(file.lastModified()));

        fileList.add(
            new ManagerFilesAdapter.ManagerItem(file.getName(), file.getPath(), dateLastModified));
      }
    }

    Collections.sort(folderList);
    Collections.sort(fileList);

    folderList.addAll(fileList);

    /*
     * Back item.
     */
    if (canGoBackFolder() || currentPath.equals(pathAbertoPeloInicio)) {

      folderList.add(0, new ManagerFilesAdapter.ManagerItem("...", BACK_DIR, "Back"));
    }

    adapter = new ManagerFilesAdapter(this, folderList);

    rvManagerList.setLayoutManager(new LinearLayoutManager(this));

    adapter.setOnItemClickListener(this);

    rvManagerList.setAdapter(adapter);
  }

  @Override
  public void onBackPressed() {

    if (currentPath != null && (canGoBackFolder() || currentPath.equals(pathAbertoPeloInicio))) {

      fileManager(BACK_DIR);

    } else {

      super.onBackPressed();
    }
  }

  private boolean canGoBackFolder() {

    if (backDir != null) {

      return backDir.canRead() && !backDir.getPath().equals(currentPath);
    }

    return false;
  }

  /*
   * ------------------------------------------------------------ Import configuration ------------------------------------------------------------
   */

  public void importarConfigInputFile(InputStream inputFile) {

    if (inputFile == null) {

      Toast.makeText(this, R.string.error_file_not_found, Toast.LENGTH_SHORT).show();

      finish();
      return;
    }

    byte[] data;
    try {
      data = ConfigParser.getBytesArrayInputStream(inputFile).toByteArray();
    } catch (IOException e) {
      Toast.makeText(this, getString(R.string.error_file_config_incompatible),
          Toast.LENGTH_LONG).show();
      finish();
      return;
    } finally {
      try {
        inputFile.close();
      } catch (Exception ignored) {
      }
    }

    if (ConfigParser.isPasswordProtected(data)) {
      showPasswordDialog(data);
      return;
    }
    importDecodedBytes(data, null);
  }

  private void showPasswordDialog(final byte[] data) {
    final View passwordLayout = getLayoutInflater().inflate(
        R.layout.dialog_config_password, null, false);
    final EditText password = (EditText) passwordLayout.findViewById(R.id.config_password);
    final ImageButton showPassword = (ImageButton) passwordLayout.findViewById(
        R.id.config_show_password);
    final boolean[] passwordVisible = new boolean[] { false };

    showPassword.setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View view) {
        int selection = password.getSelectionStart();
        passwordVisible[0] = !passwordVisible[0];
        if (passwordVisible[0]) {
          password.setInputType(InputType.TYPE_CLASS_TEXT
              | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        } else {
          password.setInputType(InputType.TYPE_CLASS_TEXT
              | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        password.setSelection(Math.max(0, Math.min(selection, password.length())));
      }
    });

    final AlertDialog dialog = new AlertDialog.Builder(this)
        .setTitle("Enter configuration password")
        .setView(passwordLayout)
        .setNegativeButton(R.string.cancel, null)
        .setPositiveButton(R.string.ok, null)
        .create();
    dialog.setOnShowListener(new DialogInterface.OnShowListener() {
      @Override
      public void onShow(DialogInterface ignored) {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
          @Override
          public void onClick(View view) {
            String entered = password.getText().toString();
            try {
              boolean success = ConfigParser.convertInputAndSave(
                  new java.io.ByteArrayInputStream(data), ConfigImportFileActivity.this, entered);
              if (!success) throw new IOException(getString(R.string.error_save_settings));
              Toast.makeText(ConfigImportFileActivity.this, R.string.success_import_settings,
                  Toast.LENGTH_SHORT).show();
              dialog.dismiss();
              MainActivity.updateMainViews(ConfigImportFileActivity.this);
              finish();
            } catch (IOException e) {
              password.selectAll();
              Toast.makeText(ConfigImportFileActivity.this,
                  e.getMessage() != null ? e.getMessage() : "Incorrect configuration password",
                  Toast.LENGTH_LONG).show();
              password.requestFocus();
            }
          }
        });
      }
    });
    dialog.setOnCancelListener(new DialogInterface.OnCancelListener() {
      @Override public void onCancel(DialogInterface ignored) { finish(); }
    });
    dialog.show();
    password.requestFocus();
    dialog.getWindow().setSoftInputMode(
        android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
  }

  private void importDecodedBytes(byte[] data, String password) {
    try {
      boolean success = ConfigParser.convertInputAndSave(
          new java.io.ByteArrayInputStream(data), this, password);

      if (!success) {

        throw new IOException(getString(R.string.error_save_settings));
      }

      long mValidade = new Settings(this).getPrefsPrivate().getLong(Settings.CONFIG_VALIDADE_KEY,
          0);

      if (mValidade > 0) {

        SkStatus.logInfo(R.string.log_settings_valid,
            android.text.format.DateFormat.getDateFormat(this).format(mValidade));
      }

      Toast.makeText(this, R.string.success_import_settings, Toast.LENGTH_SHORT).show();

      /*
       * Refresh the main UI after importing.
       */
      MainActivity.updateMainViews(this);

    } catch (IOException e) {

      String message = e.getMessage();

      if (message == null || message.trim().isEmpty()) {

        message = getString(R.string.error_file_config_incompatible);
      }

      Toast.makeText(this, message, Toast.LENGTH_LONG).show();

    } finally {
      finish();
    }
  }

  /*
   * ------------------------------------------------------------ Permissions ------------------------------------------------------------
   */

  private boolean permissionGranted() {

    if (android.os.Build.VERSION.SDK_INT >= 33) {
      return true;
    }

    int result = ContextCompat.checkSelfPermission(this,
        android.Manifest.permission.WRITE_EXTERNAL_STORAGE);

    return result == PackageManager.PERMISSION_GRANTED;
  }

  private void requestPermissionInfo() {

    if (android.os.Build.VERSION.SDK_INT >= 33) {
      return;
    }

    if (ActivityCompat.shouldShowRequestPermissionRationale(this,
        android.Manifest.permission.WRITE_EXTERNAL_STORAGE)) {

      AlertDialog.Builder dialog = new AlertDialog.Builder(this);

      dialog.setTitle(R.string.title_permission_request);

      dialog.setMessage(R.string.message_permission_request);

      dialog.setOnCancelListener(new DialogInterface.OnCancelListener() {
        @Override
        public void onCancel(DialogInterface dialog) {
          finish();
        }
      });

      dialog.setPositiveButton(R.string.ok, new DialogInterface.OnClickListener() {
        @Override
        public void onClick(DialogInterface dialog, int which) {

          ActivityCompat.requestPermissions(ConfigImportFileActivity.this,
              new String[] { android.Manifest.permission.WRITE_EXTERNAL_STORAGE },
              PERMISSION_REQUEST_CODE);
        }
      });

      dialog.setNegativeButton(R.string.cancel, new DialogInterface.OnClickListener() {
        @Override
        public void onClick(DialogInterface dialog, int which) {
          finish();
        }
      });

      dialog.show();

    } else {

      ActivityCompat.requestPermissions(this,
          new String[] { android.Manifest.permission.WRITE_EXTERNAL_STORAGE },
          PERMISSION_REQUEST_CODE);
    }
  }

  @Override
  public void onRequestPermissionsResult(int requestCode, String[] permissions,
      int[] grantResults) {

    super.onRequestPermissionsResult(requestCode, permissions, grantResults);

    if (requestCode == PERMISSION_REQUEST_CODE) {

      if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {

        startMainListManager();

      } else {

        startMainListManager();
      }
    }
  }

  /*
   * ------------------------------------------------------------ Helpers ------------------------------------------------------------
   */

  private boolean isAceiFile(File file) {

    if (file == null) {
      return false;
    }

    return isAceiName(file.getName());
  }

  private boolean isAceiName(String name) {

    if (name == null) {
      return false;
    }

    String lower = Uri.decode(name).trim().toLowerCase(java.util.Locale.US);

    return lower.endsWith("." + ConfigParser.FILE_EXTENSAO.toLowerCase(java.util.Locale.US));
  }

  private String getFileName(Uri uri) {

    Cursor cursor = null;

    try {

      cursor = getContentResolver().query(uri, new String[] { OpenableColumns.DISPLAY_NAME }, null,
          null, null);

      if (cursor != null && cursor.moveToFirst()) {

        int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);

        if (index >= 0) {
          return cursor.getString(index);
        }
      }

    } catch (Exception ignored) {

    } finally {

      if (cursor != null) {
        cursor.close();
      }
    }

    return null;
  }

  public String getExtension(File file) {

    if (file == null) {
      return "";
    }

    String filename = file.getAbsolutePath();

    int position = filename.lastIndexOf(".");

    if (position >= 0 && position < filename.length() - 1) {

      return filename.substring(position + 1);
    }

    return "";
  }

  /*
   * ------------------------------------------------------------ Delete ------------------------------------------------------------
   */

  private void showApagarPrompt(final File file) {

    AlertDialog dialog = new AlertDialog.Builder(this).create();

    dialog.setTitle(R.string.title_delete_file);

    dialog.setMessage(getString(R.string.alert_delete_file));

    dialog.setButton(DialogInterface.BUTTON_POSITIVE, getString(R.string.yes),
        new DialogInterface.OnClickListener() {
          @Override
          public void onClick(DialogInterface dialog, int which) {

            if (file.delete()) {

              fileManager(currentPath);

            } else {

              Toast
                  .makeText(getApplicationContext(), R.string.error_delete_file, Toast.LENGTH_SHORT)
                  .show();
            }
          }
        });

    dialog.setButton(DialogInterface.BUTTON_NEGATIVE, getString(R.string.no),
        new DialogInterface.OnClickListener() {
          @Override
          public void onClick(DialogInterface dialog, int which) {
          }
        });

    dialog.show();
  }
}