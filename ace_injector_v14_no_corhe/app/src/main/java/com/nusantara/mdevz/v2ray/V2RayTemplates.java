package com.nusantara.mdevz.v2ray;

/**
 * Built-in per-protocol Xray config templates for the V2Ray editor.
 *
 * The Trojan template is the exact user-supplied version, used verbatim —
 * except the inbound ports, which are stored as numeric defaults (10808 /
 * 10809) so the template is VALID JSON that the editor can parse and round-trip.
 * At connect time V2RayConfigBuilder.buildRuntime() ALWAYS overrides the socks
 * and http inbounds with freshly allocated free ports, so no port is ever
 * effectively hardcoded into a profile, and the "$SOCKS5_LISTEN_HOST" string
 * token is still substituted at runtime for configs that carry it.
 */
public final class V2RayTemplates {

    private V2RayTemplates() {}

    /** User-supplied Trojan template — verbatim, do not reformat. */
    public static final String TROJAN = "{\n" +
        "  \"inbounds\": [\n" +
        "    {\n" +
        "      \"listen\": \"$SOCKS5_LISTEN_HOST\",\n" +
        "      \"port\": 10808,\n" +
        "      \"protocol\": \"socks\",\n" +
        "      \"settings\": {\n" +
        "        \"auth\": \"noauth\",\n" +
        "        \"udp\": true,\n" +
        "        \"userLevel\": 8\n" +
        "      }\n" +
        "    },\n" +
        "    {\n" +
        "      \"listen\": \"$HTTP_LISTEN_HOST\",\n" +
        "      \"port\": 10809,\n" +
        "      \"protocol\": \"http\",\n" +
        "      \"settings\": {\n" +
        "        \"userLevel\": 8\n" +
        "      }\n" +
        "    }\n" +
        "  ],\n" +
        "  \"log\": {\n" +
        "    \"loglevel\": \"none\"\n" +
        "  },\n" +
        "  \"outbounds\": [\n" +
        "    {\n" +
        "      \"mux\": {\n" +
        "        \"concurrency\": 8,\n" +
        "        \"enabled\": false\n" +
        "      },\n" +
        "      \"protocol\": \"trojan\",\n" +
        "      \"settings\": {\n" +
        "        \"servers\": [\n" +
        "          {\n" +
        "            \"address\": \"localhost\",\n" +
        "            \"port\": 443,\n" +
        "            \"password\": \"UUID\",\n" +
        "            \"email\": \"user@example.com\",\n" +
        "            \"flow\": \"\",\n" +
        "            \"level\": 8,\n" +
        "            \"security\": \"chacha20-poly1305\"\n" +
        "          }\n" +
        "        ]\n" +
        "      },\n" +
        "      \"streamSettings\": {\n" +
        "        \"network\": \"ws\",\n" +
        "        \"security\": \"tls\",\n" +
        "        \"tlsSettings\": {\n" +
        "          \"allowInsecure\": false,\n" +
        "          \"serverName\": \"\"\n" +
        "        },\n" +
        "        \"wsSettings\": {\n" +
        "          \"headers\": {\n" +
        "            \"Host\": \"\"\n" +
        "          },\n" +
        "          \"path\": \"/trojan-ws\"\n" +
        "        }\n" +
        "      }\n" +
        "    }\n" +
        "  ],\n" +
        "  \"policy\": {\n" +
        "    \"levels\": {\n" +
        "      \"8\": {\n" +
        "        \"connIdle\": 300,\n" +
        "        \"downlinkOnly\": 1,\n" +
        "        \"handshake\": 4,\n" +
        "        \"uplinkOnly\": 1\n" +
        "      }\n" +
        "    },\n" +
        "    \"system\": {\n" +
        "      \"statsOutboundUplink\": false,\n" +
        "      \"statsOutboundDownlink\": false\n" +
        "    }\n" +
        "  },\n" +
        "  \"stats\": {}\n" +
        "}";

