package com.jm.inventory.domain.user;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface AuthSessionRepository {

    AuthSession save(AuthSession session);

    Optional<AuthSession> findByRefreshTokenHash(String refreshTokenHash);

    /**
     * Replaces the session's refresh token hash only if it still equals
     * {@code currentRefreshTokenHash}, so two concurrent refreshes with the same token can
     * never both succeed.
     *
     * @return whether the rotation happened
     */
    boolean rotateRefreshTokenHash(UUID sessionId, String currentRefreshTokenHash, String newRefreshTokenHash);

    void deleteById(UUID sessionId);

    void deleteByRefreshTokenHash(String refreshTokenHash);

    void deleteAllByUserId(UUID userId);

    /** @return how many sessions were deleted */
    int deleteAllExpiredAt(Instant instant);
}
