package com.mac.rx.movie;

import java.util.List;

/**
 * One page of movies. nextCursor is the id to send as "after" for the next page, null on the last page.
 */
public class MoviePage {

    private final List<Movie> items;
    private final String nextCursor;

    public MoviePage(List<Movie> items, String nextCursor) {
        this.items = items;
        this.nextCursor = nextCursor;
    }

    public List<Movie> getItems() {
        return items;
    }

    public String getNextCursor() {
        return nextCursor;
    }
}