    /** VLESS — same shape and style as the Trojan template. */
    public static final String VLESS = "{\n" +
        "  \"inbounds\": [\n" +
        "    {\n" +
        "      \"listen\": \"$SOCKS5_LISTEN_HOST\",\n" +
        "      \"port\": 10808,\n" +
        "      \"protocol\": \"socks\",\n" +
        "      \"settings\": {\n" +
        "        \"auth\": \"noauth\",\n" +
        "        \"udp\": true,\n" +
        "        \"userLevel\": 8\n" +
        "      }\n" +
        "    },\n" +
        "    {\n" +
        "      \"listen\": \"$HTTP_LISTEN_HOST\",\n" +
        "      \"port\": 10809,\n" +
        "      \"protocol\": \"http\",\n" +
        "      \"settings\": {\n" +
        "        \"userLevel\": 8\n" +
        "      }\n" +
        "    }\n" +
        "  ],\n" +
        "  \"log\": {\n" +
        "    \"loglevel\": \"none\"\n" +
        "  },\n" +
        "  \"outbounds\": [\n" +
        "    {\n" +
        "      \"mux\": {\n" +
        "        \"concurrency\": 8,\n" +
        "        \"enabled\": false\n" +
        "      },\n" +
        "      \"protocol\": \"vless\",\n" +
        "      \"settings\": {\n" +
        "        \"vnext\": [\n" +
        "          {\n" +
        "            \"address\": \"localhost\",\n" +
        "            \"port\": 443,\n" +
        "            \"users\": [\n" +
        "              {\n" +
        "                \"id\": \"UUID\",\n" +
        "                \"encryption\": \"none\",\n" +
        "                \"flow\": \"\",\n" +
        "                \"level\": 8\n" +
        "              }\n" +
        "            ]\n" +
        "          }\n" +
        "        ]\n" +
        "      },\n" +
        "      \"streamSettings\": {\n" +
        "        \"network\": \"ws\",\n" +
        "        \"security\": \"tls\",\n" +
        "        \"tlsSettings\": {\n" +
        "          \"allowInsecure\": false,\n" +
        "          \"serverName\": \"\"\n" +
        "        },\n" +
        "        \"wsSettings\": {\n" +
        "          \"headers\": {\n" +
        "            \"Host\": \"\"\n" +
        "          },\n" +
        "          \"path\": \"/vless-ws\"\n" +
        "        }\n" +
        "      }\n" +
        "    }\n" +
        "  ],\n" +
        "  \"policy\": {\n" +
        "    \"levels\": {\n" +
        "      \"8\": {\n" +
        "        \"connIdle\": 300,\n" +
        "        \"downlinkOnly\": 1,\n" +
        "        \"handshake\": 4,\n" +
        "        \"uplinkOnly\": 1\n" +
        "      }\n" +
        "    },\n" +
        "    \"system\": {\n" +
        "      \"statsOutboundUplink\": false,\n" +
        "      \"statsOutboundDownlink\": false\n" +
        "    }\n" +
        "  },\n" +
        "  \"stats\": {}\n" +
        "}";

    /** VMess — same shape and style as the Trojan template. */
    public static final String VMESS = "{\n" +
        "  \"inbounds\": [\n" +
        "    {\n" +
        "      \"listen\": \"$SOCKS5_LISTEN_HOST\",\n" +
        "      \"port\": 10808,\n" +
        "      \"protocol\": \"socks\",\n" +
        "      \"settings\": {\n" +
        "        \"auth\": \"noauth\",\n" +
        "        \"udp\": true,\n" +
        "        \"userLevel\": 8\n" +
        "      }\n" +
        "    },\n" +
        "    {\n" +
        "      \"listen\": \"$HTTP_LISTEN_HOST\",\n" +
        "      \"port\": 10809,\n" +
        "      \"protocol\": \"http\",\n" +
        "      \"settings\": {\n" +
        "        \"userLevel\": 8\n" +
        "      }\n" +
        "    }\n" +
        "  ],\n" +
        "  \"log\": {\n" +
        "    \"loglevel\": \"none\"\n" +
        "  },\n" +
        "  \"outbounds\": [\n" +
        "    {\n" +
        "      \"mux\": {\n" +
        "        \"concurrency\": 8,\n" +
        "        \"enabled\": false\n" +
        "      },\n" +
        "      \"protocol\": \"vmess\",\n" +
        "      \"settings\": {\n" +
        "        \"vnext\": [\n" +
        "          {\n" +
        "            \"address\": \"localhost\",\n" +
        "            \"port\": 443,\n" +
        "            \"users\": [\n" +
        "              {\n" +
        "                \"id\": \"UUID\",\n" +
        "                \"alterId\": 0,\n" +
        "                \"security\": \"auto\",\n" +
        "                \"level\": 8\n" +
        "              }\n" +
        "            ]\n" +
        "          }\n" +
        "        ]\n" +
        "      },\n" +
        "      \"streamSettings\": {\n" +
        "        \"network\": \"ws\",\n" +
        "        \"security\": \"tls\",\n" +
        "        \"tlsSettings\": {\n" +
        "          \"allowInsecure\": false,\n" +
        "          \"serverName\": \"\"\n" +
        "        },\n" +
        "        \"wsSettings\": {\n" +
        "          \"headers\": {\n" +
        "            \"Host\": \"\"\n" +
        "          },\n" +
        "          \"path\": \"/vmess-ws\"\n" +
        "        }\n" +
        "      }\n" +
        "    }\n" +
        "  ],\n" +
        "  \"policy\": {\n" +
        "    \"levels\": {\n" +
        "      \"8\": {\n" +
        "        \"connIdle\": 300,\n" +
        "        \"downlinkOnly\": 1,\n" +
        "        \"handshake\": 4,\n" +
        "        \"uplinkOnly\": 1\n" +
        "      }\n" +
        "    },\n" +
        "    \"system\": {\n" +
        "      \"statsOutboundUplink\": false,\n" +
        "      \"statsOutboundDownlink\": false\n" +
        "    }\n" +
        "  },\n" +
        "  \"stats\": {}\n" +
        "}";

