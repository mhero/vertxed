package com.mac.rx.auth;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordHasherTest {

    @Test
    void hashThenVerifyCorrectPassword() {
        String hashed = PasswordHasher.hash("secret");

        assertTrue(PasswordHasher.verify("secret", hashed));
    }

    @Test
    void verifyWrongPassword() {
        String hashed = PasswordHasher.hash("secret");

        assertFalse(PasswordHasher.verify("wrongpassword", hashed));
    }

    @Test
    void verifyEmptyPassword() {
        String hashed = PasswordHasher.hash("secret");

        assertFalse(PasswordHasher.verify("", hashed));
    }

    @Test
    void hashIsSalted() {
        assertNotEquals(PasswordHasher.hash("secret"), PasswordHasher.hash("secret"));
    }
}
