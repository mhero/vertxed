package com.mac.rx.verticle;

import com.mac.rx.config.AppSettings;
import com.mac.rx.config.MongoConfig;
import com.mac.rx.movie.Movie;
import com.mac.rx.movie.MovieExporter;
import com.mac.rx.movie.MovieFixture;
import com.mac.rx.movie.MovieImporter;
import com.mac.rx.movie.MovieRepository;
import com.mongodb.reactivestreams.client.MongoClient;
import com.mongodb.reactivestreams.client.MongoClients;
import com.mongodb.reactivestreams.client.MongoCollection;
import io.vertx.core.*;
import io.vertx.core.http.HttpServerOptions;
import io.vertx.core.http.HttpServer;
import io.vertx.ext.web.Router;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RestVerticle extends AbstractVerticle {

    private static final Logger log = LoggerFactory.getLogger(RestVerticle.class);

    private final AppSettings settings;
    private MongoClient mongo;
    // connections that send or receive nothing for this long are closed (slow clients cannot hold sockets forever)
    private static final int IDLE_TIMEOUT_SECONDS = 60;

    private MovieRepository movieRepository;
    private MovieExporter movieExporter;
    private MovieImporter movieImporter;

    public RestVerticle(AppSettings settings) {
        this.settings = settings;
    }

    @Override
    public void start(Promise<Void> promise) {
        MongoConfig mongoConfig = new MongoConfig(settings.mongoConnectionString(), settings.mongoDb());
        mongo = MongoClients.create(mongoConfig.clientSettings());
        MongoCollection<Movie> movies = mongo.getDatabase(mongoConfig.database())
                .getCollection(MovieRepository.COLLECTION, Movie.class);
        movieRepository = new MovieRepository(movies);
        movieExporter = new MovieExporter(movies);
        movieImporter = new MovieImporter(movies);
        log.info("MongoDB client initialized.");

        MovieFixture.createIndexes(movies)
                .compose(_ -> MovieFixture.createMovie(movies))
                .onSuccess(_ -> startWebApp(http -> completeStartup(http, promise)))
                .onFailure(promise::fail);
    }

    private void startWebApp(Handler<AsyncResult<HttpServer>> next) {
        Router router = Router.router(vertx);

        try {
            Routes routes = new Routes(router, new JwtProvider(vertx, settings).createJwtProvider(), settings);

            vertx.createHttpServer(new HttpServerOptions().setIdleTimeout(IDLE_TIMEOUT_SECONDS)).requestHandler(routes.createRoutes(movieRepository, movieExporter, movieImporter))
                    .listen(config().getInteger("http.port", settings.httpPort())).onComplete(next);
        } catch (RuntimeException e) {
            next.handle(Future.failedFuture(e));
        }
    }

    private void completeStartup(AsyncResult<HttpServer> http, Promise<Void> fut) {
        if (http.succeeded()) {
            log.info("HTTP server started on port {}", http.result().actualPort());
            fut.complete();
        } else {
            log.error("HTTP server failed", http.cause());
            fut.fail(http.cause());
        }
    }

    @Override
    public void stop() {
        mongo.close();
        log.info("Verticle stopped, MongoDB connection closed.");
    }

}
