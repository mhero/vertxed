package com.mac.rx.movie;

import com.mac.rx.mongo.Publishers;
import com.mongodb.client.model.Sorts;
import com.mongodb.reactivestreams.client.MongoCollection;
import io.vertx.core.Context;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.core.json.Json;
import io.vertx.ext.web.RoutingContext;
import org.reactivestreams.Subscriber;
import org.reactivestreams.Subscription;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Streams every movie as NDJSON (one JSON object per line) straight from the Mongo cursor.
 * Nothing is collected in memory: the driver is only asked for more documents when the
 * response socket has room, so a slow client slows the cursor down instead of filling the heap.
 */
public class MovieExporter {

    private static final Logger log = LoggerFactory.getLogger(MovieExporter.class);

    static final int DEMAND = 256;
    static final int MAX_CONCURRENT_EXPORTS = 4;

    private final MongoCollection<Movie> movies;
    private final Response response = new Response();
    private final Semaphore slots;

    public MovieExporter(MongoCollection<Movie> movies) {
        this(movies, MAX_CONCURRENT_EXPORTS);
    }

    MovieExporter(MongoCollection<Movie> movies, int maxConcurrent) {
        this.movies = movies;
        this.slots = new Semaphore(maxConcurrent);
    }

    public void handle(RoutingContext routingContext) {
        final HttpServerResponse httpResponse = routingContext.response();
        final Context context = Vertx.currentContext();

        // every export holds a cursor and a socket, so only a few run at once
        if (!slots.tryAcquire()) {
            response.failed(routingContext, 429, "Too many exports running, try again shortly");
            return;
        }
        final AtomicBoolean released = new AtomicBoolean();
        final Runnable release = () -> {
            if (released.compareAndSet(false, true)) {
                slots.release();
            }
        };
        final AtomicReference<Subscription> current = new AtomicReference<>();

        // client went away: stop the cursor and give the slot back
        httpResponse.closeHandler(_ -> {
            release.run();
            Subscription active = current.get();
            if (active != null) {
                active.cancel();
            }
        });

        try {
            subscribe(routingContext, httpResponse, context, current, release);
        } catch (RuntimeException e) {
            release.run();
            throw e;
        }
    }

    private void subscribe(RoutingContext routingContext, HttpServerResponse httpResponse, Context context,
                           AtomicReference<Subscription> current, Runnable release) {
        movies.find().sort(Sorts.ascending("_id")).batchSize(DEMAND).subscribe(new Subscriber<Movie>() {
            // only touched on the Vert.x context
            private Subscription subscription;
            private int receivedSinceRequest;

            @Override
            public void onSubscribe(Subscription s) {
                Publishers.onContext(context, () -> {
                    subscription = s;
                    current.set(s);
                    if (httpResponse.closed()) {
                        s.cancel();
                        return;
                    }
                    httpResponse.setChunked(true);
                    httpResponse.putHeader(HttpHeaders.CONTENT_TYPE, "application/x-ndjson; charset=utf-8");
                    s.request(DEMAND);
                });
            }

            @Override
            public void onNext(Movie movie) {
                Publishers.onContext(context, () -> {
                    httpResponse.write(Json.encode(movie) + "\n");
                    if (++receivedSinceRequest == DEMAND) {
                        receivedSinceRequest = 0;
                        if (httpResponse.writeQueueFull()) {
                            httpResponse.drainHandler(_ -> subscription.request(DEMAND));
                        } else {
                            subscription.request(DEMAND);
                        }
                    }
                });
            }

            @Override
            public void onError(Throwable error) {
                Publishers.onContext(context, () -> {
                    release.run();
                    log.error("Export failed", error);
                    if (httpResponse.headWritten()) {
                        // status is already sent, the only honest signal left is aborting the response
                        httpResponse.reset();
                    } else {
                        response.failed(routingContext, 500, "Export failed");
                    }
                });
            }
            @Override
            public void onComplete() {
                Publishers.onContext(context, () -> {
                    release.run();
                    httpResponse.end();
                });
            }
        });
    }
}
