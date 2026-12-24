package com.getjobs.application.controller;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ConfigControllerSecretTest {

    @Test
    void secretsAreMaskedButOtherConfigIsUntouched() {
        Map<String, String> masked = ConfigController.maskSecrets(Map.of(
                "API_KEY", "sk-secret",
                "HOOK_URL", "https://example.com/hook?key=secret",
                "MODEL", "gpt-test",
                "BASE_URL", "https://api.example.com"));

        assertEquals(ConfigController.SECRET_MASK, masked.get("API_KEY"));
        assertEquals(ConfigController.SECRET_MASK, masked.get("HOOK_URL"));
        assertEquals("gpt-test", masked.get("MODEL"));
        assertEquals("https://api.example.com", masked.get("BASE_URL"));
    }

    @Test
    void savingMaskedSecretKeepsStoredValue() {
        Map<String, String> filtered = ConfigController.withoutMaskedSecrets(Map.of(
                "API_KEY", ConfigController.SECRET_MASK,
                "MODEL", "gpt-test"));

        assertFalse(filtered.containsKey("API_KEY"));
        assertEquals("gpt-test", filtered.get("MODEL"));
    }

    @Test
    void emptySecretStaysEmptySoItCanBeCleared() {
        assertEquals("", ConfigController.maskSecrets(Map.of("API_KEY", "")).get("API_KEY"));
    }
}
