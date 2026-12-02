package com.jm.inventory.domain.user;

import java.time.Instant;
import java.util.UUID;
import lombok.Value;

/**
 * One logged-in session - see docs/specs/16-session-refresh/requirements.md. Only the
 * refresh token's hash is ever held, and {@code expiresAt} is fixed at login: refreshing
 * rotates the token but never extends the session.
 */
@Value
public class AuthSession {
    UUID id;
    UUID userId;
    String refreshTokenHash;
    Instant createdAt;
    Instant expiresAt;

    public boolean isExpiredAt(Instant instant) {
        return !instant.isBefore(expiresAt);
    }
}
