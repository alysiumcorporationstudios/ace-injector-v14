package com.nusantara.mdevz.config;

public interface SettingsConstants {
  // Geral
  public static final String AUTO_CLEAR_LOGS_KEY = "autoClearLogs", HIDE_LOG_KEY = "hideLog",
      MODO_DEBUG_KEY = "modeDebug", MODO_NOTURNO_KEY = "modeNight", BLOQUEAR_ROOT_KEY = "blockRoot",
      IDIOMA_KEY = "idioma", TETHERING_SUBNET = "tetherSubnet",
      DISABLE_DELAY_KEY = "disableDelaySSH", MAXIMO_THREADS_KEY = "numberMaxThreadSocks",
      FILTER_APPS = "filterApps", FILTER_BYPASS_MODE = "filterBypassMode",
      FILTER_APPS_LIST = "filterAppsList", PROXY_IP_KEY = "proxyRemoto",
      PROXY_PORTA_KEY = "proxyRemotoPorta", CUSTOM_PAYLOAD_KEY = "proxyPayload",
      PROXY_USAR_DEFAULT_PAYLOAD = "usarDefaultPayload",
      PROXY_USAR_AUTENTICACAO_KEY = "usarProxyAutenticacao";
  public static final String CONFIG_PROTEGER_KEY = "protegerConfig",
      CONFIG_MENSAGEM_KEY = "mensagemConfig", CONFIG_VALIDADE_KEY = "validadeConfig",
      CONFIG_MENSAGEM_EXPORTAR_KEY = "mensagemConfigExport",
      CONFIG_INPUT_PASSWORD_KEY = "inputPassword";
  // Vpn
  public static final String DNSTYPE_KEY = "DNSType", DNSFORWARD_KEY = "dnsForward",
      DNSRESOLVER_KEY1 = "dnsResolver1", DNSRESOLVER_KEY2 = "dnsResolver2",
      UDPFORWARD_KEY = "udpForward", BYPASS_KEY = "bypassKey", UDPRESOLVER_KEY = "udpResolver";
  public static final String DNS_YANDEX_KEY = "DNS (Yandex DNS)", DNS_OPEN_KEY = "DNS (Open DNS)",
      DNS_DEFAULT_KEY = "DNS (Default DNS)", DNS_GOOGLE_KEY = "DNS (Google DNS)",
      DNS_CUSTOM_KEY = "DNS (Custom DNS)";
  // SSH
  public static final String SERVIDOR_KEY = "sshServer", SERVIDOR_PORTA_KEY = "sshPort",
      USUARIO_KEY = "sshUser", SENHA_KEY = "sshPass", KEYPATH_KEY = "keyPath",
      PORTA_LOCAL_KEY = "sshPortaLocal", CHAVE_KEY = "chaveKey", NAMESERVER_KEY = "serverNameKey",
      DNS_KEY = "dnsKey", SSH_COMPRESSION = "data_compression", AUTO_PINGER = "auto_ping",
      PINGER_KEY = "pingerSSH";
  public static final String PAYLOAD_DEFAULT = "CONNECT [host_port] [protocol][crlf][crlf]",
      CUSTOM_SNI = "customSNI", SSLTLS_DEFAULT = "com.google.com";
  // Tunnel Type
  public static final String TUNNELTYPE_KEY = "tunnelType", TUNNEL_TYPE_SSH_DIRECT = "sshDirect",
      TUNNEL_TYPE_SSH_PROXY = "sshProxy", TUNNEL_TYPE_SSH_SSLTUNNEL = "sshSslTunnel";;
  public static final int bTUNNEL_TYPE_SSH_DIRECT = 1, bTUNNEL_TYPE_SSH_PROXY = 2,
      bTUNNEL_TYPE_SSH_SSLTUNNEL = 3, bTUNNEL_TYPE_PAY_SSL = 4, bTUNNEL_TYPE_SLOWDNS = 5,
      bTUNNEL_TYPE_SSL_RP = 6,
      bTUNNEL_TYPE_SSH_SNI = 11,
      bTUNNEL_TYPE_V2RAY = 12,
      bTUNNEL_TYPE_HYSTERIA2 = 13,
      bTUNNEL_TYPE_SSH_UDPGW = 14;
  // Hysteria 2 (UDP/QUIC) method fields, stored in the same SecureData store.
  public static final String HY2_SERVER_KEY = "hy2Server", HY2_PORT_KEY = "hy2Port",
      HY2_PASSWORD_KEY = "hy2Password", HY2_SNI_KEY = "hy2Sni", HY2_OBFS_KEY = "hy2Obfs",
      HY2_INSECURE_KEY = "hy2Insecure", HY2_PIN_KEY = "hy2Pin", HY2_RECV_KEY = "hy2RecvMb";
  // NEW: per-method SharedPreferences keys (stored in the same SecureData store).
  // String values are stored as plain Strings, integers as Strings so the
  // existing SecurePreferences JSON encoding keeps working.
  // NEW: Advanced Connection Tweaks
  public static final String OBFUSCATION_ENABLED = "obfuscationEnabled",
      NATIVE_TLS_ENABLED = "nativeTlsEnabled", SLOW_NETWORK_MODE = "slowNetworkMode";
  // Global Speed Boost (Turbo Mode) & MUX override
  public static final String SPEED_BOOST_KEY = "speed_boost_enabled",
      GLOBAL_MUX_MODE_KEY = "global_mux_mode",
      SSH_SEND_BUFFER_KB = "buffer_send_kb",
      SSH_RECV_BUFFER_KB = "buffer_recv_kb";
  public static final String MUX_MODE_DEFAULT = "default",
      MUX_MODE_OFF = "off",
      MUX_MODE_ON = "on";
  public static final int SPEED_BOOST_MTU = 1380,
      SPEED_BOOST_SEND_BUFFER_KB = 64,
      SPEED_BOOST_RECV_BUFFER_KB = 128;
}
