package com.jm.inventory.application.user;

/**
 * Turns a raw refresh token into the only form ever persisted. Deterministic, unlike
 * {@link PasswordHasher}, because a session is looked up by this hash.
 */
public interface RefreshTokenHasher {

    String hash(String rawRefreshToken);
}
