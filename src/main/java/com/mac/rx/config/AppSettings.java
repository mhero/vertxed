package com.mac.rx.config;

import com.mac.rx.auth.PasswordHasher;
import io.vertx.core.json.JsonObject;

import java.util.ArrayList;
import java.util.List;

public record AppSettings(
        String mongoConnectionString,
        String mongoDb,
        int httpPort,
        String userName,
        String userPasswordHash,
        String keystoreType,
        String keystorePath,
        String keystorePassword) {

    static final String MONGO_CONNECTION_STRING = "MONGO_CONNECTION_STRING";
    static final String MONGO_DB = "MONGO_DB";
    static final String HTTP_PORT = "HTTP_PORT";
    static final String AUTH_USER_NAME = "AUTH_USER_NAME";
    static final String AUTH_USER_PASSWORD = "AUTH_USER_PASSWORD";
    static final String KEYSTORE_TYPE = "KEYSTORE_TYPE";
    static final String KEYSTORE_PATH = "KEYSTORE_PATH";
    static final String KEYSTORE_PASSWORD = "KEYSTORE_PASSWORD";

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

        // hashed once at startup, so only the hash is kept in memory and compared on login
        return new AppSettings(mongoConnectionString, mongoDb, httpPort, userName, PasswordHasher.hash(userPassword),
                keystoreType, keystorePath, keystorePassword);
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
