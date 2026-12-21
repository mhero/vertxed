package com.mac.rx.movie;

import com.mongodb.client.model.Updates;
import org.bson.conversions.Bson;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class Movie {

    private static final String NAME = "name";
    private static final String RATE = "rate";
    static final int MAX_NAME_LENGTH = 200;
    static final int MAX_RATE_LENGTH = 20;

    private String id;

    private String name;

    private String rate;

    public Movie(String name, String rate) {
        this.name = name;
        this.rate = rate;
        this.id = "";
    }

    public Movie() {
        this.id = "";
    }

    public Movie(String id, String name, String rate) {
        this.id = id;
        this.name = name;
        this.rate = rate;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getRate() {
        return rate;
    }

    public void setRate(String rate) {
        this.rate = rate;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    /**
     * A partial update with the fields that are set (not null), empty if there is nothing to change.
     */
    public Optional<Bson> toUpdate() {
        List<Bson> changes = new ArrayList<>();
        if (name != null) {
            changes.add(Updates.set(NAME, name));
        }
        if (rate != null) {
            changes.add(Updates.set(RATE, rate));
        }
        return changes.isEmpty() ? Optional.empty() : Optional.of(Updates.combine(changes));
    }

    /**
     * What is wrong with the fields that are set, empty if they are fine. Requests are
     * capped at 1 MB, this stops one movie from using all of it.
     */
    public Optional<String> validationError() {
        if (name != null && name.length() > MAX_NAME_LENGTH) {
            return Optional.of("name is longer than " + MAX_NAME_LENGTH + " characters");
        }
        if (rate != null && rate.length() > MAX_RATE_LENGTH) {
            return Optional.of("rate is longer than " + MAX_RATE_LENGTH + " characters");
        }
        return Optional.empty();
    }
}
