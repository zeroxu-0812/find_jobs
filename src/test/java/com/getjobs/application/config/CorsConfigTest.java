package com.getjobs.application.config;

import org.junit.jupiter.api.Test;
import org.springframework.web.cors.CorsConfiguration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class CorsConfigTest {

    @Test
    void onlyLocalUiOriginsAreAllowed() {
        CorsConfiguration config = CorsConfig.corsConfiguration();

        assertEquals(CorsConfig.ALLOWED_ORIGINS, config.getAllowedOrigins());
        assertNull(config.getAllowedOriginPatterns());
        assertFalse(config.getAllowedOrigins().contains("*"));
        assertEquals(Boolean.FALSE, config.getAllowCredentials());
    }
}
