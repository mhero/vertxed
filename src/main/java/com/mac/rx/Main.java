package com.mac.rx;

import com.mac.rx.config.AppConfig;
import com.mac.rx.verticle.RestVerticle;
import io.vertx.core.Vertx;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Main {

    private static final Logger log = LoggerFactory.getLogger(Main.class);

    public static void main(String[] args) {
        Vertx vertx = Vertx.vertx();

        AppConfig.load(vertx)
                .onFailure(err -> {
                    log.error("Failed to load config: {}", err.getMessage());
                    System.exit(1);
                })
                .onSuccess(settings -> {
                    log.info("Config loaded successfully.");

                    vertx.deployVerticle(new RestVerticle(settings))
                            .onFailure(err -> {
                                log.error("Failed to deploy verticle", err);
                                System.exit(1);
                            });
                });
    }
}
