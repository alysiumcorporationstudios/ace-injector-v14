package com.nusantara.mdevz.v2ray;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.UUID;

/**
 * UUIDv5 helper for the VLESS/VMess ID field.
 *
 * ID RULES: the field accepts a normal UUID OR free text up to 30 bytes (some
 * providers hand out short text ids). When the text is not a UUID, the app
 * converts it with UUIDv5 over the ZERO namespace:
 *
 *   uuid5(00000000-0000-0000-0000-000000000000, text)
 *
 * exactly matching v2rayNG/v2rayN behaviour, byte-for-byte, including any
 * emoji or unicode in the text (SHA-1 over raw UTF-8 bytes).
 */
public final class Uuid5 {

    private Uuid5() {}

    /** The nil (zero) namespace bytes: 16 x 0x00. */
    private static final byte[] ZERO_NAMESPACE = new byte[16];

    /** True when s is a canonical (or brace/space-trimmed) UUID. */
    public static boolean isUuid(String s) {
        if (s == null) return false;
        String t = s.trim();
        if (t.startsWith("{") && t.endsWith("}")) {
            t = t.substring(1, t.length() - 1);
        }
        try {
            UUID.fromString(t);
            return t.length() == 36; // reject abbreviated forms
        } catch (Exception e) {
            return false;
        }
    }

    /** Normalizes to lowercase canonical form (accepts braces). */
    public static String normalize(String s) {
        String t = s == null ? "" : s.trim();
        if (t.startsWith("{") && t.endsWith("}")) {
            t = t.substring(1, t.length() - 1);
        }
        return t.toLowerCase(Locale.US);
    }

    /** Free text is accepted up to 30 bytes (UTF-8), per the ID rules. */
    public static boolean isAcceptableId(String s) {
        if (s == null) return false;
        String t = s.trim();
        if (t.length() == 0) return false;
        if (isUuid(t)) return true;
        return t.getBytes(StandardCharsets.UTF_8).length <= 30;
    }

    /**
     * UUIDv5(namespace, name): SHA-1(ns || name), version 5, RFC variant.
     * The result only depends on the exact input bytes (emoji included).
     */
    public static String fromName(String name) {
        return fromNamespaceAndName(ZERO_NAMESPACE, name);
    }

    public static String fromNamespaceAndName(byte[] namespace, String name) {
        try {
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            sha1.update(namespace);
            byte[] hash = sha1.digest(
                    (name == null ? "" : name).getBytes(StandardCharsets.UTF_8));
            // Take the first 16 bytes of the 20-byte SHA-1 digest.
            byte[] b = new byte[16];
            System.arraycopy(hash, 0, b, 0, 16);
            b[6] = (byte) ((b[6] & 0x0f) | 0x50); // version 5
            b[8] = (byte) ((b[8] & 0x3f) | 0x80); // RFC 4122 variant
            long msb = 0L;
            long lsb = 0L;
            for (int i = 0; i < 8; i++) msb = (msb << 8) | (b[i] & 0xff);
            for (int i = 8; i < 16; i++) lsb = (lsb << 8) | (b[i] & 0xff);
            return new UUID(msb, lsb).toString().toLowerCase(Locale.US);
        } catch (Exception e) {
            // SHA-1 always exists on Android/JVM.
            return UUID.nameUUIDFromBytes(
                    (name == null ? "" : name).getBytes(StandardCharsets.UTF_8))
                    .toString(); // unreachable fallback
        }
    }
}
