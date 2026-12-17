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

/**
 * Streams every movie as NDJSON (one JSON object per line) straight from the Mongo cursor.
 * Nothing is collected in memory: the driver is only asked for more documents when the
 * response socket has room, so a slow client slows the cursor down instead of filling the heap.
 */
public class MovieExporter {

    private static final Logger log = LoggerFactory.getLogger(MovieExporter.class);

    static final int DEMAND = 256;

    private final MongoCollection<Movie> movies;
    private final Response response = new Response();

    public MovieExporter(MongoCollection<Movie> movies) {
        this.movies = movies;
    }

    public void handle(RoutingContext routingContext) {
        final HttpServerResponse httpResponse = routingContext.response();
        final Context context = Vertx.currentContext();

        movies.find().sort(Sorts.ascending("_id")).batchSize(DEMAND).subscribe(new Subscriber<Movie>() {
            // only touched on the Vert.x context
            private Subscription subscription;
            private int receivedSinceRequest;

            @Override
            public void onSubscribe(Subscription s) {
                Publishers.onContext(context, () -> {
                    subscription = s;
                    httpResponse.setChunked(true);
                    httpResponse.putHeader(HttpHeaders.CONTENT_TYPE, "application/x-ndjson; charset=utf-8");
                    // client went away: stop the cursor
                    httpResponse.closeHandler(_ -> s.cancel());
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
                    log.error("Export failed", error);
                    if (httpResponse.headWritten()) {
                        // status is already sent, the only honest signal left is aborting the response
                        httpResponse.reset();
                    } else {
                        response.failed(routingContext, 500, "Export failed: " + error.getMessage());
                    }
                });
            }
            @Override
            public void onComplete() {
                Publishers.onContext(context, httpResponse::end);
            }
        });
    }
}
