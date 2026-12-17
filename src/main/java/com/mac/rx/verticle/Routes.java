package com.mac.rx.verticle;

import com.mac.rx.auth.PasswordHasher;
import com.mac.rx.config.AppSettings;
import com.mac.rx.movie.MovieExporter;
import com.mac.rx.movie.MovieImporter;
import com.mac.rx.movie.MovieRepository;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.auth.jwt.JWTAuth;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.handler.BodyHandler;
import io.vertx.ext.web.handler.CorsHandler;
import io.vertx.ext.web.handler.JWTAuthHandler;
import io.vertx.ext.web.handler.StaticHandler;
import org.apache.http.HttpStatus;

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
    private final AppSettings settings;
    private final Router router;
    private final JWTAuth authProvider;

    public Routes(Router router, JWTAuth authProvider, AppSettings settings) {
        this.settings = settings;
        this.router = router;
        this.authProvider = authProvider;
    }

    public Router createRoutes(MovieRepository movieRepository, MovieExporter movieExporter,
                               MovieImporter movieImporter) {

        // The import streams its body, so it has to come before the BodyHandler (which would buffer it all).
        // The request is paused first so no data is lost while the token is checked.
        router.post(IMPORT_ENDPOINT).handler(routingContext -> {
            routingContext.request().pause();
            routingContext.next();
        });

        router.route("/protected/*").handler(JWTAuthHandler.create(authProvider));

        router.route(ALL_MOVIES_ENDPOINTS).handler(
                CorsHandler.create().allowedHeaders(Headers.allowedHeaders).allowedMethods(HttpMethods.allowedMethods));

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

    private void routeLogin(Router router, JWTAuth authProvider) {
        router.route("/login").handler(routingContext -> {
            if (validateAuth(routingContext.body().asJsonObject())) {
                routingContext.response().end(authProvider.generateToken(tokenGenerator()));
            } else {
                routingContext.fail(HttpStatus.SC_UNAUTHORIZED);
            }
        });
    }

    private JsonObject tokenGenerator() {
        return new JsonObject().put("sub", settings.userName());
    }

    private boolean validateAuth(JsonObject requestBody) {
        if (requestBody == null) {
            return false;
        }

        String incomingUser = requestBody.getString(USER);
        String incomingPassword = requestBody.getString(USER_PASSWORD);

        if (incomingUser == null || incomingPassword == null) {
            return false;
        }

        boolean userMatch = MessageDigest.isEqual(
                settings.userName().getBytes(),
                incomingUser.getBytes()
        );

        return userMatch && PasswordHasher.verify(incomingPassword, settings.userPasswordHash());
    }

}
