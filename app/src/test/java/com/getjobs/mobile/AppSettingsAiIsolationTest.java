package com.getjobs.mobile;

import android.content.SharedPreferences;
import org.junit.Test;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import static org.junit.Assert.*;

/** JVM-only fake preferences: no device, AI, network, or real local configuration. */
public class AppSettingsAiIsolationTest {
    private static final class MemoryPreferences {
        final Map<String, Object> values = new HashMap<>();
        final SharedPreferences.Editor editor = (SharedPreferences.Editor) Proxy.newProxyInstance(
                SharedPreferences.Editor.class.getClassLoader(),
                new Class<?>[]{SharedPreferences.Editor.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "apply": return null;
                        case "commit": return true;
                        case "remove": values.remove((String) args[0]); return proxy;
                        case "clear": values.clear(); return proxy;
                        default:
                            if (method.getName().startsWith("put")) {
                                values.put((String) args[0], args[1]); return proxy;
                            }
                            throw new UnsupportedOperationException(method.getName());
                    }
                });
        final SharedPreferences prefs = (SharedPreferences) Proxy.newProxyInstance(
                SharedPreferences.class.getClassLoader(),
                new Class<?>[]{SharedPreferences.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getAll": return new HashMap<>(values);
                        case "contains": return values.containsKey((String) args[0]);
                        case "edit": return editor;
                        default:
                            if (method.getName().startsWith("get")) {
                                return values.getOrDefault((String) args[0], args[1]);
                            }
                            throw new UnsupportedOperationException(method.getName());
                    }
                });
        Map<String, Object> aiValues() {
            Map<String, Object> copy = new HashMap<>();
            values.forEach((k, v) -> { if (k.startsWith("ai_")) copy.put(k, v); });
            return copy;
        }
    }

    @Test public void freshInstallHasDocumentedBaseButNoModelOrCredentialDefaults() {
        MemoryPreferences m = new MemoryPreferences();
        AppSettings settings = new AppSettings(m.prefs);
        assertEquals("https://api.chatnest.top/v1", settings.apiBase());
        assertEquals("", settings.apiKey());
        assertEquals("", settings.apiModel());
        assertEquals("", settings.fallbackApiBase());
        assertEquals("", settings.fallbackApiKey());
        assertEquals("", settings.fallbackApiModel());
        assertFalse(settings.aiConfigurationComplete());
        assertTrue(m.aiValues().isEmpty());
    }

    @Test public void userSavedProvidersAndModelPrefixesAreNotRewritten() {
        MemoryPreferences m = new MemoryPreferences();
        m.values.put("ai_base_url", "https://primary.example.invalid/v1");
        m.values.put("ai_model", "Pro/user-selected-model");
        m.values.put("ai_api_key", "synthetic-primary-user-value");
        // This previously triggered promotion of the fallback to primary.
        m.values.put("ai_fallback_base_url", "https://api.siliconflow.cn/v1");
        m.values.put("ai_fallback_model", "LoRA/user-selected-fallback");
        m.values.put("ai_fallback_api_key", "synthetic-fallback-user-value");
        Map<String, Object> before = m.aiValues();
        AppSettings settings = new AppSettings(m.prefs);
        new AppSettings(m.prefs);
        assertEquals(before, m.aiValues());
        assertEquals(before.get("ai_base_url"), settings.apiBase());
        assertEquals(before.get("ai_model"), settings.apiModel());
        assertEquals(before.get("ai_fallback_base_url"), settings.fallbackApiBase());
        assertEquals(before.get("ai_fallback_model"), settings.fallbackApiModel());
        // Credential getters deliberately not used here: Android Keystore is not a JVM fake.
    }

    @Test public void partialLegacyPreferencesStayPartialAndNeverPromoteFallback() {
        MemoryPreferences m = new MemoryPreferences();
        m.values.put("ai_fallback_base_url", "https://api.siliconflow.cn/v1");
        m.values.put("ai_fallback_model", "Pro/legacy-model");
        m.values.put("ai_fallback_api_key", "synthetic-fallback-only-value");
        Map<String, Object> before = m.aiValues();
        AppSettings settings = new AppSettings(m.prefs);
        assertEquals("https://api.chatnest.top/v1", settings.apiBase());
        assertEquals("", settings.apiModel());
        assertEquals("", settings.apiKey());
        assertFalse(settings.aiConfigurationComplete());
        assertEquals(before, m.aiValues());
    }

    @Test public void encryptedUserValuesAndExplicitEmptyValuesArePreserved() {
        MemoryPreferences m = new MemoryPreferences();
        m.values.put("ai_base_url", "");
        m.values.put("ai_model", "");
        m.values.put("ai_api_key__encrypted", "synthetic-ciphertext-do-not-decrypt");
        m.values.put("ai_fallback_api_key__encrypted", "synthetic-backup-ciphertext");
        Map<String, Object> before = m.aiValues();
        new AppSettings(m.prefs);
        assertEquals(before, m.aiValues());
    }
    @Test public void legacySavedKeyWithoutAddressDoesNotAdoptNewProviderDefault() {
        for (String key : new String[]{"ai_api_key", "ai_api_key__encrypted"}) {
            MemoryPreferences m = new MemoryPreferences();
            m.values.put(key, "synthetic-existing-key-or-ciphertext");
            Map<String,Object> before = m.aiValues();
            AppSettings settings = new AppSettings(m.prefs);
            assertEquals("", settings.apiBase());
            assertFalse(settings.aiConfigurationComplete());
            assertEquals(before, m.aiValues());
        }
    }
}
