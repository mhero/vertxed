package com.mac.rx.movie;

import com.mongodb.reactivestreams.client.FindPublisher;
import com.mongodb.reactivestreams.client.MongoCollection;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.core.json.Json;
import io.vertx.ext.web.RoutingContext;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MovieExporterTest {

    @Mock
    private MongoCollection<Movie> movies;
    @Mock
    private RoutingContext routingContext;
    @Mock
    private HttpServerResponse httpServerResponse;

    private MovieExporter movieExporter;

    @BeforeEach
    void setUp() {
        movieExporter = new MovieExporter(movies);
        when(routingContext.response()).thenReturn(httpServerResponse);
        when(httpServerResponse.setStatusCode(anyInt())).thenReturn(httpServerResponse);
        when(httpServerResponse.setChunked(anyBoolean())).thenReturn(httpServerResponse);
        when(httpServerResponse.putHeader(any(CharSequence.class), any(CharSequence.class))).thenReturn(httpServerResponse);
        when(httpServerResponse.closeHandler(any())).thenReturn(httpServerResponse);
    }

    @Test
    void testStreamsOneJsonLinePerMovie() {
        Movie first = new Movie("1", "The Godfather", "9.2");
        Movie second = new Movie("2", "The Shawshank Redemption", "9.3");
        FindPublisher<Movie> found = find(just(List.of(first, second)));
        when(movies.find()).thenReturn(found);

        movieExporter.handle(routingContext);

        ArgumentCaptor<String> lines = ArgumentCaptor.forClass(String.class);
        verify(httpServerResponse, times(2)).write(lines.capture());
        assertEquals(Json.encode(first) + "\n", lines.getAllValues().get(0));
        assertEquals(Json.encode(second) + "\n", lines.getAllValues().get(1));
        verify(httpServerResponse).setChunked(true);
        verify(httpServerResponse).end();
    }

    @Test
    void testEmptyCollectionIsAnEmptyBody() {
        FindPublisher<Movie> found = find(empty());
        when(movies.find()).thenReturn(found);

        movieExporter.handle(routingContext);

        verify(httpServerResponse, never()).write(anyString());
        verify(httpServerResponse).end();
    }

    @Test
    void testFailureBeforeAnyDataIsAServerError() {
        FindPublisher<Movie> found = find(error(new RuntimeException("DB error")));
        when(movies.find()).thenReturn(found);
        when(httpServerResponse.headWritten()).thenReturn(false);

        movieExporter.handle(routingContext);

        verify(httpServerResponse).setStatusCode(500);
    }

    @Test
    void testFailureAfterDataAbortsTheResponse() {
        FindPublisher<Movie> found = find(error(new RuntimeException("DB error")));
        when(movies.find()).thenReturn(found);
        when(httpServerResponse.headWritten()).thenReturn(true);

        movieExporter.handle(routingContext);

        verify(httpServerResponse).reset();
        verify(httpServerResponse, never()).setStatusCode(500);
    }

    @Test
    void testTooManyConcurrentExports() {
        // never completes, so it keeps its slot
        FindPublisher<Movie> found = find(subscriber -> { });
        when(movies.find()).thenReturn(found);
        MovieExporter limited = new MovieExporter(movies, 1);

        limited.handle(routingContext);
        limited.handle(routingContext);

        verify(httpServerResponse).setStatusCode(429);
    }

    @Test
    void testSlotIsFreedWhenTheExportEnds() {
        FindPublisher<Movie> found = find(empty());
        when(movies.find()).thenReturn(found);
        MovieExporter limited = new MovieExporter(movies, 1);

        limited.handle(routingContext);
        limited.handle(routingContext);

        verify(httpServerResponse, never()).setStatusCode(429);
        verify(httpServerResponse, times(2)).end();
    }

    @Test
    void testFailureDoesNotLeakDriverDetails() {
        FindPublisher<Movie> found = find(error(new RuntimeException("connect to mongodb://root:secret@pe-mongodb failed")));
        when(movies.find()).thenReturn(found);

        movieExporter.handle(routingContext);

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(httpServerResponse).end(body.capture());
        assertFalse(body.getValue().contains("secret"));
    }
}
