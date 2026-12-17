package com.mac.rx.mongo;

import com.mongodb.reactivestreams.client.FindPublisher;
import org.reactivestreams.Publisher;
import org.reactivestreams.Subscription;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tiny synchronous publishers for tests, so the driver types can be stubbed without a database.
 */
public final class TestPublishers {

    private TestPublishers() {
    }

    public static <T> Publisher<T> just(List<T> items) {
        return subscriber -> subscriber.onSubscribe(new Subscription() {
            private boolean done;

            @Override
            public void request(long n) {
                if (done) {
                    return;
                }
                done = true;
                items.forEach(subscriber::onNext);
                subscriber.onComplete();
            }

            @Override
            public void cancel() {
                done = true;
            }
        });
    }

    public static <T> Publisher<T> empty() {
        return just(List.of());
    }

    public static <T> Publisher<T> error(Throwable error) {
        return subscriber -> subscriber.onSubscribe(new Subscription() {
            @Override
            public void request(long n) {
                subscriber.onError(error);
            }

            @Override
            public void cancel() {
            }
        });
    }

    /**
     * A FindPublisher that emits what the source emits, and whose first() does the same.
     */
    @SuppressWarnings("unchecked")
    public static <T> FindPublisher<T> find(Publisher<T> source) {
        FindPublisher<T> find = mock(FindPublisher.class);
        doAnswer(invocation -> {
            source.subscribe(invocation.getArgument(0));
            return null;
        }).when(find).subscribe(any());
        when(find.first()).thenReturn(source);
        when(find.sort(any())).thenReturn(find);
        when(find.limit(anyInt())).thenReturn(find);
        when(find.batchSize(anyInt())).thenReturn(find);
        return find;
    }
}
