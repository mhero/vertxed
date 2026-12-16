package com.mac.rx.movie;

import com.mac.rx.mongo.Publishers;
import com.mongodb.reactivestreams.client.MongoCollection;
import io.vertx.core.Future;
import org.bson.types.ObjectId;

import java.util.List;

public class MovieFixture {

    public static Future<Void> createMovie(MongoCollection<Movie> movies) {
        Movie shawshank = new Movie(new ObjectId().toHexString(), "The Shawshank Redemption", "9.3");
        Movie godfather = new Movie(new ObjectId().toHexString(), "The Godfather", "9.2");

        return Publishers.first(movies.countDocuments()).compose(count -> {
            if (count == null || count == 0) {
                return Publishers.first(movies.insertMany(List.of(shawshank, godfather))).mapEmpty();
            }
            return Future.succeededFuture();
        });
    }
}
