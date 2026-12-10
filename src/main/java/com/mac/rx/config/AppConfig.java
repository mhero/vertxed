package com.mac.rx.config;

import io.vertx.config.ConfigRetriever;
import io.vertx.config.ConfigRetrieverOptions;
import io.vertx.config.ConfigStoreOptions;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;

public final class AppConfig {
    // Read more https://vertx.io/docs/vertx-config/java/

    private AppConfig() {
    }

    /**
     * Loads the settings once from environment variables.
     * raw-data keeps every value a string, so a numeric password is not turned into a number.
     */
    public static Future<AppSettings> load(Vertx vertx) {
        ConfigStoreOptions envStore = new ConfigStoreOptions()
                .setType("env")
                .setConfig(new JsonObject().put("raw-data", true));

        ConfigRetriever retriever = ConfigRetriever.create(vertx, new ConfigRetrieverOptions().addStore(envStore));

        Future<AppSettings> settings = retriever.getConfig().map(AppSettings::from);
        settings.onComplete(_ -> retriever.close());
        return settings;
    }
}
