package com.mac.rx.tools;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.KeyStore;

/**
 * Makes sure the JWT keystore exists: a JCEKS store holding one HMAC key under the alias HS256,
 * which is what the JWT auth provider looks for by default.
 * An existing file is kept if it opens with the configured password, otherwise it is regenerated.
 * Password and path come from the first argument / KEYSTORE_PASSWORD (required) and KEYSTORE_PATH.
 */
public class Keys {

    static final String ALIAS = "HS256";

    public static void main(String[] args) {
        String password = args.length > 0 ? args[0] : env("KEYSTORE_PASSWORD", null);
        if (password == null) {
            // no built-in default password, a keystore everyone can open protects nothing
            System.err.println("KEYSTORE_PASSWORD is not set");
            System.exit(1);
        }
        Path path = Path.of(env("KEYSTORE_PATH", "keystore.jceks"));

        try {
            boolean created = ensure(path, password.toCharArray());
            System.out.println(created ? "Keystore generated at " + path : "Keystore already present at " + path);
        } catch (GeneralSecurityException | IOException e) {
            System.err.println("Failed to generate keystore: " + e.getMessage());
            System.exit(1);
        }
    }

    static boolean ensure(Path path, char[] password) throws GeneralSecurityException, IOException {
        if (Files.exists(path) && isUsable(path, password)) {
            return false;
        }
        generate(path, password);
        return true;
    }

    private static boolean isUsable(Path path, char[] password) {
        try (InputStream in = Files.newInputStream(path)) {
            KeyStore ks = KeyStore.getInstance("jceks");
            ks.load(in, password);
            return ks.getKey(ALIAS, password) != null;
        } catch (GeneralSecurityException | IOException e) {
            return false;
        }
    }

    static void generate(Path path, char[] password) throws GeneralSecurityException, IOException {
        KeyGenerator generator = KeyGenerator.getInstance("HmacSHA256");
        generator.init(256);
        SecretKey key = generator.generateKey();

        KeyStore ks = KeyStore.getInstance("jceks");
        ks.load(null, password);
        ks.setEntry(ALIAS, new KeyStore.SecretKeyEntry(key), new KeyStore.PasswordProtection(password));

        createOwnerOnly(path);
        try (OutputStream out = Files.newOutputStream(path)) {
            ks.store(out, password);
        }
    }

    /**
     * Creates the (empty) file readable by its owner only, before the key is written to it.
     */
    private static void createOwnerOnly(Path path) throws IOException {
        Files.deleteIfExists(path);
        try {
            Files.createFile(path, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        } catch (UnsupportedOperationException e) {
            // not a POSIX file system (Windows), nothing to restrict
            Files.createFile(path);
        }
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }
}
