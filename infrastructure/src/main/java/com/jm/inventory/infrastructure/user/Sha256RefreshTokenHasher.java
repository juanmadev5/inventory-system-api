package com.jm.inventory.infrastructure.user;

import com.jm.inventory.application.user.RefreshTokenHasher;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.stereotype.Component;

/**
 * A plain, unsalted SHA-256 is enough here - unlike a password, the input is 256 random
 * bits, so there is nothing to brute-force or look up in a precomputed table.
 */
@Component
public class Sha256RefreshTokenHasher implements RefreshTokenHasher {

    private static final String ALGORITHM = "SHA-256";

    @Override
    public String hash(String rawRefreshToken) {
        byte[] digest = sha256().digest(rawRefreshToken.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest);
    }

    private MessageDigest sha256() {
        try {
            return MessageDigest.getInstance(ALGORITHM);
        } catch (NoSuchAlgorithmException noSuchAlgorithmException) {
            throw new IllegalStateException(
                    "Every Java runtime is required to support " + ALGORITHM, noSuchAlgorithmException);
        }
    }
}
