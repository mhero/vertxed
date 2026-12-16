package com.mac.rx.mongo;

import io.vertx.core.Future;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PublishersTest {

    @Test
    void firstReturnsTheElement() {
        Future<String> future = Publishers.first(TestPublishers.just(List.of("a")));

        assertTrue(future.succeeded());
        assertEquals("a", future.result());
    }

    @Test
    void firstOfEmptyIsNull() {
        Future<String> future = Publishers.first(TestPublishers.empty());

        assertTrue(future.succeeded());
        assertNull(future.result());
    }

    @Test
    void firstFailsOnError() {
        Future<String> future = Publishers.first(TestPublishers.error(new IllegalStateException("boom")));

        assertTrue(future.failed());
        assertEquals("boom", future.cause().getMessage());
    }

    @Test
    void allCollectsInOrder() {
        Future<List<String>> future = Publishers.all(TestPublishers.just(List.of("a", "b", "c")));

        assertTrue(future.succeeded());
        assertEquals(List.of("a", "b", "c"), future.result());
    }

    @Test
    void allOfEmptyIsEmptyList() {
        Future<List<String>> future = Publishers.all(TestPublishers.empty());

        assertTrue(future.succeeded());
        assertTrue(future.result().isEmpty());
    }

    @Test
    void allFailsOnError() {
        Future<List<String>> future = Publishers.all(TestPublishers.error(new IllegalStateException("boom")));

        assertTrue(future.failed());
    }
}
