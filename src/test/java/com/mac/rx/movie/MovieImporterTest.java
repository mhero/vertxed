package com.mac.rx.movie;

import com.mongodb.client.model.InsertManyOptions;
import com.mongodb.client.result.InsertManyResult;
import com.mongodb.reactivestreams.client.MongoCollection;
import io.vertx.core.Handler;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static com.mac.rx.mongo.TestPublishers.error;
import static com.mac.rx.mongo.TestPublishers.just;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MovieImporterTest {

    @Mock
    private MongoCollection<Movie> movies;
    @Mock
    private RoutingContext routingContext;
    @Mock
    private HttpServerRequest request;
    @Mock
    private HttpServerResponse httpServerResponse;
    @Captor
    private ArgumentCaptor<Handler<Buffer>> dataHandler;
    @Captor
    private ArgumentCaptor<Handler<Void>> endHandler;
    @Captor
    private ArgumentCaptor<List<Movie>> inserted;

    @BeforeEach
    void setUp() {
        when(routingContext.request()).thenReturn(request);
        when(routingContext.response()).thenReturn(httpServerResponse);
        when(request.handler(any())).thenReturn(request);
        when(request.endHandler(any())).thenReturn(request);
        when(request.exceptionHandler(any())).thenReturn(request);
        when(httpServerResponse.setStatusCode(anyInt())).thenReturn(httpServerResponse);
        when(httpServerResponse.putHeader(any(CharSequence.class), any(CharSequence.class))).thenReturn(httpServerResponse);
        when(movies.insertMany(anyList(), any(InsertManyOptions.class)))
                .thenReturn(just(List.of(InsertManyResult.unacknowledged())));
    }

    private void start(MovieImporter importer) {
        importer.handle(routingContext);
        verify(request).handler(dataHandler.capture());
        verify(request).endHandler(endHandler.capture());
    }

    private void feed(String text) {
        dataHandler.getValue().handle(Buffer.buffer(text));
    }

    private void finish() {
        endHandler.getValue().handle(null);
    }

    private JsonObject summary() {
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(httpServerResponse).end(body.capture());
        return new JsonObject(body.getValue());
    }

    @Test
    void testImportsValidLinesAndCountsTheRest() {
        start(new MovieImporter(movies));

        // last line has no trailing newline, the middle one is not a movie
        feed("{\"name\":\"A\",\"rate\":\"1\"}\nnot json\n{\"name\":\"B\",\"rate\":\"2\"}");
        finish();

        verify(movies).insertMany(inserted.capture(), any(InsertManyOptions.class));
        assertEquals(2, inserted.getValue().size());
        assertFalse(inserted.getValue().get(0).getId().isEmpty());

        JsonObject summary = summary();
        assertEquals(2, summary.getLong("imported"));
        assertEquals(1, summary.getLong("rejected"));
        assertEquals(1, summary.getJsonArray("errors").size());
        verify(httpServerResponse).setStatusCode(200);
    }

    @Test
    void testLineSplitAcrossChunksAndWindowsLineEndings() {
        start(new MovieImporter(movies));

        feed("{\"name\":\"A\",\"ra");
        feed("te\":\"1\"}\r\n\r\n");
        finish();

        assertEquals(1, summary().getLong("imported"));
    }

    @Test
    void testRejectsMoviesWithoutName() {
        start(new MovieImporter(movies));

        feed("{\"rate\":\"1\"}\n");
        finish();

        JsonObject summary = summary();
        assertEquals(0, summary.getLong("imported"));
        assertEquals(1, summary.getLong("rejected"));
        verify(movies, never()).insertMany(anyList(), any(InsertManyOptions.class));
    }

    @Test
    void testWritesInBatchesAndPausesTheRequestWhileWriting() {
        start(new MovieImporter(movies, 2, 1024, 1024 * 1024));

        feed("{\"name\":\"A\"}\n{\"name\":\"B\"}\n{\"name\":\"C\"}\n");
        // first batch is already written while the upload is still going
        verify(movies, times(1)).insertMany(anyList(), any(InsertManyOptions.class));
        verify(request, atLeastOnce()).pause();
        finish();

        verify(movies, times(2)).insertMany(anyList(), any(InsertManyOptions.class));
        assertEquals(3, summary().getLong("imported"));
    }

    @Test
    void testDatabaseFailureStopsTheImport() {
        when(movies.insertMany(anyList(), any(InsertManyOptions.class))).thenReturn(error(new RuntimeException("DB error")));
        start(new MovieImporter(movies, 1, 1024, 1024 * 1024));

        feed("{\"name\":\"A\"}\n{\"name\":\"B\"}\n");

        verify(httpServerResponse).setStatusCode(500);
        verify(movies, times(1)).insertMany(anyList(), any(InsertManyOptions.class));
    }

    @Test
    void testLineLongerThanLimitIsRejected() {
        start(new MovieImporter(movies, 10, 5, 1024));

        feed("abcdefghij");

        verify(httpServerResponse).setStatusCode(400);
        verify(movies, never()).insertMany(anyList(), any(InsertManyOptions.class));
    }

    @Test
    void testBodyLargerThanLimitIsRejected() {
        start(new MovieImporter(movies, 10, 1024, 5));

        feed("{\"name\":\"A\"}\n");

        verify(httpServerResponse).setStatusCode(413);
    }

    @Test
    void testRejectsIdsThatAreNotObjectIds() {
        start(new MovieImporter(movies));

        feed("{\"id\":\"not-an-id\",\"name\":\"A\"}\n{\"id\":\"5ca4f682358fa940d6ddcb3a\",\"name\":\"B\"}\n");
        finish();

        JsonObject summary = summary();
        assertEquals(1, summary.getLong("imported"));
        assertEquals(1, summary.getLong("rejected"));
    }

    @Test
    void testRejectsTooLongName() {
        start(new MovieImporter(movies));

        feed(new JsonObject().put("name", "x".repeat(Movie.MAX_NAME_LENGTH + 1)).encode() + "\n");
        finish();

        assertEquals(1, summary().getLong("rejected"));
    }

    @Test
    void testDatabaseFailureDoesNotLeakDriverDetails() {
        when(movies.insertMany(anyList(), any(InsertManyOptions.class)))
                .thenReturn(error(new RuntimeException("connect to mongodb://root:secret@pe-mongodb failed")));
        start(new MovieImporter(movies, 1, 1024, 1024 * 1024));

        feed("{\"name\":\"A\"}\n");

        String body = summary().toString();
        assertFalse(body.contains("secret"));
        assertFalse(body.contains("pe-mongodb"));
    }

    @Test
    void testTooManyConcurrentImports() {
        MovieImporter importer = new MovieImporter(movies, 10, 1024, 1024 * 1024, 1);

        importer.handle(routingContext);
        importer.handle(routingContext);

        verify(httpServerResponse).setStatusCode(429);
        verify(request, times(1)).handler(any());
    }

    @Test
    void testSlotIsFreedWhenTheImportEnds() {
        MovieImporter importer = new MovieImporter(movies, 10, 1024, 1024 * 1024, 1);
        start(importer);
        feed("{\"name\":\"A\"}\n");
        finish();

        importer.handle(routingContext);

        verify(httpServerResponse, never()).setStatusCode(429);
        verify(request, times(2)).handler(any());
    }
}
