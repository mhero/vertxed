package com.mac.rx.verticle;

import com.mac.rx.auth.LoginThrottle;
import com.mac.rx.auth.PasswordHasher;
import com.mac.rx.config.AppSettings;
import com.mac.rx.movie.MovieExporter;
import com.mac.rx.movie.MovieImporter;
import com.mac.rx.movie.MovieRepository;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.auth.jwt.JWTAuth;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import io.vertx.ext.web.handler.BodyHandler;
import io.vertx.ext.web.handler.CorsHandler;
import io.vertx.ext.web.handler.JWTAuthHandler;
import io.vertx.ext.web.handler.StaticHandler;
import org.apache.http.HttpStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

public class Routes {

    private static final String ALL_MOVIES_ENDPOINTS = "/protected/api/movies*";
    private static final String MOVIES_ENDPOINT = "/protected/api/movies";
    private static final String MOVIES_ENDPOINT_WITH_ID = "/protected/api/movies/:id";
    private static final String EXPORT_ENDPOINT = "/protected/api/movies/export";
    private static final String IMPORT_ENDPOINT = "/protected/api/movies/import";
    private static final long BODY_LIMIT_BYTES = 1024 * 1024;
    private static final String USER = "user_name";
    private static final String USER_PASSWORD = "user_password";
    private static final int MAX_USER_LENGTH = 256;
    private static final int MAX_PASSWORD_LENGTH = 128;
    private static final int TOO_MANY_REQUESTS = 429;
    private static final Logger log = LoggerFactory.getLogger(Routes.class);
    private final AppSettings settings;
    private final Router router;
    private final JWTAuth authProvider;
    private final LoginThrottle loginThrottle = new LoginThrottle();

    public Routes(Router router, JWTAuth authProvider, AppSettings settings) {
        this.settings = settings;
        this.router = router;
        this.authProvider = authProvider;
    }

    public Router createRoutes(MovieRepository movieRepository, MovieExporter movieExporter,
                               MovieImporter movieImporter) {

        router.route().handler(routingContext -> {
            routingContext.response()
                    .putHeader("X-Content-Type-Options", "nosniff")
                    .putHeader("X-Frame-Options", "DENY")
                    .putHeader("Referrer-Policy", "no-referrer")
                    .putHeader("Cache-Control", "no-store");
            routingContext.next();
        });

        // Browsers may only call the API from the configured origins. No origins configured means
        // same-origin only. It goes before the auth check so preflight requests (which carry no token) work.
        if (!settings.corsAllowedOrigins().isEmpty()) {
            router.route(ALL_MOVIES_ENDPOINTS).handler(CorsHandler.create()
                    .addOrigins(settings.corsAllowedOrigins())
                    .allowedHeaders(Headers.allowedHeaders)
                    .allowedMethods(HttpMethods.allowedMethods));
        }

        // The import streams its body, so it has to come before the BodyHandler (which would buffer it all).
        // The request is paused first so no data is lost while the token is checked.
        router.post(IMPORT_ENDPOINT).handler(routingContext -> {
            routingContext.request().pause();
            routingContext.next();
        });

        router.route("/protected/*").handler(JWTAuthHandler.create(authProvider));

        router.post(IMPORT_ENDPOINT).handler(movieImporter::handle);

        // everything else is small JSON, anything bigger than the limit gets a 413
        router.route().handler(BodyHandler.create().setBodyLimit(BODY_LIMIT_BYTES).setHandleFileUploads(false));

        routeLogin(router, authProvider);

        router.route("/").handler(routingContext -> {
            HttpServerResponse response = routingContext.response();
            response.putHeader("content-type", "text/html").end("<h1>Hello Vert.x 3!</h1>");
        });

        router.route("/assets/*").handler(StaticHandler.create("assets"));

        router.get(MOVIES_ENDPOINT).handler(movieRepository::getAll);
        router.get(EXPORT_ENDPOINT).handler(movieExporter::handle);
        router.post(MOVIES_ENDPOINT).handler(movieRepository::addOne);
        router.get(MOVIES_ENDPOINT_WITH_ID).handler(movieRepository::getOne);
        router.put(MOVIES_ENDPOINT_WITH_ID).handler(movieRepository::updateOne);
        router.delete(MOVIES_ENDPOINT_WITH_ID).handler(movieRepository::deleteOne);

        return router;
    }

    /**
     * Failed attempts are counted per remote address. Behind a reverse proxy that is the proxy's address,
     * so every client shares one budget there.
     */
    private void routeLogin(Router router, JWTAuth authProvider) {
        router.post("/login").handler(routingContext -> {
            final String client = routingContext.request().remoteAddress().host();

            if (loginThrottle.isBlocked(client)) {
                routingContext.response().putHeader(HttpHeaders.RETRY_AFTER,
                        String.valueOf(loginThrottle.retryAfterSeconds(client)));
                routingContext.fail(TOO_MANY_REQUESTS);
                return;
            }

            final String user = credential(routingContext, USER, MAX_USER_LENGTH);
            final String password = credential(routingContext, USER_PASSWORD, MAX_PASSWORD_LENGTH);
            if (user == null || password == null) {
                routingContext.fail(HttpStatus.SC_BAD_REQUEST);
                return;
            }

            // bcrypt takes a good fraction of a second of CPU, never on the event loop
            routingContext.vertx().executeBlocking(() -> validateAuth(user, password), false).onSuccess(valid -> {
                if (valid) {
                    loginThrottle.recordSuccess(client);
                    routingContext.response().end(authProvider.generateToken(tokenGenerator(), JwtProvider.tokenOptions()));
                } else {
                    loginThrottle.recordFailure(client);
                    routingContext.fail(HttpStatus.SC_UNAUTHORIZED);
                }
            }).onFailure(err -> {
                log.error("Login check failed", err);
                routingContext.fail(HttpStatus.SC_INTERNAL_SERVER_ERROR);
            });
        });
    }

    /**
     * A string field of the JSON body within the length limit, or null if it is missing, not a string or too long.
     */
    private String credential(RoutingContext routingContext, String field, int maxLength) {
        try {
            JsonObject body = routingContext.body().asJsonObject();
            Object value = body == null ? null : body.getValue(field);
            return value instanceof String text && !text.isEmpty() && text.length() <= maxLength ? text : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private JsonObject tokenGenerator() {
        return new JsonObject().put("sub", settings.userName());
    }

    /**
     * Always does the password check, even for an unknown user, so the response time does not
     * tell whether the user name exists.
     */
    private boolean validateAuth(String incomingUser, String incomingPassword) {
        boolean userMatch = MessageDigest.isEqual(
                settings.userName().getBytes(StandardCharsets.UTF_8),
                incomingUser.getBytes(StandardCharsets.UTF_8)
        );
        boolean passwordMatch = PasswordHasher.verify(incomingPassword, settings.userPasswordHash());

        return userMatch & passwordMatch;
    }

}
