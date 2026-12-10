package com.mac.rx.verticle;

import com.mac.rx.config.AppSettings;
import io.vertx.core.Vertx;
import io.vertx.ext.auth.KeyStoreOptions;
import io.vertx.ext.auth.jwt.JWTAuth;
import io.vertx.ext.auth.jwt.JWTAuthOptions;

public class JwtProvider {

    private final Vertx vertx;
    private final AppSettings settings;

    public JwtProvider(Vertx vertx, AppSettings settings) {
        this.vertx = vertx;
        this.settings = settings;
    }

    public JWTAuth createJwtProvider() {
        KeyStoreOptions keyStoreOptions = new KeyStoreOptions()
                .setType(settings.keystoreType())
                .setPath(settings.keystorePath())
                .setPassword(settings.keystorePassword());

        return JWTAuth.create(vertx, new JWTAuthOptions().setKeyStore(keyStoreOptions));
    }
}
