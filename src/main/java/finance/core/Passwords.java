package finance.core;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

final class Passwords {
    private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final int ITERATIONS = 600_000;
    private static final SecureRandom RANDOM = new SecureRandom();

    private Passwords() {}

    static String hash(char[] password) {
        if (password.length < 8 || password.length > 128 || isBlank(password)) {
            throw new IllegalArgumentException("Пароль должен содержать от 8 до 128 символов и не состоять из пробелов.");
        }
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        return Base64.getEncoder().encodeToString(salt) + "$"
                + Base64.getEncoder().encodeToString(derive(password, salt));
    }

    static boolean matches(char[] password, String stored) {
        if (password.length < 8 || password.length > 128) {
            return false;
        }
        String[] fields = stored.split("\\$", -1);
        if (fields.length != 2) {
            return false;
        }
        try {
            byte[] salt = Base64.getDecoder().decode(fields[0]);
            byte[] expected = Base64.getDecoder().decode(fields[1]);
            return salt.length == 16 && expected.length == 32
                    && MessageDigest.isEqual(expected, derive(password, salt));
        } catch (IllegalArgumentException invalidHash) {
            return false;
        }
    }

    private static boolean isBlank(char[] password) {
        for (char symbol : password) {
            if (!Character.isWhitespace(symbol)) {
                return false;
            }
        }
        return true;
    }

    private static byte[] derive(char[] password, byte[] salt) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, ITERATIONS, 256);
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Не удалось обработать пароль.", exception);
        } finally {
            spec.clearPassword();
        }
    }
}
