package com.mac.rx.config;

import com.mac.rx.auth.PasswordHasher;
import io.vertx.core.json.JsonObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppSettingsTest {

    private JsonObject validEnv() {
        return new JsonObject()
                .put("MONGO_CONNECTION_STRING", "mongodb://localhost:27017")
                .put("AUTH_USER_NAME", "marco")
                .put("AUTH_USER_PASSWORD", "secret")
                .put("KEYSTORE_PASSWORD", "secret");
    }

    @Test
    void appliesDefaults() {
        AppSettings settings = AppSettings.from(validEnv());

        assertEquals("mongodb://localhost:27017", settings.mongoConnectionString());
        assertEquals("vertxd", settings.mongoDb());
        assertEquals(8080, settings.httpPort());
        assertEquals("jceks", settings.keystoreType());
        assertEquals("keystore.jceks", settings.keystorePath());
    }

    @Test
    void hashesThePassword() {
        AppSettings settings = AppSettings.from(validEnv());

        assertNotEquals("secret", settings.userPasswordHash());
        assertTrue(PasswordHasher.verify("secret", settings.userPasswordHash()));
    }

    @Test
    void readsOverrides() {
        AppSettings settings = AppSettings.from(validEnv()
                .put("MONGO_DB", "other")
                .put("HTTP_PORT", "9090")
                .put("KEYSTORE_PATH", "/keys/ks.jceks"));

        assertEquals("other", settings.mongoDb());
        assertEquals(9090, settings.httpPort());
        assertEquals("/keys/ks.jceks", settings.keystorePath());
    }

    @Test
    void listsAllMissingVariables() {
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> AppSettings.from(new JsonObject()));

        assertTrue(e.getMessage().contains("MONGO_CONNECTION_STRING"));
        assertTrue(e.getMessage().contains("AUTH_USER_NAME"));
        assertTrue(e.getMessage().contains("AUTH_USER_PASSWORD"));
        assertTrue(e.getMessage().contains("KEYSTORE_PASSWORD"));
    }

    @Test
    void rejectsInvalidPort() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> AppSettings.from(validEnv().put("HTTP_PORT", "abc")));

        assertTrue(e.getMessage().contains("HTTP_PORT"));
    }

    @Test
    void corsIsOffByDefault() {
        assertTrue(AppSettings.from(validEnv()).corsAllowedOrigins().isEmpty());
    }

    @Test
    void readsCorsOrigins() {
        AppSettings settings = AppSettings.from(validEnv()
                .put("CORS_ALLOWED_ORIGINS", "https://a.example, https://b.example ,"));

        assertEquals(java.util.List.of("https://a.example", "https://b.example"), settings.corsAllowedOrigins());
    }

    @Test
    void toStringKeepsSecretsOut() {
        AppSettings settings = AppSettings.from(validEnv()
                .put("MONGO_CONNECTION_STRING", "mongodb://root:topsecret@host:27017")
                .put("KEYSTORE_PASSWORD", "keystoresecret"));

        String text = settings.toString();

        assertFalse(text.contains("topsecret"));
        assertFalse(text.contains("keystoresecret"));
        assertFalse(text.contains(settings.userPasswordHash()));
    }
}
