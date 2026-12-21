package com.mac.rx.verticle;

import com.mac.rx.config.AppSettings;
import io.vertx.core.Vertx;
import io.vertx.ext.auth.JWTOptions;
import io.vertx.ext.auth.KeyStoreOptions;
import io.vertx.ext.auth.jwt.JWTAuth;
import io.vertx.ext.auth.jwt.JWTAuthOptions;

public class JwtProvider {

    static final String ISSUER = "vertxed";
    static final int TOKEN_TTL_SECONDS = 60 * 60;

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

        // tokens from other issuers are refused, and expired ones are refused by default
        return JWTAuth.create(vertx, new JWTAuthOptions()
                .setKeyStore(keyStoreOptions)
                .setJWTOptions(new JWTOptions().setIssuer(ISSUER)));
    }

    /**
     * Options for issued tokens: they stop working after an hour instead of living forever.
     */
    static JWTOptions tokenOptions() {
        return new JWTOptions().setIssuer(ISSUER).setExpiresInSeconds(TOKEN_TTL_SECONDS);
    }
}
