package com.nusantara.injector.account;

import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.security.KeyStore;

import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;

/**
 * Signs the locally cached plan with a key that lives in the Android Keystore
 * (it cannot be read out of the phone). Editing the saved plan or expiry by
 * hand then makes the signature fail, so the cache is ignored.
 *
 * If the Keystore is unavailable (very old or broken devices) sign() returns ""
 * and callers fall back to the time checks only, so real subscribers are never
 * locked out by a device quirk.
 */
final class EntitlementGuard {
    private static final String ALIAS = "ace_entitlement_hmac";

    private EntitlementGuard() {}

    static String sign(String data) {
        if (Build.VERSION.SDK_INT < 23 || data == null) return "";
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (!ks.containsAlias(ALIAS)) {
                KeyGenerator kg = KeyGenerator.getInstance(
                        KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore");
                kg.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN).build());
                kg.generateKey();
            }
            SecretKey key = (SecretKey) ks.getKey(ALIAS, null);
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return Base64.encodeToString(mac.doFinal(data.getBytes("UTF-8")), Base64.NO_WRAP);
        } catch (Throwable t) {
            return "";
        }
    }
}
