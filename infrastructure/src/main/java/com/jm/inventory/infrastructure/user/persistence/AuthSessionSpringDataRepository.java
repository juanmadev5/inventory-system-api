package com.jm.inventory.infrastructure.user.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuthSessionSpringDataRepository extends JpaRepository<AuthSessionJpaEntity, UUID> {

    Optional<AuthSessionJpaEntity> findByRefreshTokenHash(String refreshTokenHash);

    @Modifying
    @Query("""
            UPDATE AuthSessionJpaEntity session
            SET session.refreshTokenHash = :newRefreshTokenHash
            WHERE session.id = :sessionId AND session.refreshTokenHash = :currentRefreshTokenHash
            """)
    int rotateRefreshTokenHash(@Param("sessionId") UUID sessionId,
            @Param("currentRefreshTokenHash") String currentRefreshTokenHash,
            @Param("newRefreshTokenHash") String newRefreshTokenHash);

    @Modifying
    @Query("DELETE FROM AuthSessionJpaEntity session WHERE session.refreshTokenHash = :refreshTokenHash")
    void deleteByRefreshTokenHash(@Param("refreshTokenHash") String refreshTokenHash);

    @Modifying
    @Query("DELETE FROM AuthSessionJpaEntity session WHERE session.userId = :userId")
    void deleteAllByUserId(@Param("userId") UUID userId);

    @Modifying
    @Query("DELETE FROM AuthSessionJpaEntity session WHERE session.expiresAt <= :instant")
    int deleteAllExpiredAt(@Param("instant") Instant instant);
}
