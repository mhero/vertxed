package com.mac.rx.movie;

import com.mac.rx.mongo.Publishers;
import com.mongodb.client.model.InsertManyOptions;
import com.mongodb.reactivestreams.client.MongoCollection;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.core.json.Json;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;
import org.bson.types.ObjectId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/**
 * Imports movies from an NDJSON body (one JSON movie per line) while the body is still arriving.
 * The body is never held in memory: lines are parsed as they come, written to Mongo in batches,
 * and the request is paused while a batch is being written (backpressure), so memory stays flat
 * whatever the size of the upload.
 * <p>
 * This route must be registered before the BodyHandler, which would buffer the whole body.
 */
public class MovieImporter {

    private static final Logger log = LoggerFactory.getLogger(MovieImporter.class);

    static final int BATCH_SIZE = 1_000;
    static final int MAX_LINE_BYTES = 64 * 1024;
    static final long MAX_BODY_BYTES = 256L * 1024 * 1024;
    static final int MAX_CONCURRENT_IMPORTS = 2;
    private static final Pattern OBJECT_ID = Pattern.compile("[0-9a-f]{24}");
    private static final int MAX_REPORTED_ERRORS = 10;

    private final MongoCollection<Movie> movies;
    private final int batchSize;
    private final int maxLineBytes;
    private final long maxBodyBytes;
    private final Semaphore slots;

    public MovieImporter(MongoCollection<Movie> movies) {
        this(movies, BATCH_SIZE, MAX_LINE_BYTES, MAX_BODY_BYTES);
    }

    MovieImporter(MongoCollection<Movie> movies, int batchSize, int maxLineBytes, long maxBodyBytes) {
        this(movies, batchSize, maxLineBytes, maxBodyBytes, MAX_CONCURRENT_IMPORTS);
    }

    MovieImporter(MongoCollection<Movie> movies, int batchSize, int maxLineBytes, long maxBodyBytes,
                  int maxConcurrent) {
        this.movies = movies;
        this.batchSize = batchSize;
        this.maxLineBytes = maxLineBytes;
        this.maxBodyBytes = maxBodyBytes;
        this.slots = new Semaphore(maxConcurrent);
    }

    public void handle(RoutingContext routingContext) {
        // every import holds a socket and database writes for as long as the upload lasts
        if (!slots.tryAcquire()) {
            routingContext.response().setStatusCode(429)
                    .putHeader(HttpHeaders.CONTENT_TYPE, "application/json; charset=utf-8")
                    .putHeader(HttpHeaders.CONNECTION, HttpHeaders.CLOSE)
                    .end(new JsonObject().put("error", "Too many imports running, try again shortly").encode());
            return;
        }
        new Session(routingContext, slots).start();
    }

    /**
     * State of one upload. Everything runs on the request's Vert.x context, so no locking is needed.
     */
    private final class Session {
        private final HttpServerRequest request;
        private final HttpServerResponse httpResponse;

        private final ByteArrayOutputStream line = new ByteArrayOutputStream();
        private final List<String> errors = new ArrayList<>();
        private List<Movie> batch = new ArrayList<>(batchSize);

        private long bytes;
        private long lineNumber;
        private long imported;
        private long rejected;
        private boolean flushing;
        private boolean ended;
        private boolean done;
        private final Semaphore slots;
        private final AtomicBoolean released = new AtomicBoolean();

        Session(RoutingContext routingContext, Semaphore slots) {
            this.request = routingContext.request();
            this.httpResponse = routingContext.response();
            this.slots = slots;
        }

        private void release() {
            if (released.compareAndSet(false, true)) {
                slots.release();
            }
        }

        void start() {
            // the client went away: stop working and give the slot back
            httpResponse.closeHandler(_ -> {
                done = true;
                release();
            });
            request.handler(this::onChunk);
            request.endHandler(_ -> onEnd());
            request.exceptionHandler(err -> fail(400, "Upload interrupted: " + err.getMessage()));
            // the request was paused before auth so that no data is lost, it flows from here on
            request.resume();
        }

