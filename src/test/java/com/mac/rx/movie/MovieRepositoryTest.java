package com.mac.rx.movie;

import com.mongodb.client.result.DeleteResult;
import com.mongodb.client.result.InsertOneResult;
import com.mongodb.client.result.UpdateResult;
import com.mongodb.reactivestreams.client.FindPublisher;
import com.mongodb.reactivestreams.client.MongoCollection;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RequestBody;
import io.vertx.ext.web.RoutingContext;
import org.bson.conversions.Bson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static com.mac.rx.mongo.TestPublishers.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MovieRepositoryTest {

    @Mock
    private MongoCollection<Movie> movies;
    @Mock
    private RoutingContext routingContext;
    @Mock
    private HttpServerResponse httpServerResponse;
    @Mock
    private HttpServerRequest httpServerRequest;
    @Mock
    private RequestBody requestBody;

    private MovieRepository movieRepository;

    @BeforeEach
    void setUp() {
        movieRepository = new MovieRepository(movies);
        when(routingContext.response()).thenReturn(httpServerResponse);
        when(httpServerResponse.setStatusCode(anyInt())).thenReturn(httpServerResponse);
        when(httpServerResponse.putHeader(any(CharSequence.class), anyString())).thenReturn(httpServerResponse);
        when(routingContext.body()).thenReturn(requestBody);
        when(routingContext.request()).thenReturn(httpServerRequest);
    }

    @Test
    void testAddOne() {
        JsonObject movieJson = new JsonObject().put("name", "The Godfather").put("rate", "9.2");
        when(requestBody.asString()).thenReturn(movieJson.encode());
        when(movies.insertOne(any(Movie.class))).thenReturn(just(List.of(InsertOneResult.unacknowledged())));

        movieRepository.addOne(routingContext);

        verify(httpServerResponse).setStatusCode(200);
    }

    @Test
    void testAddOneIgnoresTheIdFromTheClient() {
        JsonObject movieJson = new JsonObject().put("id", "chosen-by-client").put("name", "The Godfather").put("rate", "9.2");
        when(requestBody.asString()).thenReturn(movieJson.encode());
        when(movies.insertOne(any(Movie.class))).thenReturn(just(List.of(InsertOneResult.unacknowledged())));

        movieRepository.addOne(routingContext);

        ArgumentCaptor<Movie> inserted = ArgumentCaptor.forClass(Movie.class);
        verify(movies).insertOne(inserted.capture());
        assertTrue(inserted.getValue().getId().matches("[0-9a-f]{24}"));
    }

    @Test
    void testAddOneInvalidJson() {
        when(requestBody.asString()).thenReturn("{not json");

        movieRepository.addOne(routingContext);

        verify(httpServerResponse).setStatusCode(400);
        verify(movies, never()).insertOne(any(Movie.class));
    }

    @Test
    void testAddOneWithoutName() {
        when(requestBody.asString()).thenReturn(new JsonObject().put("rate", "9.2").encode());

        movieRepository.addOne(routingContext);

        verify(httpServerResponse).setStatusCode(400);
        verify(movies, never()).insertOne(any(Movie.class));
    }

    @Test
    void testAddOneWithTooLongName() {
        when(requestBody.asString()).thenReturn(new JsonObject().put("name", "x".repeat(10_000)).encode());

        movieRepository.addOne(routingContext);

        verify(httpServerResponse).setStatusCode(400);
        verify(movies, never()).insertOne(any(Movie.class));
    }

    @Test
    void testUpdateOneInvalidJson() {
        when(httpServerRequest.getParam("id")).thenReturn("abc123");
        when(requestBody.asString()).thenReturn("{not json");

        movieRepository.updateOne(routingContext);

        verify(httpServerResponse).setStatusCode(400);
    }

    @Test
    void testServerErrorsDoNotLeakDriverDetails() {
        when(requestBody.asString()).thenReturn(new JsonObject().put("name", "The Godfather").encode());
        when(movies.insertOne(any(Movie.class)))
                .thenReturn(error(new RuntimeException("connect to mongodb://root:secret@pe-mongodb failed")));

        movieRepository.addOne(routingContext);

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(httpServerResponse).end(body.capture());
        assertFalse(body.getValue().contains("secret"));
        assertFalse(body.getValue().contains("pe-mongodb"));
    }

    @Test
    void testAddOneFailure() {
        JsonObject movieJson = new JsonObject().put("name", "The Godfather").put("rate", "9.2");
        when(requestBody.asString()).thenReturn(movieJson.encode());
        when(movies.insertOne(any(Movie.class))).thenReturn(error(new RuntimeException("DB error")));

        movieRepository.addOne(routingContext);

        verify(httpServerResponse).setStatusCode(500);
    }

    @Test
    void testGetAll() {
        List<Movie> results = List.of(
                new Movie("1", "The Godfather", "9.2"),
                new Movie("2", "The Shawshank Redemption", "9.3")
        );
        FindPublisher<Movie> found = find(just(results));
        when(movies.find(any(Bson.class))).thenReturn(found);

        movieRepository.getAll(routingContext);

        verify(httpServerResponse).setStatusCode(200);
    }

    @Test
    void testGetAllLastPageHasNoCursor() {
        List<Movie> results = List.of(new Movie("1", "The Godfather", "9.2"));
        FindPublisher<Movie> found = find(just(results));
        when(movies.find(any(Bson.class))).thenReturn(found);

        movieRepository.getAll(routingContext);

        JsonObject page = capturedBody();
        assertEquals(1, page.getJsonArray("items").size());
        assertNull(page.getString("nextCursor"));
    }

    @Test
    void testGetAllReturnsCursorWhenThereIsMore() {
        when(httpServerRequest.getParam("limit")).thenReturn("2");
        // the repository asks for limit + 1 documents, the extra one only signals another page
        List<Movie> results = List.of(
                new Movie("1", "A", "1"), new Movie("2", "B", "2"), new Movie("3", "C", "3"));
        FindPublisher<Movie> found = find(just(results));
        when(movies.find(any(Bson.class))).thenReturn(found);

        movieRepository.getAll(routingContext);

        JsonObject page = capturedBody();
        assertEquals(2, page.getJsonArray("items").size());
        assertEquals("2", page.getString("nextCursor"));
        verify(found).limit(3);
    }

    @Test
    void testGetAllClampsLimit() {
        when(httpServerRequest.getParam("limit")).thenReturn("100000");
        FindPublisher<Movie> found = find(empty());
        when(movies.find(any(Bson.class))).thenReturn(found);

        movieRepository.getAll(routingContext);

        verify(found).limit(MovieRepository.MAX_LIMIT + 1);
    }

    @Test
    void testGetAllInvalidLimit() {
        when(httpServerRequest.getParam("limit")).thenReturn("abc");

        movieRepository.getAll(routingContext);

        verify(httpServerResponse).setStatusCode(400);
        verify(movies, never()).find(any(Bson.class));
    }

    @Test
    void testGetAllZeroLimit() {
        when(httpServerRequest.getParam("limit")).thenReturn("0");

        movieRepository.getAll(routingContext);

        verify(httpServerResponse).setStatusCode(400);
    }

    private JsonObject capturedBody() {
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(httpServerResponse).end(body.capture());
        return new JsonObject(body.getValue());
    }

    @Test
    void testGetAllFailure() {
        FindPublisher<Movie> found = find(error(new RuntimeException("DB error")));
        when(movies.find(any(Bson.class))).thenReturn(found);

        movieRepository.getAll(routingContext);

        verify(httpServerResponse).setStatusCode(500);
    }

    @Test
    void testGetOne() {
        Movie result = new Movie("abc123", "The Godfather", "9.2");
        when(httpServerRequest.getParam("id")).thenReturn("abc123");
        FindPublisher<Movie> found = find(just(List.of(result)));
        when(movies.find(any(Bson.class))).thenReturn(found);

        movieRepository.getOne(routingContext);

        verify(httpServerResponse).setStatusCode(200);
    }

    @Test
    void testGetOneNotFound() {
        when(httpServerRequest.getParam("id")).thenReturn("abc123");
        FindPublisher<Movie> found = find(empty());
        when(movies.find(any(Bson.class))).thenReturn(found);

        movieRepository.getOne(routingContext);

        verify(httpServerResponse).setStatusCode(404);
    }

    @Test
    void testGetOneFailure() {
        when(httpServerRequest.getParam("id")).thenReturn("abc123");
        FindPublisher<Movie> found = find(error(new RuntimeException("DB error")));
        when(movies.find(any(Bson.class))).thenReturn(found);

        movieRepository.getOne(routingContext);

        verify(httpServerResponse).setStatusCode(500);
    }

    @Test
    void testGetOneNullId() {
        when(httpServerRequest.getParam("id")).thenReturn(null);

        movieRepository.getOne(routingContext);

        verify(httpServerResponse).setStatusCode(400);
    }

    @Test
    void testUpdateOne() {
        JsonObject body = new JsonObject().put("name", "The Godfather II").put("rate", "9.0");
        when(httpServerRequest.getParam("id")).thenReturn("abc123");
        when(routingContext.body().asString()).thenReturn(body.encode());
        when(movies.updateOne(any(Bson.class), any(Bson.class)))
                .thenReturn(just(List.of(UpdateResult.unacknowledged())));

        movieRepository.updateOne(routingContext);

        verify(httpServerResponse).setStatusCode(200);
    }

    @Test
    void testUpdateOneFailure() {
        JsonObject body = new JsonObject().put("name", "The Godfather II").put("rate", "9.0");
        when(httpServerRequest.getParam("id")).thenReturn("abc123");
        when(routingContext.body().asString()).thenReturn(body.encode());
        when(movies.updateOne(any(Bson.class), any(Bson.class)))
                .thenReturn(error(new RuntimeException("DB error")));

        movieRepository.updateOne(routingContext);

        verify(httpServerResponse).setStatusCode(500);
    }

    @Test
    void testUpdateOneWithEmptyBody() {
        when(httpServerRequest.getParam("id")).thenReturn("abc123");
        when(routingContext.body().asString()).thenReturn(new JsonObject().encode());

        movieRepository.updateOne(routingContext);

        verify(httpServerResponse).setStatusCode(400);
        verify(movies, never()).updateOne(any(Bson.class), any(Bson.class));
    }

    @Test
    void testDeleteOne() {
        when(httpServerRequest.getParam("id")).thenReturn("abc123");
        when(movies.deleteOne(any(Bson.class)))
                .thenReturn(just(List.of(DeleteResult.unacknowledged())));

        movieRepository.deleteOne(routingContext);

        verify(httpServerResponse).setStatusCode(204);
    }

    @Test
    void testDeleteOneFailure() {
        when(httpServerRequest.getParam("id")).thenReturn("abc123");
        when(movies.deleteOne(any(Bson.class)))
                .thenReturn(error(new RuntimeException("DB error")));

        movieRepository.deleteOne(routingContext);

        verify(httpServerResponse).setStatusCode(500);
    }

    @Test
    void testDeleteOneNullId() {
        when(httpServerRequest.getParam("id")).thenReturn(null);

        movieRepository.deleteOne(routingContext);

        verify(httpServerResponse).setStatusCode(400);
    }
}