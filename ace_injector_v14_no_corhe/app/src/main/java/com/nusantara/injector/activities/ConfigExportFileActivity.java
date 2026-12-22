package com.nusantara.injector.activities;

import android.app.DatePickerDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import androidx.appcompat.widget.SwitchCompat;
import androidx.appcompat.widget.Toolbar;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import com.nusantara.mdevz.config.ConfigParser;
import com.nusantara.mdevz.config.Settings;
import com.nusantara.mdevz.util.FileUtils;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.text.DateFormat;
import java.util.Calendar;
import vpn.aceinjector.by.toxicdeemodder.R;

import android.provider.DocumentsContract;
import java.io.ByteArrayOutputStream;

public class ConfigExportFileActivity extends BaseActivity
        implements CompoundButton.OnCheckedChangeListener, View.OnClickListener {
    private static final String TAG = ConfigExportFileActivity.class.getSimpleName();
    private static final int CREATE_CONFIG_REQUEST = 2002;

    private Settings mConfig;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mConfig = new Settings(this);

        doLayout();

        if (savedInstanceState != null) {
            restoreExportState(savedInstanceState);
        }

        // Storage permission is optional now. Export uses the system document
        // picker (works on Android 10+ scoped storage) with an app-folder fallback.
        requestPermissions();
    }

    @Override
    public boolean onSupportNavigateUp() {
        super.onBackPressed();
        return true;
    }

    /**
     * Main Views
     */
    private androidx.appcompat.widget.SwitchCompat validadeCheck;
    private TextView validadeText;
    private EditText nomeEdit;
    private EditText mensagemEdit;
    private EditText passwordEdit;
    private EditText passwordConfirmEdit;

    private boolean mIsProteger = false;
    private String mMensagem = "";
    private boolean mPedirSenha = false;
    private boolean mBloquearRoot = false;
    private String pendingExportName = "";

    private void doLayout() {
        setContentView(R.layout.activity_config_export);

        Toolbar toolbar = (Toolbar) findViewById(R.id.toolbar_main);
        setSupportActionBar(toolbar);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        // impede autoinicio dos editText
        findViewById(R.id.activity_config_exportMainLinearLayout).requestFocus();

        nomeEdit = (EditText) findViewById(R.id.activity_config_exportNomeEdit);
        androidx.appcompat.widget.SwitchCompat protegerCheck = (androidx.appcompat.widget.SwitchCompat) findViewById(
                R.id.activity_config_exportProtegerCheck);
        validadeCheck = (androidx.appcompat.widget.SwitchCompat) findViewById(R.id.activity_config_exportValidadeCheck);
        validadeText = (TextView) findViewById(R.id.activity_config_exportValidadeText);
        mensagemEdit = (EditText) findViewById(R.id.activity_config_exportMensagemEdit);
        passwordEdit = (EditText) findViewById(R.id.activity_config_exportPassword);
        passwordConfirmEdit = (EditText) findViewById(R.id.activity_config_exportPasswordConfirm);
        passwordEdit.setHint("Optional - leave empty to lock without a password");
        passwordConfirmEdit.setHint("Repeat the password (optional)");
        Button exportarButton = (Button) findViewById(R.id.activity_config_exportButton);
        androidx.appcompat.widget.SwitchCompat blockRootCheck = (androidx.appcompat.widget.SwitchCompat) findViewById(
                R.id.activity_config_exportBlockRootCheck);

        showSegurancaLayout(false);
        mensagemEdit.setText(mConfig.getMensagemConfigExportar());

        validadeCheck.setOnCheckedChangeListener(this);
        protegerCheck.setOnCheckedChangeListener(this);
        exportarButton.setOnClickListener(this);
        blockRootCheck.setOnCheckedChangeListener(this);

    }

    private static String sanitizeFileName(String nome) {
        if (nome == null) {
            return "config";
        }
        String cleaned = nome.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
        if (cleaned.isEmpty()) {
            return "config";
        }
        return cleaned;
    }

    /**
     * Primary path: Storage Access Framework. This is the only reliable write on Android 10+ (scoped storage), where {@code /sdcard/ACE Injector} returns EACCES / "Permission denied".
     */
    private void startExport(String nome) {
        pendingExportName = sanitizeFileName(nome);
        String fileName = pendingExportName + "." + ConfigParser.FILE_EXTENSAO;

        try {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/octet-stream");
            intent.putExtra(Intent.EXTRA_TITLE, fileName);
            startActivityForResult(intent, CREATE_CONFIG_REQUEST);
        } catch (Exception e) {
            // No document UI (rare). Fall back to the app-owned folder.
            exportToAppFolder(pendingExportName);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode != CREATE_CONFIG_REQUEST) {
            return;
        }

        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }

        Uri uri = data.getData();
        try {
            final int takeFlags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            getContentResolver().takePersistableUriPermission(uri, takeFlags);
        } catch (Exception ignored) {
        }

        try {
            writeConfigToUri(uri);
            Toast.makeText(this, R.string.success_export_settings, Toast.LENGTH_SHORT).show();
            finish();
        } catch (IOException e) {
            // Remove the empty file the picker already created
            try {
                DocumentsContract.deleteDocument(getContentResolver(), uri);
            } catch (Exception ignored) {
            }
            showExportError(e);
        }
    }

    private byte[] buildConfigBytes() throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        writeConfig(buffer);
        byte[] data = buffer.toByteArray();
        if (data.length == 0) {
            throw new IOException("Export produced an empty config");
        }
        return data;
    }

    private void writeConfigToUri(Uri uri) throws IOException {
        byte[] data = buildConfigBytes(); // fails here, before touching the file, if anything is wrong
        OutputStream out = getContentResolver().openOutputStream(uri, "wt");
        if (out == null) {
            throw new IOException(getString(R.string.error_save_settings));
        }
        try (OutputStream o = out) {
            o.write(data);
            o.flush();
        } // close() errors now propagate, so a failed save is never reported as success
    }

    private void writeConfig(OutputStream out) throws IOException {
        if (mIsProteger) {
            mConfig.setMensagemConfigExportar(mMensagem);
        }

        String password = mIsProteger ? passwordEdit.getText().toString().trim() : null;
        if (password != null && password.length() == 0) {
            password = null;   // locked, but not encrypted
        }
        ConfigParser.convertDataToFile(out, this, mIsProteger, mPedirSenha, mBloquearRoot,
                mMensagem, mValidade, password);
    }

    /**
     * Fallback when the system picker is unavailable. App-specific storage does not need WRITE_EXTERNAL_STORAGE on any modern Android version.
     */
    private void exportToAppFolder(String nome) {
        File fileExport = null;
        try {
            File fileDir = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS);
            if (fileDir == null) {
                fileDir = getExternalFilesDir(null);
            }
            if (fileDir == null) {
                fileDir = getFilesDir();
            }
            if (!fileDir.exists() && !fileDir.mkdirs()) {
                throw new IOException(getString(R.string.error_permission_writer_required));
            }

            byte[] data = buildConfigBytes();
            fileExport = new File(fileDir, nome + "." + ConfigParser.FILE_EXTENSAO);
            try (FileOutputStream fos = new FileOutputStream(fileExport)) {
                fos.write(data);
                fos.flush();
                fos.getFD().sync();
            }
            Toast.makeText(this, getString(R.string.success_export_settings) + "\n"
                    + fileExport.getAbsolutePath(), Toast.LENGTH_LONG).show();
            finish();
        } catch (IOException e) {
            if (fileExport != null && fileExport.exists()) {
                fileExport.delete();
            }
            showExportError(e);
        }
    }

    private void showExportError(IOException e) {
        Toast.makeText(this, R.string.error_export_settings, Toast.LENGTH_SHORT).show();
        String message = e.getMessage();
        if (message != null && !message.trim().isEmpty()) {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Validade
     */

    private long mValidade = 0;

    private void setValidadeDate() {

        // Get Current Date
        Calendar c = Calendar.getInstance();
        final long time_hoje = c.getTimeInMillis();

        c.setTimeInMillis(time_hoje + (1000 * 60 * 60 * 24));

        int mYear = c.get(Calendar.YEAR);
        int mMonth = c.get(Calendar.MONTH);
        int mDay = c.get(Calendar.DAY_OF_MONTH);

        mValidade = c.getTimeInMillis();

        final DatePickerDialog dialog = new DatePickerDialog(this,
                new DatePickerDialog.OnDateSetListener() {
                    @Override
                    public void onDateSet(DatePicker p1, int year, int monthOfYear,
                            int dayOfMonth) {
                        Calendar c = Calendar.getInstance();
                        c.set(year, monthOfYear, dayOfMonth);

                        mValidade = c.getTimeInMillis();
                    }
                }, mYear, mMonth, mDay);

        dialog.setButton(DialogInterface.BUTTON_POSITIVE, getString(R.string.ok),
                new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog2, int which) {
                        DateFormat df = DateFormat.getDateInstance();
                        DatePicker date = dialog.getDatePicker();

                        Calendar c = Calendar.getInstance();
                        c.set(date.getYear(), date.getMonth(), date.getDayOfMonth());

                        mValidade = c.getTimeInMillis();

                        if (mValidade < time_hoje) {
                            mValidade = 0;

                            Toast.makeText(getApplicationContext(),
                                    R.string.error_date_selected_invalid, Toast.LENGTH_SHORT)
                                    .show();

                            if (validadeCheck != null)
                                validadeCheck.setChecked(false);
                        } else {
                            long dias = ((mValidade - time_hoje) / 1000 / 60 / 60 / 24);

                            if (validadeText != null) {
                                validadeText.setVisibility(View.VISIBLE);
                                validadeText.setText(
                                        String.format("%s (%s)", dias, df.format(mValidade)));
                            }
                        }
                    }
                });

        dialog.setButton(DialogInterface.BUTTON_NEGATIVE, getString(R.string.cancel),
                new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        mValidade = 0;

                        if (validadeCheck != null) {
                            validadeCheck.setChecked(false);
                        }
                    }
                });

        dialog.setOnCancelListener(new DialogInterface.OnCancelListener() {
            @Override
            public void onCancel(DialogInterface v1) {
                mValidade = 0;
                if (validadeCheck != null) {
                    validadeCheck.setChecked(false);
                }
            }
        });

        dialog.show();
    }

    private void requestPermissions() {
        FileUtils.requestForPermissionExternalStorage(this);
    }

    /**
     * Oculta/Mostra layout com opções
     */

    private int[] idsProtegerViews = { R.id.activity_config_exportValidadeCheck,
            R.id.activity_config_exportValidadeText, R.id.activity_config_exportMensagemEdit,
            R.id.activity_config_exportLayoutMensagemEdit,
            R.id.activity_config_exportBlockRootCheck, R.id.activity_config_exportPasswordLayout,
            R.id.activity_config_exportPasswordConfirmLayout,

    };

    private int[] idsProtegerChecksView = { R.id.activity_config_exportValidadeCheck,
            R.id.activity_config_exportBlockRootCheck,

    };

    private void showSegurancaLayout(boolean is) {
        if (is) {
            Toast.makeText(this, R.string.alert_block_settings, Toast.LENGTH_LONG).show();
        } else {
            for (int id : idsProtegerChecksView) {
                ((android.widget.CompoundButton) findViewById(id)).setChecked(false);
            }
        }

        for (int id : idsProtegerViews) {
            findViewById(id).setEnabled(is);
        }
    }

    @Override
    public void onCheckedChanged(CompoundButton p1, boolean is) {
        switch (p1.getId()) {
            case R.id.activity_config_exportValidadeCheck:
                if (is) {
                    setValidadeDate();
                } else {
                    mValidade = 0;
                    if (validadeText != null) {
                        validadeText.setVisibility(View.INVISIBLE);
                        validadeText.setText("");
                    }
                }
                break;

            case R.id.activity_config_exportProtegerCheck:
                mIsProteger = is;
                showSegurancaLayout(is);
                break;

            case R.id.activity_config_exportBlockRootCheck:
                mBloquearRoot = is;
                break;
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean("export_proteger", mIsProteger);
        outState.putBoolean("export_pedir_senha", mPedirSenha);
        outState.putBoolean("export_block_root", mBloquearRoot);
        outState.putLong("export_validade", mValidade);
        outState.putString("export_mensagem", mMensagem);
        outState.putString("export_pending_name", pendingExportName);
    }

    private void restoreExportState(Bundle savedInstanceState) {
        mIsProteger = savedInstanceState.getBoolean("export_proteger", false);
        mPedirSenha = savedInstanceState.getBoolean("export_pedir_senha", false);
        mBloquearRoot = savedInstanceState.getBoolean("export_block_root", false);
        mValidade = savedInstanceState.getLong("export_validade", 0);
        mMensagem = savedInstanceState.getString("export_mensagem", "");
        pendingExportName = savedInstanceState.getString("export_pending_name", "");
    }

    @Override
    protected void onResume() {
        super.onResume();

    }

    @Override
    protected void onPause() {
        super.onPause();

    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

    }

    @Override
    public void onClick(View p1) {
        switch (p1.getId()) {
            case R.id.activity_config_exportButton:
                String nomeConfig = nomeEdit.getText().toString();
                mMensagem = mIsProteger ? mensagemEdit.getText().toString() : "";

                if (nomeConfig.isEmpty()) {
                    Toast.makeText(ConfigExportFileActivity.this, R.string.error_empty_name_file,
                            Toast.LENGTH_SHORT).show();
                    return;
                }

                if (mIsProteger) {
                    String password = passwordEdit.getText().toString().trim();
                    String confirm = passwordConfirmEdit.getText().toString().trim();

                    // Password is OPTIONAL. Empty = locked config without a
                    // password: it can be imported by anyone.
                    if (password.length() > 0 || confirm.length() > 0) {
                        if (password.length() < 8 || !password.equals(confirm)) {
                            Toast.makeText(this, "Password must be 8+ characters and match, "
                                    + "or leave both fields empty", Toast.LENGTH_LONG).show();
                            return;
                        }
                    }
                }

                if (mIsProteger == false || mValidade < 0) {
                    mValidade = 0;
                }

                startExport(nomeConfig);
                break;
        }
    }

}
