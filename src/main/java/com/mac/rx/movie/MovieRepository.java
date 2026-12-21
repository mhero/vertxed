package com.mac.rx.movie;

import com.mac.rx.mongo.Publishers;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Sorts;
import com.mongodb.client.model.Updates;
import com.mongodb.reactivestreams.client.MongoCollection;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.json.Json;
import io.vertx.ext.web.RoutingContext;
import org.apache.http.HttpStatus;
import org.bson.BsonDocument;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * @author marco
 */
public class MovieRepository {

    private static final Logger log = LoggerFactory.getLogger(MovieRepository.class);

    public static final String COLLECTION = "movies";
    static final int DEFAULT_LIMIT = 50;
    static final int MAX_LIMIT = 500;
    private final MongoCollection<Movie> movies;
    private final Response response;

    public MovieRepository(MongoCollection<Movie> movies) {
        this.movies = movies;
        this.response = new Response();
    }

    public void addOne(RoutingContext routingContext) {
        final Movie movie = decode(routingContext);
        if (movie == null) {
            return;
        }
        if (movie.getName() == null || movie.getName().isBlank()) {
            response.badRequest(routingContext, "name is required");
            return;
        }
        if (reject(routingContext, movie)) {
            return;
        }
        // ids are always generated here, a client cannot pick its own
        movie.setId(new ObjectId().toHexString());

        Publishers.first(movies.insertOne(movie)).onSuccess(_ -> {
            response.successful(routingContext, movie);
        }).onFailure(err -> {
            serverError(routingContext, "Failed to insert movie", err);
        });
    }

    public void getOne(RoutingContext routingContext) {
        final String id = getId(routingContext);
        if (id == null) {
            response.badRequest(routingContext, "Invalid ID");
            return;
        }

        Publishers.first(movies.find(findById(id)).first()).onSuccess(movie -> {
            if (movie == null) {
                response.notFound(routingContext, "Movie not found");
                return;
            }
            response.successful(routingContext, movie);
        }).onFailure(err -> {
            serverError(routingContext, "Database error", err);
        });
    }

    public void updateOne(RoutingContext routingContext) {
        final String id = getId(routingContext);
        if (id == null || routingContext.body().asString() == null) {
            response.badRequest(routingContext, "Missing ID or body");
            return;
        }

        final Movie movie = decode(routingContext);
        if (movie == null || reject(routingContext, movie)) {
            return;
        }
        movie.setId(id);

        // only the fields that were sent are changed, nothing else from the body reaches the database
        final Optional<Bson> update = movie.toUpdate();
        if (update.isEmpty()) {
            response.badRequest(routingContext, "Nothing to update");
            return;
        }

        Publishers.first(movies.updateOne(findById(id), update.get())).onSuccess(_ -> {
            response.successful(routingContext, movie);
        }).onFailure(err -> {
            serverError(routingContext, "Update failed", err);
        });
    }

    public void deleteOne(RoutingContext routingContext) {
        final String id = getId(routingContext);
        if (id == null) {
            response.badRequest(routingContext, "Invalid ID");
            return;
        }

        Publishers.first(movies.deleteOne(findById(id))).onSuccess(_ -> {
            routingContext.response().setStatusCode(HttpStatus.SC_NO_CONTENT).end();
        }).onFailure(err -> {
            serverError(routingContext, "Delete failed", err);
        });
    }

    /**
     * Keyset pagination on _id: GET ?limit=50&after=lastIdOfPreviousPage&name=prefix
     */
    public void getAll(RoutingContext routingContext) {
        final HttpServerRequest request = routingContext.request();

        final int limit;
        try {
            limit = parseLimit(request.getParam("limit"));
        } catch (IllegalArgumentException e) {
            response.badRequest(routingContext, "limit must be a number between 1 and " + MAX_LIMIT);
            return;
        }

        List<Bson> filters = new ArrayList<>();
        final String after = request.getParam("after");
        if (after != null && !after.isBlank()) {
            filters.add(Filters.gt("_id", after));
        }
        final String name = request.getParam("name");
        if (name != null && !name.isBlank()) {
            filters.add(Filters.regex("name", "^" + Pattern.quote(name)));
        }
        final Bson filter = filters.isEmpty() ? new BsonDocument() : Filters.and(filters);

        // one extra document tells whether there is a next page
        Publishers.all(movies.find(filter).sort(Sorts.ascending("_id")).limit(limit + 1)).onSuccess(found -> {
            response.successful(routingContext, toPage(found, limit));
        }).onFailure(err -> {
            serverError(routingContext, "Failed to retrieve movies", err);
        });
    }

    private MoviePage toPage(List<Movie> found, int limit) {
        if (found.size() <= limit) {
            return new MoviePage(found, null);
        }
        List<Movie> items = new ArrayList<>(found.subList(0, limit));
        return new MoviePage(items, items.get(limit - 1).getId());
    }

    private int parseLimit(String value) {
        if (value == null || value.isBlank()) {
            return DEFAULT_LIMIT;
        }
        int limit = Integer.parseInt(value.trim());
        if (limit < 1) {
            throw new IllegalArgumentException("limit must be positive");
        }
        return Math.min(limit, MAX_LIMIT);
    }

    /**
     * The body as a Movie, or null after answering 400 when it is not valid JSON.
     */
    private Movie decode(RoutingContext routingContext) {
        try {
            return Json.decodeValue(routingContext.body().asString(), Movie.class);
        } catch (RuntimeException e) {
            response.badRequest(routingContext, "Invalid JSON");
            return null;
        }
    }

    /**
     * True after answering 400 if the movie has invalid fields.
     */
    private boolean reject(RoutingContext routingContext, Movie movie) {
        Optional<String> problem = movie.validationError();
        problem.ifPresent(message -> response.badRequest(routingContext, message));
        return problem.isPresent();
    }

    /**
     * Details go to the log, the client only gets a generic message (driver errors can contain
     * host names, collection names and other internals).
     */
    private void serverError(RoutingContext routingContext, String what, Throwable err) {
        log.error(what, err);
        response.failed(routingContext, 500, what);
    }

    private Bson findById(String id) {
        return Filters.eq("_id", id);
    }

    protected String getId(RoutingContext routingContext) {
        return routingContext.request().getParam("id");
    }
}
