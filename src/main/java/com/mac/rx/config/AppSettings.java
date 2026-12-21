package com.mac.rx.config;

import com.mac.rx.auth.PasswordHasher;
import io.vertx.core.json.JsonObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public record AppSettings(
        String mongoConnectionString,
        String mongoDb,
        int httpPort,
        String userName,
        String userPasswordHash,
        String keystoreType,
        String keystorePath,
        String keystorePassword,
        List<String> corsAllowedOrigins) {

    private static final Logger log = LoggerFactory.getLogger(AppSettings.class);

    static final String MONGO_CONNECTION_STRING = "MONGO_CONNECTION_STRING";
    static final String MONGO_DB = "MONGO_DB";
    static final String HTTP_PORT = "HTTP_PORT";
    static final String AUTH_USER_NAME = "AUTH_USER_NAME";
    static final String AUTH_USER_PASSWORD = "AUTH_USER_PASSWORD";
    static final String KEYSTORE_TYPE = "KEYSTORE_TYPE";
    static final String KEYSTORE_PATH = "KEYSTORE_PATH";
    static final String KEYSTORE_PASSWORD = "KEYSTORE_PASSWORD";
    static final String CORS_ALLOWED_ORIGINS = "CORS_ALLOWED_ORIGINS";

    /**
     * Builds the settings from a flat key/value object (the environment, with all values as strings).
     * Fails with a single message listing every missing or invalid variable.
     */
    public static AppSettings from(JsonObject env) {
        List<String> problems = new ArrayList<>();

        String mongoConnectionString = required(env, MONGO_CONNECTION_STRING, problems);
        String userName = required(env, AUTH_USER_NAME, problems);
        String userPassword = required(env, AUTH_USER_PASSWORD, problems);
        String keystorePassword = required(env, KEYSTORE_PASSWORD, problems);

        String mongoDb = env.getString(MONGO_DB, "vertxd");
        String keystoreType = env.getString(KEYSTORE_TYPE, "jceks");
        String keystorePath = env.getString(KEYSTORE_PATH, "keystore.jceks");
        int httpPort = port(env, problems);

        if (!problems.isEmpty()) {
            throw new IllegalStateException("Invalid configuration: " + String.join(", ", problems));
        }

        warnIfPlaceholder(AUTH_USER_PASSWORD, userPassword);
        warnIfPlaceholder(KEYSTORE_PASSWORD, keystorePassword);

        // hashed once at startup, so only the hash is kept in memory and compared on login
        return new AppSettings(mongoConnectionString, mongoDb, httpPort, userName, PasswordHasher.hash(userPassword),
                keystoreType, keystorePath, keystorePassword, origins(env));
    }

    /**
     * Only the harmless fields, so the password hash, keystore password and Mongo credentials
     * never end up in a log line by accident.
     */
    @Override
    public String toString() {
        return "AppSettings[mongoDb=" + mongoDb + ", httpPort=" + httpPort + ", userName=" + userName
                + ", keystoreType=" + keystoreType + ", keystorePath=" + keystorePath
                + ", corsAllowedOrigins=" + corsAllowedOrigins + "]";
    }

    private static void warnIfPlaceholder(String key, String value) {
        if (value.toLowerCase().startsWith("change-me")) {
            log.warn("{} still has the example value from .env.example, set a real secret", key);
        }
    }

    /**
     * Comma separated list of origins that may call the API from a browser. Empty means same-origin only.
     */
    private static List<String> origins(JsonObject env) {
        String raw = env.getString(CORS_ALLOWED_ORIGINS, "");
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList();
    }

    private static String required(JsonObject env, String key, List<String> problems) {
        String value = env.getString(key);
        if (value == null || value.isBlank()) {
            problems.add(key + " is missing");
            return null;
        }
        return value;
    }

    private static int port(JsonObject env, List<String> problems) {
        String raw = env.getString(HTTP_PORT, "8080");
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            problems.add(HTTP_PORT + " is not a number");
            return 0;
        }
    }
}
