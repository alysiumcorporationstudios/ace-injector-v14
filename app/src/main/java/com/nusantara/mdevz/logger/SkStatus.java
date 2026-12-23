package com.nusantara.mdevz.logger;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import com.nusantara.mdevz.config.Settings;
import com.nusantara.injector.adapter.LogsAdapter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.LinkedList;
import java.util.Locale;
import java.util.Vector;
import java.util.regex.Pattern;
import vpn.aceinjector.pro.by.toxicdeemodder.R;

public class SkStatus
{
	private static final LinkedList<LogItem> logbuffer;
	
	private static Vector<LogListener> logListener;
    private static Vector<StateListener> stateListener;
	
	private static ConnectionStatus mLastLevel = ConnectionStatus.LEVEL_NOTCONNECTED;
	
	private static String mLaststatemsg = "";
    private static String mLaststate = "NOPROCESS";
    private static int mLastStateresid = R.string.state_noprocess;
    private static Intent mLastIntent = null;
private static volatile Context appContext;
	
	
	static final int MAXLOGENTRIES = 1000;

    private static final String PROTECTED_LOG = "[protected configuration details hidden]";

    /*
     * Keep redaction in the logger itself rather than relying on individual
     * tunnel implementations to remember it.  This covers classic SSH,
     * SlowDNS and SSL/RP alike.
     */
    private static final Pattern URI_PATTERN = Pattern.compile(
            "(?i)\\b(ss|socks5?)://[^\\s<]+");
    private static final Pattern KEY_VALUE_PATTERN = Pattern.compile(
            "(?i)(\\b(?:password|passwd|pass|secret|token|authorization|"
                    + "proxy-authorization|uuid|username|user|payload|"
                    + "ws[- ]?path|sni|server(?:\\s+(?:ip|host))?|host|"
                    + "dest(?:ination)?|proxy)\\s*[:=]\\s*)([^\\s,;<]+)");
    private static final Pattern HTTP_REQUEST_PATTERN = Pattern.compile(
            "(?i)(\\b(?:connect|get|post|put|patch)\\s+)([^\\s<]+)");
    private static final Pattern ARROW_HOST_PATTERN = Pattern.compile(
            "(?i)(→\\s*)([^\\s<]+)");
    private static final Pattern UUID_PATTERN = Pattern.compile(
            "(?i)\\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\b");
    private static final Pattern IPV4_PATTERN = Pattern.compile(
            "(?<![a-z0-9_])(?:\\d{1,3}\\.){3}\\d{1,3}(?::\\d+)?(?![a-z0-9_])",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DOMAIN_PATTERN = Pattern.compile(
            "(?i)(?<![a-z0-9_])(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)"
                    + "+[a-z]{2,}(?::\\d+)?(?![a-z0-9_])");

    public static void init(Context context) {
        if (context != null) {
            appContext = context.getApplicationContext();
        }
    }

    public static boolean isConfigProtected() {
        Context context = appContext;
        if (context == null) {
            return false;
        }
        try {
            return new Settings(context).getPrefsPrivate()
                    .getBoolean(Settings.CONFIG_PROTEGER_KEY, false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Redacts connection identifiers and credentials. This method deliberately
     * does not decide whether redaction is needed; callers can use it for
     * already-captured log entries when a config becomes locked later.
     */
    public static String redactSensitive(String message) {
        if (message == null || message.isEmpty()) {
            return message == null ? "" : message;
        }
        // Never touch a stack trace: redaction exists to hide server details, and
        // running it over a crash report turned every class name into ********,
        // which is exactly why crash logs were unreadable.
        if (message.contains("\n\tat ") || message.contains("Caused by:")
                || message.contains("Exception") || message.contains("APPLICATION ERROR")) {
            return message;
        }

        String out = URI_PATTERN.matcher(message).replaceAll("$1://********");
        out = KEY_VALUE_PATTERN.matcher(out).replaceAll("$1********");
        out = HTTP_REQUEST_PATTERN.matcher(out).replaceAll("$1********");
        out = ARROW_HOST_PATTERN.matcher(out).replaceAll("$1********");
        out = UUID_PATTERN.matcher(out).replaceAll("********");
        out = IPV4_PATTERN.matcher(out).replaceAll("********");
        return DOMAIN_PATTERN.matcher(out).replaceAll("********");
    }

    /** Settings > Privacy & Logs switch. Defaults to on. */
    public static boolean isRedactionEnabled() {
        Context context = appContext;
        if (context == null) {
            return true;
        }
        try {
            return androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
                    .getBoolean("redact_logs", true);
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static String getSafeLogText(Context context, LogItem item) {
        if (item == null) {
            return "";
        }
        String text;
        try {
            text = item.getString(context);
        } catch (Throwable ignored) {
            text = PROTECTED_LOG;
        }
        return (isConfigProtected() && isRedactionEnabled()) ? redactSensitive(text) : text;
    }

    public static void removeLogListener(LogsAdapter mAdapter) {
        removeLogListener((LogListener) mAdapter);
    }

    public static boolean isTunnelActive() {
        return mLastLevel != ConnectionStatus.LEVEL_AUTH_FAILED && !(mLastLevel == ConnectionStatus.LEVEL_NOTCONNECTED);
    }
	
	public static String getLastState() {
		return mLaststate;
	}
	
	public static String getLastCleanLogMessage(Context c) {
        String message = mLaststatemsg;
        switch (mLastLevel) {
            case LEVEL_CONNECTED:
                String[] parts = mLaststatemsg.split(",");
                /*
				 (a) the integer unix date/time,
				 (b) the state name,
				 0 (c) optional descriptive string (used mostly on RECONNECTING
				 and EXITING to show the reason for the disconnect),

				 1 (d) optional TUN/TAP local IPv4 address
				 2 (e) optional address of remote server,
				 3 (f) optional port of remote server,
				 4 (g) optional local address,
				 5 (h) optional local port, and
				 6 (i) optional TUN/TAP local IPv6 address.
				 */
                // Return only the assigned IP addresses in the UI
                if (parts.length >= 7)
                    message = String.format(Locale.US, "%s %s", parts[1], parts[6]);
                break;
        }

        while (message.endsWith(","))
            message = message.substring(0, message.length() - 1);

        String status = mLaststate;
        if (status.equals("NOPROCESS"))
            return isConfigProtected() ? redactSensitive(message) : message;

        if (mLastStateresid == R.string.state_waitconnectretry) {
            String waiting = c.getString(R.string.state_waitconnectretry, mLaststatemsg);
            return isConfigProtected() ? redactSensitive(waiting) : waiting;
        }

        String prefix = c.getString(mLastStateresid);
        if (mLastStateresid == R.string.unknown_state)
            message = status + message;
        if (message.length() > 0)
            prefix += ": ";

        String result = prefix + message;
        return isConfigProtected() ? redactSensitive(result) : result;

    }
	
	
	public static enum LogLevel {
		
        INFO(2),
        ERROR(-2),
        WARNING(1),
        VERBOSE(3),
        DEBUG(4);

        protected int mValue;

        LogLevel(int value) {
            mValue = value;
        }

        public int getInt() {
            return mValue;
        }

        public static LogLevel getEnumByValue(int value) {
            switch (value) {
                case 2:
                    return INFO;
                case -2:
                    return ERROR;
                case 1:
                    return WARNING;
                case 3:
                    return VERBOSE;
                case 4:
                    return DEBUG;

                default:
                    return null;
            }
        }
    }
	
	// keytool -printcert -jarfile de.blinkt.openvpn_85.apk
	// tudo ok, certificado da Playstore
	static final byte[] oficialkey = {93, -72, 88, 103, -128, 115, -1, -47, 120, 113, 98, -56, 12, -56, 52, -62, 95, -2, -114, 95};
    // já atualizado, slipk certificado
	static final byte[] oficialdebugkey = {-41, 73, 58, 102, -81, -27, -120, 45, -56, -3, 53, -49, 119, -97, -20, -80, 65, 68, -72, -22};
	
	static {
        logbuffer = new LinkedList<>();
        logListener = new Vector<>();
        stateListener = new Vector<>();
		
		logInformation();
    }
	

    public synchronized static void clearLog() {
        logbuffer.clear();
		logInformation();
		//logInfo("Logs Cleared");
		for (LogListener li : logListener) {
			li.onClear();
		}
    }
	
	public synchronized static LogItem[] getlogbuffer() {

        // The stoned way of java to return an array from a vector
        // brought to you by eclipse auto complete
        return logbuffer.toArray(new LogItem[logbuffer.size()]);
    }
	
	private static void logInformation() {
		logInfo(R.string.mobile_info, Build.MODEL, Build.BOARD, Build.BRAND, Build.VERSION.SDK_INT,
        	Build.VERSION.RELEASE);
		logInfo(R.string.app_mobile_info, "", "");
	}

	
	/**
	* Listeners
	*/
	public synchronized static String CopyLogs() {
        StringBuilder output = new StringBuilder();
        for (LogItem item : logbuffer) {
            output.append(getSafeLogText(appContext, item)).append('\n');
        }
        return output.toString();
    }
	
	public interface LogListener {
        void newLog(LogItem logItem);
		void onClear();
    }

    public interface StateListener {
        void updateState(String state, String logMessage, int localizedResId, ConnectionStatus level, Intent intent);
    }
	
    public synchronized static void addLogListener(LogListener ll) {
        if (!logListener.contains(ll)) {
			logListener.add(ll);
		}
    }

    public synchronized static void removeLogListener(LogListener ll) {
        if (logListener.contains(ll)) {
			logListener.remove(ll);
		}
    }

    public synchronized static void addStateListener(StateListener sl) {
        if (!stateListener.contains(sl)) {
            stateListener.add(sl);
            if (mLaststate != null)
                sl.updateState(mLaststate, mLaststatemsg, mLastStateresid, mLastLevel, mLastIntent);
        }
    }
	
	public synchronized static void removeStateListener(StateListener sl) {
        if (stateListener.contains(sl)) {
			stateListener.remove(sl);
		}
    }

	
	/**
	* State
	*/
	
	public static final String
		SSH_CONECTANDO = "CONECTANDO",
		SSH_AGUARDANDO_REDE = "AGUARDANDO",
		SSH_AUTENTICANDO = "AUTENTICANDO",
		SSH_CONECTADO = "CONECTADO",
		SSH_DESCONECTADO = "DESCONECTADO",
		SSH_RECONECTANDO = "RECONECTANDO",
		SSH_INICIANDO = "INICIANDO",
		SSH_PARANDO = "PARANDO";
	
	public static int getLocalizedState(String state) {
        switch (state) {
			case SSH_CONECTANDO:
                return R.string.state_connecting;
            case SSH_AGUARDANDO_REDE:
                return R.string.state_nonetwork;
            case SSH_AUTENTICANDO:
                return R.string.state_auth;
            case "GET_CONFIG":
                return R.string.state_get_config;
            case "ASSIGN_IP":
                return R.string.state_assign_ip;
            case "ADD_ROUTES":
                return R.string.state_add_routes;
            case SSH_CONECTADO:
                return R.string.state_connected;
            case SSH_DESCONECTADO:
                return R.string.state_disconnected;
            case SSH_RECONECTANDO:
                return R.string.state_reconnecting;
			case SSH_INICIANDO:
				return R.string.state_starting;
            case SSH_PARANDO:
                return R.string.state_stopping;
            case "RESOLVE":
                return R.string.state_resolve;
            case "TCP_CONNECT":
                return R.string.state_tcp_connect;
            case "AUTH_PENDING":
                return R.string.state_auth_pending;
            default:
                return R.string.unknown_state;
        }

    }

	private static ConnectionStatus getLevel(String state) {
        String[] noreplyet = {SSH_INICIANDO, SSH_CONECTANDO, SSH_AGUARDANDO_REDE, SSH_RECONECTANDO, "RESOLVE", "TCP_CONNECT"};
        String[] reply = {SSH_AUTENTICANDO, "GET_CONFIG", "ASSIGN_IP", "ADD_ROUTES", "AUTH_PENDING"};
        String[] connected = {SSH_CONECTADO};
        String[] notconnected = {SSH_DESCONECTADO};

        for (String x : noreplyet)
            if (state.equals(x))
                return ConnectionStatus.LEVEL_CONNECTING_NO_SERVER_REPLY_YET;

        for (String x : reply)
            if (state.equals(x))
                return ConnectionStatus.LEVEL_CONNECTING_SERVER_REPLIED;

        for (String x : connected)
            if (state.equals(x))
                return ConnectionStatus.LEVEL_CONNECTED;

        for (String x : notconnected)
            if (state.equals(x))
                return ConnectionStatus.LEVEL_NOTCONNECTED;

        return ConnectionStatus.UNKNOWN_LEVEL;
    }
	
    public static void updateStateString(String state, String msg) {
        int rid = getLocalizedState(state);
        ConnectionStatus level = getLevel(state);
        updateStateString(state, msg, rid, level);
    }

    public synchronized static void updateStateString(String state, String msg, int resid, ConnectionStatus level)
    {
        updateStateString(state, msg, resid, level, null);
    }

    public synchronized static void updateStateString(String state, String msg, int resid, ConnectionStatus level, Intent intent) {
        // Workound for OpenVPN doing AUTH and wait and being connected
        // Simply ignore these state
        if (mLastLevel == ConnectionStatus.LEVEL_CONNECTED &&
				(state.equals(SSH_AUTENTICANDO))) {
            newLogItem(new LogItem((LogLevel.DEBUG), String.format("Ignoring Status in CONNECTED state (%s->%s): %s", state, level.toString(), msg)));
            return;
        }

        mLaststate = state;
        mLaststatemsg = msg;
        mLastStateresid = resid;
        mLastLevel = level;
        mLastIntent = intent;


        for (StateListener sl : stateListener) {
            sl.updateState(state, msg, resid, level, intent);
        }
		
        //newLogItem(new LogItem((LogLevel.DEBUG), String.format("SocksHttp Novo Status (%s->%s): %s",state,level.toString(),msg)));
    }

    
	/**
	* NewLog
	*/
	
    static void newLogItem(LogItem logItem) {
        newLogItem(logItem, false);
    }

    synchronized static void newLogItem(LogItem logItem, boolean cachedLine) {
        if (logItem == null) {
            return;
        }

        // Redact before persisting while protected. The display/copy path also
        // redacts, so logs created before the config was locked are covered.
        if (isConfigProtected()) {
            String safeText = getSafeLogText(appContext, logItem);
            logItem = new LogItem(logItem.getLogLevel(), safeText);
        }

        if (cachedLine) {
            logbuffer.addFirst(logItem);
        } else {
            logbuffer.addLast(logItem);
        }

        if (logbuffer.size() > MAXLOGENTRIES + MAXLOGENTRIES / 2) {
            while (logbuffer.size() > MAXLOGENTRIES)
                logbuffer.removeFirst();
        }

        for (LogListener ll : logListener) {
            ll.newLog(logItem);
        }
    }

	
	/**
	* Logger static methods
	*/
	
	public static void logException(String context, Exception e) {
        logException(LogLevel.ERROR, context, e);
    }
	
	public static void logException(LogLevel ll, String context, Exception e) {
        StringWriter sw = new StringWriter();
        e.printStackTrace(new PrintWriter(sw));

		LogItem li;
		
		if (context != null)
			li = new LogItem(ll, String.format("%s: %s, %s", context, e.getMessage(), sw.toString()));
		else
			li = new LogItem(ll, String.format("Erro: %s, %s", e.getMessage(), sw.toString()));

        newLogItem(li);
    }

	public static void logException(Exception e) {
        logException(LogLevel.ERROR, null, e);
    }
	
	public static void logInfo(String message) {
        newLogItem(new LogItem(LogLevel.INFO, message));
    }

    public static void logDebug(String message) {
        newLogItem(new LogItem(LogLevel.DEBUG, message));
    }

    public static void logInfo(int resourceId, Object... args) {
        newLogItem(new LogItem(LogLevel.INFO, resourceId, args));
    }

    public static void logDebug(int resourceId, Object... args) {
        newLogItem(new LogItem(LogLevel.DEBUG, resourceId, args));
    }

    public static void logError(String msg) {
        newLogItem(new LogItem(LogLevel.ERROR, msg));
    }

    public static void logWarning(int resourceId, Object... args) {
        newLogItem(new LogItem(LogLevel.WARNING, resourceId, args));
    }

    public static void logWarning(String msg) {
        newLogItem(new LogItem(LogLevel.WARNING, msg));
    }

    public static void logError(int resourceId) {
        newLogItem(new LogItem(LogLevel.ERROR, resourceId));
    }

    public static void logError(int resourceId, Object... args) {
        newLogItem(new LogItem(LogLevel.ERROR, resourceId, args));
    }

}
