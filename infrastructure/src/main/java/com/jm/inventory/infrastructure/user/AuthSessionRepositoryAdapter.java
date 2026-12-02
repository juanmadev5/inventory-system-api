package com.jm.inventory.infrastructure.user;

import com.jm.inventory.domain.user.AuthSession;
import com.jm.inventory.domain.user.AuthSessionRepository;
import com.jm.inventory.infrastructure.user.persistence.AuthSessionJpaEntity;
import com.jm.inventory.infrastructure.user.persistence.AuthSessionSpringDataRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AuthSessionRepositoryAdapter implements AuthSessionRepository {

    private static final int ROWS_UPDATED_BY_A_ROTATION = 1;

    private final AuthSessionSpringDataRepository springDataRepository;

    @Override
    public AuthSession save(AuthSession session) {
        return toDomain(springDataRepository.save(AuthSessionJpaEntity.builder()
                .id(session.getId())
                .userId(session.getUserId())
                .refreshTokenHash(session.getRefreshTokenHash())
                .createdAt(session.getCreatedAt())
                .expiresAt(session.getExpiresAt())
                .build()));
    }

    @Override
    public Optional<AuthSession> findByRefreshTokenHash(String refreshTokenHash) {
        return springDataRepository.findByRefreshTokenHash(refreshTokenHash).map(this::toDomain);
    }

    @Override
    public boolean rotateRefreshTokenHash(UUID sessionId, String currentRefreshTokenHash,
            String newRefreshTokenHash) {
        int updatedRows = springDataRepository.rotateRefreshTokenHash(
                sessionId, currentRefreshTokenHash, newRefreshTokenHash);
        return updatedRows == ROWS_UPDATED_BY_A_ROTATION;
    }

    @Override
    public void deleteById(UUID sessionId) {
        springDataRepository.deleteById(sessionId);
    }

    @Override
    public void deleteByRefreshTokenHash(String refreshTokenHash) {
        springDataRepository.deleteByRefreshTokenHash(refreshTokenHash);
    }

    @Override
    public void deleteAllByUserId(UUID userId) {
        springDataRepository.deleteAllByUserId(userId);
    }

    @Override
    public int deleteAllExpiredAt(Instant instant) {
        return springDataRepository.deleteAllExpiredAt(instant);
    }

    private AuthSession toDomain(AuthSessionJpaEntity entity) {
        return new AuthSession(
                entity.getId(), entity.getUserId(), entity.getRefreshTokenHash(), entity.getCreatedAt(),
                entity.getExpiresAt());
    }
}