    /** Shadowsocks — same shape and style as the Trojan template. */
    public static final String SHADOWSOCKS = "{\n" +
        "  \"inbounds\": [\n" +
        "    {\n" +
        "      \"listen\": \"$SOCKS5_LISTEN_HOST\",\n" +
        "      \"port\": 10808,\n" +
        "      \"protocol\": \"socks\",\n" +
        "      \"settings\": {\n" +
        "        \"auth\": \"noauth\",\n" +
        "        \"udp\": true,\n" +
        "        \"userLevel\": 8\n" +
        "      }\n" +
        "    },\n" +
        "    {\n" +
        "      \"listen\": \"$HTTP_LISTEN_HOST\",\n" +
        "      \"port\": 10809,\n" +
        "      \"protocol\": \"http\",\n" +
        "      \"settings\": {\n" +
        "        \"userLevel\": 8\n" +
        "      }\n" +
        "    }\n" +
        "  ],\n" +
        "  \"log\": {\n" +
        "    \"loglevel\": \"none\"\n" +
        "  },\n" +
        "  \"outbounds\": [\n" +
        "    {\n" +
        "      \"protocol\": \"shadowsocks\",\n" +
        "      \"settings\": {\n" +
        "        \"servers\": [\n" +
        "          {\n" +
        "            \"address\": \"localhost\",\n" +
        "            \"port\": 443,\n" +
        "            \"method\": \"chacha20-ietf-poly1305\",\n" +
        "            \"password\": \"UUID\",\n" +
        "            \"email\": \"user@example.com\",\n" +
        "            \"level\": 8\n" +
        "          }\n" +
        "        ]\n" +
        "      },\n" +
        "      \"streamSettings\": {\n" +
        "        \"network\": \"tcp\",\n" +
        "        \"security\": \"none\"\n" +
        "      }\n" +
        "    }\n" +
        "  ],\n" +
        "  \"policy\": {\n" +
        "    \"levels\": {\n" +
        "      \"8\": {\n" +
        "        \"connIdle\": 300,\n" +
        "        \"downlinkOnly\": 1,\n" +
        "        \"handshake\": 4,\n" +
        "        \"uplinkOnly\": 1\n" +
        "      }\n" +
        "    },\n" +
        "    \"system\": {\n" +
        "      \"statsOutboundUplink\": false,\n" +
        "      \"statsOutboundDownlink\": false\n" +
        "    }\n" +
        "  },\n" +
        "  \"stats\": {}\n" +
        "}";

    public static String forProtocol(String protocol) {
        if (V2RayProfile.PROTOCOL_VLESS.equals(protocol)) return VLESS;
        if (V2RayProfile.PROTOCOL_VMESS.equals(protocol)) return VMESS;
        if (V2RayProfile.PROTOCOL_SHADOWSOCKS.equals(protocol)) return SHADOWSOCKS;
        return TROJAN;
    }
}
