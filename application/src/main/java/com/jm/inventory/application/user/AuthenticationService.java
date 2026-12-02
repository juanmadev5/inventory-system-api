package com.jm.inventory.application.user;

import com.jm.inventory.domain.user.AuthSession;
import com.jm.inventory.domain.user.AuthSessionRepository;
import com.jm.inventory.domain.user.InvalidCredentialsException;
import com.jm.inventory.domain.user.InvalidRefreshTokenException;
import com.jm.inventory.domain.user.User;
import com.jm.inventory.domain.user.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Login, refresh and logout - see docs/security.md and
 * docs/specs/16-session-refresh/requirements.md. Login never reveals, via timing or
 * response shape, whether a given email exists: an unknown email, a wrong password, and an
 * inactive account all fail identically with {@link InvalidCredentialsException}.
 */
@Service
@Transactional
public class AuthenticationService {

    private final UserRepository userRepository;
    private final AuthSessionRepository authSessionRepository;
    private final PasswordHasher passwordHasher;
    private final AccessTokenIssuer accessTokenIssuer;
    private final RefreshTokenGenerator refreshTokenGenerator;
    private final RefreshTokenHasher refreshTokenHasher;
    private final Duration sessionMaxLifetime;

    public AuthenticationService(UserRepository userRepository, AuthSessionRepository authSessionRepository,
            PasswordHasher passwordHasher, AccessTokenIssuer accessTokenIssuer,
            RefreshTokenGenerator refreshTokenGenerator, RefreshTokenHasher refreshTokenHasher,
            @Value("${app.security.session.max-lifetime}") Duration sessionMaxLifetime) {
        this.userRepository = userRepository;
        this.authSessionRepository = authSessionRepository;
        this.passwordHasher = passwordHasher;
        this.accessTokenIssuer = accessTokenIssuer;
        this.refreshTokenGenerator = refreshTokenGenerator;
        this.refreshTokenHasher = refreshTokenHasher;
        this.sessionMaxLifetime = sessionMaxLifetime;
    }

    public IssuedSession login(String email, String rawPassword) {
        User user = userRepository.findByEmail(email).orElseThrow(InvalidCredentialsException::new);
        if (!user.isActive() || !passwordHasher.matches(rawPassword, user.getPasswordHash())) {
            throw new InvalidCredentialsException();
        }

        String refreshToken = refreshTokenGenerator.generate();
        Instant now = Instant.now();
        AuthSession session = authSessionRepository.save(new AuthSession(
                UUID.randomUUID(), user.getId(), refreshTokenHasher.hash(refreshToken), now,
                now.plus(sessionMaxLifetime)));
        return new IssuedSession(accessTokenIssuer.issue(user), refreshToken, session.getExpiresAt());
    }

    /**
     * Rejected sessions (expired, or whose user was deactivated) are deleted on the way out,
     * so the deletion must survive the exception that reports the rejection.
     */
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public IssuedSession refresh(String rawRefreshToken) {
        String currentHash = refreshTokenHasher.hash(rawRefreshToken);
        AuthSession session = authSessionRepository.findByRefreshTokenHash(currentHash)
                .orElseThrow(InvalidRefreshTokenException::new);

        if (session.isExpiredAt(Instant.now())) {
            authSessionRepository.deleteById(session.getId());
            throw new InvalidRefreshTokenException();
        }

        Optional<User> activeUser = userRepository.findById(session.getUserId()).filter(User::isActive);
        if (activeUser.isEmpty()) {
            authSessionRepository.deleteById(session.getId());
            throw new InvalidRefreshTokenException();
        }

        String newRefreshToken = refreshTokenGenerator.generate();
        boolean rotated = authSessionRepository.rotateRefreshTokenHash(
                session.getId(), currentHash, refreshTokenHasher.hash(newRefreshToken));
        if (!rotated) {
            throw new InvalidRefreshTokenException();
        }
        return new IssuedSession(accessTokenIssuer.issue(activeUser.get()), newRefreshToken, session.getExpiresAt());
    }

    public void logout(String rawRefreshToken) {
        authSessionRepository.deleteByRefreshTokenHash(refreshTokenHasher.hash(rawRefreshToken));
    }
}
