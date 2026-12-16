package com.mac.rx.movie;

import com.mac.rx.mongo.Publishers;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import com.mongodb.reactivestreams.client.MongoCollection;
import io.vertx.core.json.Json;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;
import org.apache.http.HttpStatus;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;

import java.util.ArrayList;
import java.util.List;

/**
 * @author marco
 */
public class MovieRepository {

    public static final String COLLECTION = "movies";
    private final MongoCollection<Movie> movies;
    private final Response response;

    public MovieRepository(MongoCollection<Movie> movies) {
        this.movies = movies;
        this.response = new Response();
    }

    public void addOne(RoutingContext routingContext) {
        final Movie movie = Json.decodeValue(routingContext.body().asString(), Movie.class);
        if (movie.getId() == null || movie.getId().isEmpty()) {
            // ids stay hex strings, same as before, so existing documents keep working
            movie.setId(new ObjectId().toHexString());
        }

        Publishers.first(movies.insertOne(movie)).onSuccess(_ -> {
            response.successful(routingContext, movie);
        }).onFailure(err -> {
            response.failed(routingContext, 500, "Failed to insert movie: " + err.getMessage());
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
            response.failed(routingContext, 500, "Database error: " + err.getMessage());
        });
    }

    public void updateOne(RoutingContext routingContext) {
        final String id = getId(routingContext);
        final JsonObject json = routingContext.body().asJsonObject();

        if (id == null || json == null) {
            response.badRequest(routingContext, "Missing ID or body");
            return;
        }

        Movie movie = new Movie(id, json.getString("name"), json.getString("rate"));

        // only the fields that were sent are changed, nothing else from the body reaches the database
        List<Bson> changes = new ArrayList<>();
        if (json.containsKey("name")) {
            changes.add(Updates.set("name", movie.getName()));
        }
        if (json.containsKey("rate")) {
            changes.add(Updates.set("rate", movie.getRate()));
        }
        if (changes.isEmpty()) {
            response.badRequest(routingContext, "Nothing to update");
            return;
        }

        Publishers.first(movies.updateOne(findById(id), Updates.combine(changes))).onSuccess(_ -> {
            response.successful(routingContext, movie);
        }).onFailure(err -> {
            response.failed(routingContext, 500, "Update failed: " + err.getMessage());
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
            response.failed(routingContext, 500, "Delete failed: " + err.getMessage());
        });
    }

    public void getAll(RoutingContext routingContext) {
        Publishers.all(movies.find()).onSuccess(result -> {
            response.successful(routingContext, result);
        }).onFailure(err -> {
            response.failed(routingContext, 500, "Failed to retrieve movies: " + err.getMessage());
        });
    }

    private Bson findById(String id) {
        return Filters.eq("_id", id);
    }

    protected String getId(RoutingContext routingContext) {
        return routingContext.request().getParam("id");
    }
}
