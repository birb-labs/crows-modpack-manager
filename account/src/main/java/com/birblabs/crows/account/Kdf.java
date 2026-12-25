package com.birblabs.crows.account;

import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class Kdf {
    public record Params(String salt, int iterations) {}

    public static final int ITERATIONS = 600_000;
    private static final int MAX_ITERATIONS = 2_000_000;

    private Kdf() {}

    public static String derive(String password, String salt, int iterations) {
        if (iterations < ITERATIONS || iterations > MAX_ITERATIONS) {
            throw new IllegalArgumentException("invalid_iterations");
        }
        var chars = Normalizer.normalize(password, Normalizer.Form.NFC).toCharArray();
        try {
            var spec = new PBEKeySpec(chars, Base64.getUrlDecoder().decode(salt), iterations, 256);
            return encode(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String newSalt() {
        var salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        return encode(salt);
    }

    private static String encode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
