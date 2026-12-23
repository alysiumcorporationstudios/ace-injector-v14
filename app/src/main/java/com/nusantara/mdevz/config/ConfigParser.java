package com.nusantara.mdevz.config;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import com.nusantara.mdevz.logger.SkStatus;
import com.nusantara.mdevz.util.Cripto;
import com.nusantara.mdevz.util.FileUtils;
import com.nusantara.mdevz.util.securepreferences.crypto.Cryptor;
import com.nusantara.mdevz.util.securepreferences.model.SecurityConfig;
import com.nusantara.mdevz.v2ray.V2RayProfile;
import com.nusantara.mdevz.v2ray.V2RayProfileStore;
import org.json.JSONObject;
import com.scottyab.rootbeer.RootBeer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.security.SecureRandom;
import java.util.Calendar;
import java.util.Properties;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import android.util.Base64;
import android.util.Log;
import vpn.aceinjector.pro.by.toxicdeemodder.R;

/**
 */
public class ConfigParser {
    private static final String TAG = ConfigParser.class.getSimpleName();
    public static final String CONVERTED_PROFILE = "converted Profile";

    public static final String FILE_EXTENSAO = "acei";
    private static final String KEY_PASSWORD = "cinbdf665$4";
    private static final String PASSWORD_FORMAT = "ACEI3:";
    private static final int PBKDF2_ITERATIONS = 150000;

    private static final String SETTING_VERSION = "file.appVersionCode",
            SETTING_VALIDADE = "file.validade", SETTING_PROTEGER = "file.proteger",
            SETTING_AUTOR_MSG = "file.msg";

    // ------------------------------------------------------------------
    // ACE: V2Ray profiles travel through the same .acei container
    // ------------------------------------------------------------------

    /** Property carrying the serialized V2Ray profile JSON. */
    public static final String V2RAY_PROFILE_KEY = "v2ray_profile";
    /** tunnel_type string for V2Ray rows (V2Ray has no integer tunnel id). */
    public static final String TUNNEL_TYPE_V2RAY = "v2ray";

    /**
     * Builds the .acei payload bytes for a V2Ray profile. Locked by default
     * (protect=true, no password → locked but importable; with a password the
     * file is encrypted with the standard ACEI3 scheme).
     */
    public static byte[] buildV2RayAcei(Context ctx, V2RayProfile profile,
            String password, boolean protect) throws IOException {
        try {
            Properties p = new Properties();
            p.setProperty(SETTING_VERSION, Integer.toString(getBuildId(ctx)));
            p.setProperty(SETTING_VALIDADE, "0");
            p.setProperty(SETTING_PROTEGER, protect ? "1" : "0");
            p.setProperty(Settings.TUNNELTYPE_KEY, TUNNEL_TYPE_V2RAY);
            p.setProperty(V2RAY_PROFILE_KEY, profile.toJson().toString());
            ByteArrayOutputStream xml = new ByteArrayOutputStream();
            p.storeToXML(xml, "Arquivo de Configuração");
            InputStream encoded = encodeInput(
                    new ByteArrayInputStream(xml.toByteArray()),
                    protect ? password : null);
            return getBytesArrayInputStream(encoded).toByteArray();
        } catch (IOException e) {
            throw e;
        } catch (Throwable t) {
            throw new IOException("Could not build the config file", t);
        }
    }