        private void onChunk(Buffer chunk) {
            if (done) {
                return;
            }
            bytes += chunk.length();
            if (bytes > maxBodyBytes) {
                fail(413, "Body is larger than " + maxBodyBytes + " bytes");
                return;
            }
            for (byte b : chunk.getBytes()) {
                if (b == '\n') {
                    endOfLine();
                } else {
                    line.write(b);
                    if (line.size() > maxLineBytes) {
                        fail(400, "Line " + (lineNumber + 1) + " is longer than " + maxLineBytes + " bytes");
                        return;
                    }
                }
                if (done) {
                    return;
                }
            }
        }

        private void endOfLine() {
            lineNumber++;
            String text = line.toString(StandardCharsets.UTF_8).strip();
            line.reset();
            if (text.isEmpty()) {
                return;
            }
            try {
                Movie movie = Json.decodeValue(text, Movie.class);
                if (movie.getName() == null || movie.getName().isBlank()) {
                    reject("line " + lineNumber + ": name is required");
                    return;
                }
                if (movie.validationError().isPresent()) {
                    reject("line " + lineNumber + ": " + movie.validationError().get());
                    return;
                }
                if (movie.getId() == null || movie.getId().isEmpty()) {
                    movie.setId(new ObjectId().toHexString());
                } else if (!OBJECT_ID.matcher(movie.getId()).matches()) {
                    reject("line " + lineNumber + ": id must be 24 hex characters");
                    return;
                }
                batch.add(movie);
            } catch (RuntimeException e) {
                reject("line " + lineNumber + ": not a valid movie");
                return;
            }
            // while a write is running the lines of the current chunk just pile up in the next batch
            if (batch.size() >= batchSize && !flushing) {
                flush();
            }
        }

        private void reject(String reason) {
            rejected++;
            if (errors.size() < MAX_REPORTED_ERRORS) {
                errors.add(reason);
            }
        }

        private void flush() {
            flushing = true;
            request.pause();
            final List<Movie> toWrite = batch;
            batch = new ArrayList<>(batchSize);

            Publishers.first(movies.insertMany(toWrite, new InsertManyOptions().ordered(false))).onSuccess(_ -> {
                imported += toWrite.size();
                afterFlush();
            }).onFailure(err -> {
                log.error("Import batch failed", err);
                fail(500, "Import stopped by a database error, movies from earlier batches were already saved");
            });
        }

        private void afterFlush() {
            flushing = false;
            if (done) {
                return;
            }
            if (batch.size() >= batchSize || (ended && !batch.isEmpty())) {
                flush();
            } else if (ended) {
                respond();
            } else {
                request.resume();
            }
        }

        private void onEnd() {
            if (done) {
                return;
            }
            ended = true;
            if (line.size() > 0) {
                // last line without a trailing newline
                endOfLine();
            }
            if (flushing) {
                return;
            }
            if (batch.isEmpty()) {
                respond();
            } else {
                flush();
            }
        }

        private void respond() {
            done = true;
            release();
            httpResponse.setStatusCode(200)
                    .putHeader(HttpHeaders.CONTENT_TYPE, "application/json; charset=utf-8")
                    .end(summary().encode());
        }

        private void fail(int status, String message) {
            if (done) {
                return;
            }
            done = true;
            release();
            // the rest of the body is not going to be read, so do not reuse the connection
            httpResponse.setStatusCode(status)
                    .putHeader(HttpHeaders.CONTENT_TYPE, "application/json; charset=utf-8")
                    .putHeader(HttpHeaders.CONNECTION, HttpHeaders.CLOSE)
                    .end(summary().put("error", message).encode());
        }

        private JsonObject summary() {
            return new JsonObject()
                    .put("imported", imported)
                    .put("rejected", rejected)
                    .put("errors", new JsonArray(errors));
        }
    }
}
