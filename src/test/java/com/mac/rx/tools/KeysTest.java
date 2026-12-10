package com.mac.rx.tools;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeysTest {

    @TempDir
    Path tempDir;

    @Test
    void generatesKeystoreWithHmacKey() throws Exception {
        Path file = tempDir.resolve("keystore.jceks");
        char[] password = "testpassword".toCharArray();

        Keys.generate(file, password);

        KeyStore ks = KeyStore.getInstance("jceks");
        try (InputStream in = Files.newInputStream(file)) {
            ks.load(in, password);
        }
        assertNotNull(ks.getKey(Keys.ALIAS, password));
        assertEquals("HmacSHA256", ks.getKey(Keys.ALIAS, password).getAlgorithm());
    }

    @Test
    void ensureKeepsExistingKeystore() throws Exception {
        Path file = tempDir.resolve("keystore.jceks");
        char[] password = "testpassword".toCharArray();

        assertTrue(Keys.ensure(file, password));
        byte[] first = Files.readAllBytes(file);

        assertFalse(Keys.ensure(file, password));
        assertArrayEquals(first, Files.readAllBytes(file));
    }

    @Test
    void ensureRegeneratesWhenPasswordDoesNotMatch() throws Exception {
        Path file = tempDir.resolve("keystore.jceks");
        Keys.generate(file, "oldpassword".toCharArray());
        char[] newPassword = "newpassword".toCharArray();

        assertTrue(Keys.ensure(file, newPassword));

        KeyStore ks = KeyStore.getInstance("jceks");
        try (InputStream in = Files.newInputStream(file)) {
            ks.load(in, newPassword);
        }
        assertNotNull(ks.getKey(Keys.ALIAS, newPassword));
    }
}
