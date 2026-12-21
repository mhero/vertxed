package com.mac.rx.movie;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MovieTest {

    @Test
    void testConstructorWithNameAndRate() {
        Movie movie = new Movie("The Godfather", "9.2");

        assertEquals("The Godfather", movie.getName());
        assertEquals("9.2", movie.getRate());
        assertEquals("", movie.getId());
    }

    @Test
    void testConstructorWithIdNameAndRate() {
        Movie movie = new Movie("abc123", "The Godfather", "9.2");

        assertEquals("abc123", movie.getId());
        assertEquals("The Godfather", movie.getName());
        assertEquals("9.2", movie.getRate());
    }

    @Test
    void testEmptyConstructor() {
        Movie movie = new Movie();

        assertEquals("", movie.getId());
        assertNull(movie.getName());
        assertNull(movie.getRate());
    }

    @Test
    void testSetters() {
        Movie movie = new Movie();
        movie.setName("The Godfather");
        movie.setId("abc123");
        movie.setRate("9.2");

        assertEquals("The Godfather", movie.getName());
        assertEquals("abc123", movie.getId());
        assertEquals("9.2", movie.getRate());
    }

    @Test
    void testToUpdateWithBothFields() {
        assertTrue(new Movie("The Godfather", "9.2").toUpdate().isPresent());
    }

    @Test
    void testToUpdateWithOneField() {
        Movie movie = new Movie();
        movie.setRate("9.2");

        assertTrue(movie.toUpdate().isPresent());
    }

    @Test
    void testToUpdateWithNoFields() {
        assertTrue(new Movie().toUpdate().isEmpty());
    }

    @Test
    void testValidationAcceptsNormalValues() {
        assertTrue(new Movie("The Godfather", "9.2").validationError().isEmpty());
        assertTrue(new Movie().validationError().isEmpty());
    }

    @Test
    void testValidationRejectsLongName() {
        Movie movie = new Movie("x".repeat(Movie.MAX_NAME_LENGTH + 1), "9.2");

        assertTrue(movie.validationError().isPresent());
    }

    @Test
    void testValidationRejectsLongRate() {
        Movie movie = new Movie("The Godfather", "9".repeat(Movie.MAX_RATE_LENGTH + 1));

        assertTrue(movie.validationError().isPresent());
    }
}