    /**
     * Import branch for tunnel_type=v2ray files: saves the profile into the
     * Keystore-encrypted V2Ray profile store (locked by default) and makes
     * V2Ray the tunnel type. Runs before the SSH property handling.
     */
    private static boolean importV2RayProfile(Context mContext, Properties mConfigFile,
            boolean mIsProteger) throws IOException {
        String raw = mConfigFile.getProperty(V2RAY_PROFILE_KEY);
        if (raw == null || raw.trim().isEmpty()) {
            throw new IOException(mContext.getString(R.string.error_file_settings_invalid));
        }
        V2RayProfile p;
        try {
            p = V2RayProfile.fromJson(new org.json.JSONObject(raw));
        } catch (org.json.JSONException e) {
            throw new IOException(mContext.getString(R.string.error_file_settings_invalid));
        }
        // ACE: imported V2Ray profiles are ALWAYS locked — no editing, no
        // viewing of details (regardless of the file's proteger flag). The
        // editor opens on the lock card only; connect/delete still work.
        p.locked = true;
        p.fromServer = false;   // a shared file is a local profile, not server-managed
        String id = V2RayProfileStore.save(mContext, p);
        V2RayProfileStore.setActive(mContext, id);
        new Settings(mContext).getPrefsPrivate().edit()
                .putInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_V2RAY)
                .commit();
        return true;
    }

    
        /**
     * Applies a server from the online list. Goes through the same checks and the
     * same save code as importing a .acei file.
     */
    public static boolean applyServer(Context ctx, int tunnelType, String host, int port,
            String user, String pass, String payload, String sni,
            String proxyHost, int proxyPort, boolean locked) throws IOException {
        try {
            Settings settings = new Settings(ctx);
            SharedPreferences prefs = settings.getPrefsPrivate();

            Properties p = new Properties();
            p.setProperty(SETTING_VALIDADE, "0");
            p.setProperty(SETTING_PROTEGER, locked ? "1" : "0");
            p.setProperty(Settings.TUNNELTYPE_KEY, Integer.toString(tunnelType));
            p.setProperty(Settings.SERVIDOR_KEY, host);
            p.setProperty(Settings.SERVIDOR_PORTA_KEY, Integer.toString(port));
            p.setProperty(Settings.USUARIO_KEY, user);
            p.setProperty(Settings.SENHA_KEY, pass);
            p.setProperty(Settings.CUSTOM_SNI, sni);
            p.setProperty(Settings.CUSTOM_PAYLOAD_KEY, payload);
            p.setProperty(Settings.PROXY_USAR_DEFAULT_PAYLOAD, payload.isEmpty() ? "1" : "0");
            p.setProperty(Settings.PROXY_IP_KEY, proxyHost);
            p.setProperty(Settings.PROXY_PORTA_KEY,
                    proxyPort > 0 ? Integer.toString(proxyPort) : "");

            // Keep the user's own local port, DNS and UDP settings
            p.setProperty(Settings.PORTA_LOCAL_KEY,
                    prefAsString(prefs, Settings.PORTA_LOCAL_KEY, "1080"));
            p.setProperty(Settings.DNSFORWARD_KEY, settings.getVpnDnsForward() ? "1" : "0");
            String d1 = settings.getVpnDnsResolver1();
            if (d1 != null) p.setProperty(Settings.DNSRESOLVER_KEY1, d1);
            String d2 = settings.getVpnDnsResolver2();
            if (d2 != null) p.setProperty(Settings.DNSRESOLVER_KEY2, d2);
            p.setProperty(Settings.UDPFORWARD_KEY, settings.getVpnUdpForward() ? "1" : "0");
            String udp = settings.getVpnUdpResolver();
            if (udp != null) p.setProperty(Settings.UDPRESOLVER_KEY, udp);

            applyMethodProperties(p, tunnelType, host, port, user, pass, payload, sni);

            ByteArrayOutputStream xml = new ByteArrayOutputStream();
            p.storeToXML(xml, null);
            InputStream encoded = encodeInput(new ByteArrayInputStream(xml.toByteArray()));
            return convertInputAndSave(encoded, ctx);
        } catch (IOException e) {
            throw e;
        } catch (Throwable t) {
            throw new IOException("Could not apply server", t);
        }
    }

    /**
     * Fills the per-method properties so the method engines (Xray advanced
     * importer find real values instead of empty strings.
     *
     * Column mapping from the servers table:
     *   host/port          → method server + port
     *   sni                → SNI (or SS cipher when it looks like one)
     *                        ss://) or the WS path for the method
     */
    private static void applyMethodProperties(Properties p, int tunnelType, String host, int port,
            String user, String pass, String payload, String sni) {
        String credential = (pass != null && !pass.isEmpty()) ? pass : (user != null ? user : "");
        String shareLink = payload != null && payload.contains("://") ? payload.trim() : "";

        switch (tunnelType) {
            case Settings.bTUNNEL_TYPE_HYSTERIA2:
                // servers table: host/port = UDP server, password = UDP password,
                // sni = TLS SNI, payload = obfuscation password (optional)
                p.setProperty(Settings.HY2_SERVER_KEY, host);
                p.setProperty(Settings.HY2_PORT_KEY, Integer.toString(port));
                p.setProperty(Settings.HY2_PASSWORD_KEY, credential);
                p.setProperty(Settings.HY2_SNI_KEY, sni != null ? sni : "");
                p.setProperty(Settings.HY2_OBFS_KEY, payload != null && !payload.contains("://")
                        ? payload.trim() : "");
                p.setProperty(Settings.HY2_INSECURE_KEY, "0");
                p.setProperty(Settings.HY2_PIN_KEY, "");
                p.setProperty(Settings.HY2_RECV_KEY, "0");
                break;
            case Settings.bTUNNEL_TYPE_SSH_UDPGW:
                p.setProperty(Settings.UDPFORWARD_KEY, "1");
                p.setProperty(Settings.UDPRESOLVER_KEY,
                        payload != null && payload.matches("^[A-Za-z0-9._-]+:\\d{1,5}$")
                                ? payload.trim() : "127.0.0.1:7300");
                break;
            default:
                // SSH-family and Websocket SSL methods read the classic keys
                // (SERVIDOR / CUSTOM_SNI / CUSTOM_PAYLOAD) which applyServer
                // already fills in.
                break;
        }
    }

    private static boolean looksLikeCipher(String s) {
        if (s == null) return false;
        String v = s.toLowerCase(java.util.Locale.US).trim();
        return v.startsWith("aes-") || v.startsWith("chacha20") || v.startsWith("rc4")
                || v.startsWith("xchacha20") || v.startsWith("2022-");
    }

    /** Read a pref that may be stored as int or String (SecurePreferences). */
    private static String prefAsString(SharedPreferences prefs, String key, String def) {
        try {
            String s = prefs.getString(key, null);
            if (s != null)
                return s;
        } catch (Throwable ignore) {
        }
        try {
            int i = prefs.getInt(key, Integer.MIN_VALUE);
            if (i != Integer.MIN_VALUE)
                return Integer.toString(i);
        } catch (Throwable ignore) {
        }
        return def;
    }

    private static boolean prefAsBoolean(SharedPreferences prefs, String key, boolean def) {
        try {
            return prefs.getBoolean(key, def);
        } catch (Throwable t) {
            String v = prefAsString(prefs, key, null);
            if (v == null)
                return def;
            return "true".equalsIgnoreCase(v) || "1".equals(v);
        }
    }

    public static boolean convertInputAndSave(InputStream input, Context mContext)
            throws IOException {
        return convertInputAndSave(input, mContext, null);
    }

    public static boolean convertInputAndSave(InputStream input, Context mContext, String password)
            throws IOException {
        Properties mConfigFile = new Properties();

        Settings settings = new Settings(mContext);
        SharedPreferences.Editor prefsEdit = settings.getPrefsPrivate().edit();

        try {

            InputStream decodedInput = decodeInput(input, password);

            try {
                mConfigFile.loadFromXML(decodedInput);
            } catch (FileNotFoundException e) {
                throw new IOException("File Not Found");
            } catch (IOException e) {
                throw new Exception("Error Unknown", e);
            }

            // versão check - FIXED
            int fileVersion = 0;
            try {
                String v = mConfigFile.getProperty(SETTING_VERSION);
                if (v != null)
                    fileVersion = Integer.parseInt(v.trim());
            } catch (Exception e) {
                fileVersion = 0;
            }

            int appVersion = getBuildId(mContext);

            if (fileVersion != 0 && fileVersion < appVersion) {
                // OLD config inside NEW app - blocked
                throw new IOException("This config was created for OLDER version v" + fileVersion
                        + ". Your app is v" + appVersion + ". Please get a new config.");
            }

            // NEW config inside OLDER app is allowed (forward-compatible import).

            // validade check
            String msg = mConfigFile.getProperty(SETTING_AUTOR_MSG);
            boolean mIsProteger = "1".equals(mConfigFile.getProperty(SETTING_PROTEGER));
            long mValidade = 0;

            try {
                mValidade = Long.parseLong(mConfigFile.getProperty(SETTING_VALIDADE));
            } catch (Exception e) {
                throw new IOException(mContext.getString(R.string.alert_update_app));
            }

            if (!mIsProteger) {
                mValidade = 0;
            } else if (mValidade < 0) {
                throw new IOException(mContext.getString(R.string.error_settings_expired));
            } else if (mValidade > 0 && isValidadeExpirou(mValidade)) {
                throw new IOException(mContext.getString(R.string.error_settings_expired));
            }

            // Remember the author message + expiry so the UI can show a live
            // countdown (and a clear "expired" state) after the import.
            try {
                new Settings(mContext).getPrefsPrivate().edit()
                        .putString("config_author_msg", msg == null ? "" : msg)
                        .putString("config_expiry", String.valueOf(mValidade))
                        .commit();
            } catch (Throwable ignored) {
            }

            // ACE: V2Ray profiles travel in the same .acei container — handle
            // them before the SSH property set below (they don't touch it).
            String v2Type = mConfigFile.getProperty(Settings.TUNNELTYPE_KEY);
            if (TUNNEL_TYPE_V2RAY.equalsIgnoreCase(v2Type == null ? "" : v2Type.trim())) {
                return importV2RayProfile(mContext, mConfigFile, mIsProteger);
            }

            // bloqueia root
            boolean isBloquearRoot = false;
            String _blockRoot = mConfigFile.getProperty("bloquearRoot");
            if (_blockRoot != null) {
                isBloquearRoot = _blockRoot.equals("1") ? true : false;
                if (isBloquearRoot) {
                    if (isDeviceRooted(mContext)) {
                        throw new IOException(mContext.getString(R.string.error_root_detected));
                    }
                }
            }

            try {
                String mServidor = mConfigFile.getProperty(Settings.SERVIDOR_KEY);
                String mServidorPorta = mConfigFile.getProperty(Settings.SERVIDOR_PORTA_KEY);
                String mUsuario = mConfigFile.getProperty(Settings.USUARIO_KEY);
                String mSenha = mConfigFile.getProperty(Settings.SENHA_KEY);

                String portaLocalStr = mConfigFile.getProperty(Settings.PORTA_LOCAL_KEY);
                if (portaLocalStr == null || portaLocalStr.isEmpty())
                    portaLocalStr = "1080";
                int mPortaLocal = Integer.parseInt(portaLocalStr);

                int mTunnelType = Settings.bTUNNEL_TYPE_SSH_DIRECT;

                String chave = mConfigFile.getProperty(Settings.CHAVE_KEY);
                String nameserver = mConfigFile.getProperty(Settings.NAMESERVER_KEY);
                String dns = mConfigFile.getProperty(Settings.DNS_KEY);

                String _tunnelType = mConfigFile.getProperty(Settings.TUNNELTYPE_KEY);
                if (_tunnelType != null && !_tunnelType.isEmpty()) {
                    if (_tunnelType.equals(Settings.TUNNEL_TYPE_SSH_PROXY)) {
                        mTunnelType = Settings.bTUNNEL_TYPE_SSH_PROXY;
                    } else if (_tunnelType.equals(Settings.TUNNEL_TYPE_SSH_DIRECT)) {
                        mTunnelType = Settings.bTUNNEL_TYPE_SSH_DIRECT;
                    } else if (_tunnelType.equals(Settings.TUNNEL_TYPE_SSH_SSLTUNNEL)) {
                        mTunnelType = Settings.bTUNNEL_TYPE_SSH_SSLTUNNEL;
} else if ("sshSni".equalsIgnoreCase(_tunnelType)
                            || "sshSNI".equalsIgnoreCase(_tunnelType)) {
                        mTunnelType = Settings.bTUNNEL_TYPE_SSH_SNI;
                    } else {
                        try {
                            mTunnelType = Integer.parseInt(_tunnelType);
                        } catch (Exception ignore) {
                            mTunnelType = Settings.bTUNNEL_TYPE_SSH_DIRECT;
                        }
                    }
                }

                if (mTunnelType == Settings.bTUNNEL_TYPE_HYSTERIA2) {
                    String hs = mConfigFile.getProperty(Settings.HY2_SERVER_KEY);
                    if (hs == null || hs.trim().isEmpty()) {
                        throw new Exception();
                    }
                    String[] hyKeys = { Settings.HY2_SERVER_KEY, Settings.HY2_PORT_KEY,
                            Settings.HY2_PASSWORD_KEY, Settings.HY2_SNI_KEY,
                            Settings.HY2_OBFS_KEY, Settings.HY2_INSECURE_KEY,
                            Settings.HY2_PIN_KEY, Settings.HY2_RECV_KEY };
                    for (String k : hyKeys) {
                        String v = mConfigFile.getProperty(k);
                        prefsEdit.putString(k, v != null ? v : "");
                    }
                    // harmless placeholders so SSH-only code never sees null
                    if (mServidor == null) mServidor = hs;
                    if (mServidorPorta == null) mServidorPorta = "443";
                }

                // every remaining method is SSH-family: server is required
                if (mServidor == null) {
                    throw new Exception();
                }
                if (mServidor == null)
                    mServidor = "";
                if (mServidorPorta == null)
                    mServidorPorta = "";
                if (mUsuario == null)
                    mUsuario = "";
                if (mSenha == null)
                    mSenha = "";

                String _proxyIp = mConfigFile.getProperty(Settings.PROXY_IP_KEY);
                String _proxyPort = mConfigFile.getProperty(Settings.PROXY_PORTA_KEY);
                prefsEdit.putString(Settings.PROXY_IP_KEY, _proxyIp != null ? _proxyIp : "");
                prefsEdit.putString(Settings.PROXY_PORTA_KEY, _proxyPort != null ? _proxyPort : "");
                String ssl = mConfigFile.getProperty(Settings.CUSTOM_SNI);
                prefsEdit.putString(Settings.CUSTOM_SNI, ssl != null ? ssl : "");

                String defaultPayloadProp = mConfigFile
                        .getProperty(Settings.PROXY_USAR_DEFAULT_PAYLOAD);
                if (defaultPayloadProp == null)
                    defaultPayloadProp = "1";
                prefsEdit.putBoolean(Settings.PROXY_USAR_DEFAULT_PAYLOAD,
                        !defaultPayloadProp.equals("1") ? false : true);

                String _customPayload = mConfigFile.getProperty(Settings.CUSTOM_PAYLOAD_KEY);
                prefsEdit.putString(Settings.CUSTOM_PAYLOAD_KEY,
                        _customPayload != null ? _customPayload : "");

                if (mIsProteger) {
                    prefsEdit.putString(Settings.CONFIG_MENSAGEM_KEY, msg != null ? msg : "");

                    new Settings(mContext).setModoDebug(false);

                    String pedirLogin = mConfigFile.getProperty("file.pedirLogin");
                    if (pedirLogin != null)
                        prefsEdit.putBoolean(Settings.CONFIG_INPUT_PASSWORD_KEY,
                                pedirLogin.equals("1") ? true : false);
                    else
                        prefsEdit.putBoolean(Settings.CONFIG_INPUT_PASSWORD_KEY, false);
                } else {
                    prefsEdit.putString(Settings.CONFIG_MENSAGEM_KEY, "");
                    prefsEdit.putBoolean(Settings.CONFIG_INPUT_PASSWORD_KEY, false);
                }
                prefsEdit.putString(Settings.CHAVE_KEY, chave != null ? chave : "");
                prefsEdit.putString(Settings.NAMESERVER_KEY, nameserver != null ? nameserver : "");
                prefsEdit.putString(Settings.DNS_KEY, dns != null ? dns : "");
                prefsEdit.putString(Settings.SERVIDOR_KEY, mServidor);
                prefsEdit.putString(Settings.SERVIDOR_PORTA_KEY, mServidorPorta);
                prefsEdit.putString(Settings.USUARIO_KEY, mUsuario);
                prefsEdit.putString(Settings.SENHA_KEY, mSenha);
                prefsEdit.putString(Settings.PORTA_LOCAL_KEY, Integer.toString(mPortaLocal));

                prefsEdit.putInt(Settings.TUNNELTYPE_KEY, mTunnelType);
                prefsEdit.putBoolean(Settings.CONFIG_PROTEGER_KEY, mIsProteger);
                prefsEdit.putLong(Settings.CONFIG_VALIDADE_KEY, mValidade);
                prefsEdit.putBoolean(Settings.BLOQUEAR_ROOT_KEY, isBloquearRoot);

                String _isDnsForward = mConfigFile.getProperty(Settings.DNSFORWARD_KEY);
                boolean isDnsForward = _isDnsForward != null && _isDnsForward.equals("0") ? false
                        : true;
                String dnsResolver1 = mConfigFile.getProperty(Settings.DNSRESOLVER_KEY1);
                String dnsResolver2 = mConfigFile.getProperty(Settings.DNSRESOLVER_KEY2);
                settings.setVpnDnsForward(isDnsForward);
                settings.setVpnDnsResolver1(dnsResolver1);
                settings.setVpnDnsResolver2(dnsResolver2);

                String _isUdpForward = mConfigFile.getProperty(Settings.UDPFORWARD_KEY);
                boolean isUdpForward = _isUdpForward != null && _isUdpForward.equals("1") ? true
                        : false;
                String udpResolver = mConfigFile.getProperty(Settings.UDPRESOLVER_KEY);
                settings.setVpnUdpForward(isUdpForward);
                settings.setVpnUdpResolver(udpResolver);

            } catch (Exception e) {
                if (settings.getModoDebug()) {
                    SkStatus.logException("Error Settings", e);
                }
                throw new IOException(mContext.getString(R.string.error_file_settings_invalid));
            }

            return prefsEdit.commit();

        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(mContext.getString(R.string.error_file_invalid), e);
        } catch (Throwable e) {
            throw new IOException(mContext.getString(R.string.error_file_invalid));
        }
    }

    private static void putStr(SharedPreferences.Editor e, String key, String v) {
        e.putString(key, v != null ? v : "");
    }

    private static void putIntOrDefault(SharedPreferences.Editor e, String key, String v, int def) {
        if (v == null || v.isEmpty()) {
            e.putInt(key, def);
            return;
        }
        try {
            e.putInt(key, Integer.parseInt(v.trim()));
        } catch (Exception ex) {
            e.putInt(key, def);
        }
    }

    private static void putBool(SharedPreferences.Editor e, String key, String v, boolean def) {
        if (v == null) {
            e.putBoolean(key, def);
            return;
        }
        e.putBoolean(key, "1".equals(v) || "true".equalsIgnoreCase(v));
    }

    public static void convertDataToFile(OutputStream fileOut, Context mContext,
            boolean mIsProteger, boolean mPedirSenha, boolean isBloquearRoot, String mMensagem,
            long mValidade) throws IOException {
        convertDataToFile(fileOut, mContext, mIsProteger, mPedirSenha, isBloquearRoot, mMensagem,
                mValidade, null);
    }

    public static void convertDataToFile(OutputStream fileOut, Context mContext,
            boolean mIsProteger, boolean mPedirSenha, boolean isBloquearRoot, String mMensagem,
            long mValidade, String password) throws IOException {

        Properties mConfigFile = new Properties();
        ByteArrayOutputStream tempOut = new ByteArrayOutputStream();

        Settings settings = new Settings(mContext);
        SharedPreferences prefs = settings.getPrefsPrivate();

        try {
            int targerId = getBuildId(mContext);

            mConfigFile.setProperty(SETTING_VERSION, Integer.toString(targerId));

            mConfigFile.setProperty(SETTING_AUTOR_MSG, mMensagem != null ? mMensagem : "");
            mConfigFile.setProperty(SETTING_PROTEGER, mIsProteger ? "1" : "0");
            mConfigFile.setProperty("bloquearRoot", isBloquearRoot ? "1" : "0");

            mConfigFile.setProperty(SETTING_VALIDADE, Long.toString(mValidade));
            mConfigFile.setProperty("file.pedirLogin", mPedirSenha ? "1" : "0");

            int tunnelType = prefs.getInt(Settings.TUNNELTYPE_KEY,
                    Settings.bTUNNEL_TYPE_SSH_DIRECT);
            String server = prefs.getString(Settings.SERVIDOR_KEY, "");
            String server_port = prefs.getString(Settings.SERVIDOR_PORTA_KEY, "");

            if (tunnelType == Settings.bTUNNEL_TYPE_HYSTERIA2) {
                String hs = prefs.getString(Settings.HY2_SERVER_KEY, "");
                String hp = prefs.getString(Settings.HY2_PORT_KEY, "443");
                if (hs.isEmpty()) {
                    throw new IOException("Hysteria 2 server is empty");
                }
                server = hs;
                server_port = hp.split("[-,]")[0];
                String[] hyKeys = { Settings.HY2_SERVER_KEY, Settings.HY2_PORT_KEY,
                        Settings.HY2_PASSWORD_KEY, Settings.HY2_SNI_KEY,
                        Settings.HY2_OBFS_KEY, Settings.HY2_INSECURE_KEY,
                        Settings.HY2_PIN_KEY, Settings.HY2_RECV_KEY };
                for (String k : hyKeys) {
                    mConfigFile.setProperty(k, prefs.getString(k, ""));
                }
            }

            // Protected export: classic SSH still needs server/port;
            if (mIsProteger && (server.isEmpty() || server_port.isEmpty())) {
                throw new Exception();
            }

            mConfigFile.setProperty(Settings.SERVIDOR_KEY, server != null ? server : "");
            mConfigFile.setProperty(Settings.SERVIDOR_PORTA_KEY,
                    server_port != null ? server_port : "");
            mConfigFile.setProperty(Settings.USUARIO_KEY,
                    prefs.getString(Settings.USUARIO_KEY, ""));
            mConfigFile.setProperty(Settings.SENHA_KEY, prefs.getString(Settings.SENHA_KEY, ""));
            mConfigFile.setProperty(Settings.PORTA_LOCAL_KEY,
                    prefAsString(prefs, Settings.PORTA_LOCAL_KEY, "1080"));

            mConfigFile.setProperty(Settings.TUNNELTYPE_KEY, Integer.toString(tunnelType));

            mConfigFile.setProperty(Settings.DNSFORWARD_KEY,
                    settings.getVpnDnsForward() ? "1" : "0");
            mConfigFile.setProperty(Settings.DNSRESOLVER_KEY1, settings.getVpnDnsResolver1());
            mConfigFile.setProperty(Settings.DNSRESOLVER_KEY2, settings.getVpnDnsResolver2());

            mConfigFile.setProperty(Settings.UDPFORWARD_KEY,
                    settings.getVpnUdpForward() ? "1" : "0");
            mConfigFile.setProperty(Settings.UDPRESOLVER_KEY, settings.getVpnUdpResolver());

            mConfigFile.setProperty(Settings.PROXY_IP_KEY,
                    prefs.getString(Settings.PROXY_IP_KEY, ""));
            mConfigFile.setProperty(Settings.PROXY_PORTA_KEY,
                    prefs.getString(Settings.PROXY_PORTA_KEY, ""));

            String isDefaultPayload = prefs.getBoolean(Settings.PROXY_USAR_DEFAULT_PAYLOAD, true)
                    ? "1"
                    : "0";
            String customPayload = prefs.getString(Settings.CUSTOM_PAYLOAD_KEY, "");
            String sslSni = prefs.getString(Settings.CUSTOM_SNI, "");
            String chave = prefs.getString(Settings.CHAVE_KEY, "");
            String nameserver = prefs.getString(Settings.NAMESERVER_KEY, "");
            String dns = prefs.getString(Settings.DNS_KEY, "");

            // Payload required only for SSH methods that use custom payload when protected
            if (mIsProteger && isDefaultPayload.equals("0") && customPayload.isEmpty()) {
                throw new IOException();
            }
            if (tunnelType == Settings.bTUNNEL_TYPE_SLOWDNS) {
                if (mIsProteger && (chave.isEmpty() || nameserver.isEmpty() || dns.isEmpty())) {
                    throw new IOException();
                }
            }
            mConfigFile.setProperty(Settings.PROXY_USAR_DEFAULT_PAYLOAD, isDefaultPayload);
            mConfigFile.setProperty(Settings.CUSTOM_PAYLOAD_KEY,
                    customPayload != null ? customPayload : "");
            mConfigFile.setProperty(Settings.CUSTOM_SNI, sslSni != null ? sslSni : "");
            mConfigFile.setProperty(Settings.CHAVE_KEY, chave != null ? chave : "");
            mConfigFile.setProperty(Settings.NAMESERVER_KEY, nameserver != null ? nameserver : "");
            mConfigFile.setProperty(Settings.DNS_KEY, dns != null ? dns : "");

        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(mContext.getString(R.string.error_file_settings_invalid));
        }

        try {
            mConfigFile.storeToXML(tempOut, "Arquivo de Configuração");
        } catch (FileNotFoundException e) {
            throw new IOException("File Not Found");
        } catch (IOException e) {
            throw new IOException("Error Unknown", e);
        }

        try {
            // Locking a config does NOT require a password. An empty password
            // means "locked, but anyone can import it"; only a real password
            // (8+ chars) encrypts the file.
            if (password != null && password.trim().length() == 0) {
                password = null;
            }
            if (mIsProteger && password != null && password.length() < 8) {
                throw new IOException("A config password must be at least 8 characters");
            }
            InputStream input_encoded = encodeInput(new ByteArrayInputStream(tempOut.toByteArray()),
                    mIsProteger ? password : null);

            FileUtils.copiarArquivo(input_encoded, fileOut);
        } catch (IOException e) {
            throw e;
        } catch (Throwable e) {
            throw new IOException(mContext.getString(R.string.error_save_settings));
        }
    }

    /**
     * Criptografia
     */

    private static Cryptor mCrypto;
    static {
        mCrypto = Cryptor.initWithSecurityConfig(
                new SecurityConfig.Builder(new String(new byte[] { 69, 100, 1, })).build());
    }

    private static InputStream encodeInput(InputStream in) throws Throwable {
        return encodeInput(in, null);
    }

    private static InputStream encodeInput(InputStream in, String password) throws Throwable {
        byte[] plain = getBytesArrayInputStream(in).toByteArray();
        if (password != null) {
            byte[] salt = new byte[16];
            byte[] nonce = new byte[12];
            SecureRandom random = new SecureRandom();
            random.nextBytes(salt);
            random.nextBytes(nonce);
            byte[] encrypted = passwordEncrypt(plain, password, salt, nonce);
            String payload = PASSWORD_FORMAT + new String(
                    Base64.encode(concat(salt, nonce, encrypted), Base64.NO_WRAP), "US-ASCII");
            return new ByteArrayInputStream(payload.getBytes(Charset.forName("UTF-8")));
        }
        String strBase64 = mCrypto.encryptToBase64(plain);
        return new ByteArrayInputStream(strBase64.getBytes());
    }

    private static InputStream decodeInput(InputStream in) throws Throwable {
        return decodeInput(in, null);
    }

    private static InputStream decodeInput(InputStream in, String password) throws Throwable {
        byte[] byteDecript;

        ByteArrayOutputStream byteArrayOut = getBytesArrayInputStream(in);
        String encoded = byteArrayOut.toString("UTF-8");
        if (encoded.startsWith(PASSWORD_FORMAT)) {
            if (password == null || password.length() == 0) {
                throw new IOException("Configuration password required");
            }
            try {
                byte[] packed = Base64.decode(encoded.substring(PASSWORD_FORMAT.length()).trim(),
                        Base64.DEFAULT);
                if (packed.length < 16 + 12 + 16)
                    throw new IOException("Invalid protected configuration");
                byte[] salt = new byte[16];
                byte[] nonce = new byte[12];
                System.arraycopy(packed, 0, salt, 0, salt.length);
                System.arraycopy(packed, salt.length, nonce, 0, nonce.length);
                byte[] ciphertext = new byte[packed.length - salt.length - nonce.length];
                System.arraycopy(packed, salt.length + nonce.length, ciphertext, 0,
                        ciphertext.length);
                byteDecript = passwordDecrypt(ciphertext, password, salt, nonce);
            } catch (IOException e) {
                throw e;
            } catch (Exception e) {
                throw new IOException("Incorrect configuration password");
            }
            return new ByteArrayInputStream(byteDecript);
        }

        try {
            byteDecript = mCrypto.decryptFromBase64(byteArrayOut.toString());
        } catch (IllegalArgumentException e) {
            // decodifica confg antigas
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Cripto.decrypt(KEY_PASSWORD, new ByteArrayInputStream(byteArrayOut.toByteArray()), out);
            byteDecript = out.toByteArray();
        }

        return new ByteArrayInputStream(byteDecript);
    }

    public static boolean isPasswordProtected(byte[] data) {
        if (data == null)
            return false;
        return new String(data, Charset.forName("UTF-8")).startsWith(PASSWORD_FORMAT);
    }

    private static byte[] passwordKey(String password, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, 256);
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec)
                .getEncoded();
    }

    private static byte[] passwordEncrypt(byte[] plain, String password, byte[] salt, byte[] nonce)
            throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(passwordKey(password, salt), "AES"),
                new GCMParameterSpec(128, nonce));
        return cipher.doFinal(plain);
    }

    private static byte[] passwordDecrypt(byte[] encrypted, String password, byte[] salt,
            byte[] nonce) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(passwordKey(password, salt), "AES"),
                new GCMParameterSpec(128, nonce));
        return cipher.doFinal(encrypted);
    }

    private static byte[] concat(byte[]... values) {
        int size = 0;
        for (byte[] value : values)
            size += value.length;
        byte[] result = new byte[size];
        int offset = 0;
        for (byte[] value : values) {
            System.arraycopy(value, 0, result, offset, value.length);
            offset += value.length;
        }
        return result;
    }

    public static ByteArrayOutputStream getBytesArrayInputStream(InputStream is)
            throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        int nRead;
        byte[] data = new byte[1024];
        while ((nRead = is.read(data, 0, data.length)) != -1) {
            buffer.write(data, 0, nRead);
        }

        buffer.flush();

        return buffer;
    }

    /**
     * Utils
     */

    public static boolean isValidadeExpirou(long validadeDateMillis) {
        if (validadeDateMillis == 0) {
            return false;
        }

        long date_atual = Calendar.getInstance().getTime().getTime();

        if (date_atual >= validadeDateMillis) {
            return true;
        }

        return false;
    }

    public static int getBuildId(Context context) throws IOException {
        try {
            PackageInfo pinfo = context.getPackageManager().getPackageInfo(context.getPackageName(),
                    0);
            return pinfo.versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            throw new IOException("Build ID not found");
        }
    }

    public static boolean isDeviceRooted(Context context) {
        RootBeer rootBeer = new RootBeer(context);

        boolean simpleTests = rootBeer.detectRootManagementApps()
                || rootBeer.detectPotentiallyDangerousApps() || rootBeer.checkForBinary("su")
                || rootBeer.checkForDangerousProps() || rootBeer.checkForRWPaths()
                || rootBeer.detectTestKeys() || rootBeer.checkSuExists()
                || rootBeer.checkForRootNative() || rootBeer.checkForMagiskBinary();

        return simpleTests;
    }

}
