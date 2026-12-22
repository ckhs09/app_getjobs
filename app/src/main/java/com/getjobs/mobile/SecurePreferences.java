package com.getjobs.mobile;

import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class SecurePreferences {
    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String ALIAS = "boss_assistant_secrets_v1";
    private static final String SUFFIX = "__encrypted";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";

    private SecurePreferences() {
    }

    static String get(SharedPreferences prefs, String key, String fallback) {
        String encrypted = prefs.getString(key + SUFFIX, "");
        if (encrypted != null && !encrypted.isBlank()) {
            String value = decrypt(encrypted);
            return value == null ? fallback : value;
        }
        String legacy = prefs.getString(key, fallback);
        if (legacy != null && !legacy.isBlank()) {
            String migrated = encrypt(legacy.trim());
            if (migrated != null) {
                prefs.edit().putString(key + SUFFIX, migrated).remove(key).apply();
            }
        }
        return legacy == null ? fallback : legacy;
    }

    static SharedPreferences.Editor put(SharedPreferences.Editor editor,
                                        String key, String value) {
        String safe = value == null ? "" : value.trim();
        editor.remove(key);
        if (safe.isBlank()) return editor.remove(key + SUFFIX);
        String encrypted = encrypt(safe);
        if (encrypted != null) {
            return editor.putString(key + SUFFIX, encrypted);
        }
        return editor.putString(key, safe);
    }

    private static SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance(KEYSTORE);
        store.load(null);
        if (!store.containsAlias(ALIAS)) {
            KeyGenerator generator = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
            generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build());
            generator.generateKey();
        }
        return (SecretKey) store.getKey(ALIAS, null);
    }

    private static String encrypt(String plain) {
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key());
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] iv = cipher.getIV();
            byte[] packed = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, packed, 0, iv.length);
            System.arraycopy(encrypted, 0, packed, iv.length, encrypted.length);
            return Base64.encodeToString(packed, Base64.NO_WRAP);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String decrypt(String packedValue) {
        try {
            byte[] packed = Base64.decode(packedValue, Base64.NO_WRAP);
            if (packed.length <= 12) return null;
            byte[] iv = new byte[12];
            byte[] encrypted = new byte[packed.length - iv.length];
            System.arraycopy(packed, 0, iv, 0, iv.length);
            System.arraycopy(packed, iv.length, encrypted, 0, encrypted.length);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            return null;
        }
    }
}
