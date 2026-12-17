package com.mac.rx.mongo;

import io.vertx.core.Context;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.Vertx;
import org.reactivestreams.Publisher;
import org.reactivestreams.Subscriber;
import org.reactivestreams.Subscription;

import java.util.ArrayList;
import java.util.List;

/**
 * Bridges the MongoDB reactive streams driver to Vert.x futures.
 * The driver calls back on its own threads, so results are handed back to the Vert.x context
 * the call was made from, which keeps handlers on the event loop like before.
 */
public final class Publishers {

    private Publishers() {
    }

    /**
     * The single element of the publisher, or null if it completes empty.
     */
    public static <T> Future<T> first(Publisher<T> publisher) {
        return collect(publisher, new Collector<T, T>() {
            private T value;

            @Override
            void add(T item) {
                if (value == null) {
                    value = item;
                }
            }

            @Override
            T result() {
                return value;
            }
        });
    }

    /**
     * Every element of the publisher, in order.
     */
    public static <T> Future<List<T>> all(Publisher<T> publisher) {
        return collect(publisher, new Collector<T, List<T>>() {
            private final List<T> items = new ArrayList<>();

            @Override
            void add(T item) {
                items.add(item);
            }

            @Override
            List<T> result() {
                return items;
            }
        });
    }

    private abstract static class Collector<T, R> {
        abstract void add(T item);

        abstract R result();
    }

    private static <T, R> Future<R> collect(Publisher<T> publisher, Collector<T, R> collector) {
        final Context context = Vertx.currentContext();
        final Promise<R> promise = Promise.promise();

        publisher.subscribe(new Subscriber<T>() {
            @Override
            public void onSubscribe(Subscription subscription) {
                subscription.request(Long.MAX_VALUE);
            }

            @Override
            public void onNext(T item) {
                collector.add(item);
            }

            @Override
            public void onError(Throwable error) {
                onContext(context, () -> promise.tryFail(error));
            }

            @Override
            public void onComplete() {
                onContext(context, () -> promise.tryComplete(collector.result()));
            }
        });

        return promise.future();
    }

    /**
     * Runs the task on the given Vert.x context, or right away when there is no context (e.g. in unit tests).
     * The driver signals on its own threads, so anything touching Vert.x objects should go through here.
     */
    public static void onContext(Context context, Runnable task) {
        if (context != null) {
            context.runOnContext(_ -> task.run());
        } else {
            task.run();
        }
    }
}
