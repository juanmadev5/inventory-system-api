package com.jm.inventory.application.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jm.inventory.application.user.AccessTokenIssuer.IssuedAccessToken;
import com.jm.inventory.domain.user.AuthSession;
import com.jm.inventory.domain.user.AuthSessionRepository;
import com.jm.inventory.domain.user.InvalidCredentialsException;
import com.jm.inventory.domain.user.InvalidRefreshTokenException;
import com.jm.inventory.domain.user.Role;
import com.jm.inventory.domain.user.User;
import com.jm.inventory.domain.user.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** A pure unit test - every collaborator mocked, per docs/conventions/testing.md. */
@ExtendWith(MockitoExtension.class)
class AuthenticationServiceTest {

    private static final Duration SESSION_MAX_LIFETIME = Duration.ofDays(7);
    private static final String REFRESH_TOKEN = "refresh-token";
    private static final String REFRESH_TOKEN_HASH = "refresh-token-hash";
    private static final String NEW_REFRESH_TOKEN = "new-refresh-token";
    private static final String NEW_REFRESH_TOKEN_HASH = "new-refresh-token-hash";
    private static final IssuedAccessToken ISSUED_ACCESS_TOKEN = new IssuedAccessToken("access-token", 900);

    @Mock
    private UserRepository userRepository;
    @Mock
    private AuthSessionRepository authSessionRepository;
    @Mock
    private PasswordHasher passwordHasher;
    @Mock
    private AccessTokenIssuer accessTokenIssuer;
    @Mock
    private RefreshTokenGenerator refreshTokenGenerator;
    @Mock
    private RefreshTokenHasher refreshTokenHasher;

    private AuthenticationService authenticationService;

    @BeforeEach
    void createService() {
        authenticationService = new AuthenticationService(userRepository, authSessionRepository, passwordHasher,
                accessTokenIssuer, refreshTokenGenerator, refreshTokenHasher, SESSION_MAX_LIFETIME);
    }

    @Test
    void given_aCorrectPasswordForAnActiveUser_when_loggingIn_then_opensASessionLimitedToTheMaxLifetime() {
        // Given
        User user = aUser(true);
        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(passwordHasher.matches("correct-password", user.getPasswordHash())).thenReturn(true);
        when(refreshTokenGenerator.generate()).thenReturn(REFRESH_TOKEN);
        when(refreshTokenHasher.hash(REFRESH_TOKEN)).thenReturn(REFRESH_TOKEN_HASH);
        when(authSessionRepository.save(any(AuthSession.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(accessTokenIssuer.issue(user)).thenReturn(ISSUED_ACCESS_TOKEN);

        // When
        IssuedSession result = authenticationService.login(user.getEmail(), "correct-password");

        // Then
        assertThat(result.accessToken()).isEqualTo(ISSUED_ACCESS_TOKEN);
        assertThat(result.refreshToken()).isEqualTo(REFRESH_TOKEN);
        assertThat(result.sessionExpiresAt())
                .isBetween(Instant.now().plus(SESSION_MAX_LIFETIME).minusSeconds(5),
                        Instant.now().plus(SESSION_MAX_LIFETIME));
    }

    @Test
    void given_anUnknownEmail_when_loggingIn_then_invalidCredentials() {
        // Given
        when(userRepository.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        // When / Then
        assertThatThrownBy(() -> authenticationService.login("nobody@example.com", "whatever"))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    void given_aWrongPassword_when_loggingIn_then_invalidCredentialsAndNoSession() {
        // Given
        User user = aUser(true);
        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(passwordHasher.matches("wrong-password", user.getPasswordHash())).thenReturn(false);

        // When / Then
        assertThatThrownBy(() -> authenticationService.login(user.getEmail(), "wrong-password"))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(authSessionRepository, never()).save(any());
    }

    @Test
    void given_aDeactivatedUser_when_loggingInWithTheCorrectPassword_then_invalidCredentials() {
        // Given
        User inactiveUser = aUser(false);
        when(userRepository.findByEmail(inactiveUser.getEmail())).thenReturn(Optional.of(inactiveUser));

        // When / Then
        assertThatThrownBy(() -> authenticationService.login(inactiveUser.getEmail(), "correct-password"))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    void given_aLiveSession_when_refreshing_then_rotatesTheTokenAndKeepsTheOriginalExpiry() {
        // Given
        User user = aUser(true);
        AuthSession session = aSessionFor(user, Instant.now().plus(Duration.ofDays(2)));
        givenTheSessionIsFound(session);
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        when(refreshTokenGenerator.generate()).thenReturn(NEW_REFRESH_TOKEN);
        when(refreshTokenHasher.hash(NEW_REFRESH_TOKEN)).thenReturn(NEW_REFRESH_TOKEN_HASH);
        when(authSessionRepository.rotateRefreshTokenHash(session.getId(), REFRESH_TOKEN_HASH, NEW_REFRESH_TOKEN_HASH))
                .thenReturn(true);
        when(accessTokenIssuer.issue(user)).thenReturn(ISSUED_ACCESS_TOKEN);

        // When
        IssuedSession result = authenticationService.refresh(REFRESH_TOKEN);

        // Then
        assertThat(result.accessToken()).isEqualTo(ISSUED_ACCESS_TOKEN);
        assertThat(result.refreshToken()).isEqualTo(NEW_REFRESH_TOKEN);
        assertThat(result.sessionExpiresAt()).isEqualTo(session.getExpiresAt());
    }

    @Test
    void given_anUnknownRefreshToken_when_refreshing_then_invalidRefreshToken() {
        // Given
        when(refreshTokenHasher.hash(REFRESH_TOKEN)).thenReturn(REFRESH_TOKEN_HASH);
        when(authSessionRepository.findByRefreshTokenHash(REFRESH_TOKEN_HASH)).thenReturn(Optional.empty());

        // When / Then
        assertThatThrownBy(() -> authenticationService.refresh(REFRESH_TOKEN))
                .isInstanceOf(InvalidRefreshTokenException.class);
    }

    @Test
    void given_anExpiredSession_when_refreshing_then_invalidRefreshTokenAndTheSessionIsDeleted() {
        // Given
        AuthSession expiredSession = aSessionFor(aUser(true), Instant.now().minusSeconds(1));
        givenTheSessionIsFound(expiredSession);

        // When / Then
        assertThatThrownBy(() -> authenticationService.refresh(REFRESH_TOKEN))
                .isInstanceOf(InvalidRefreshTokenException.class);
        verify(authSessionRepository).deleteById(expiredSession.getId());
        verify(accessTokenIssuer, never()).issue(any());
    }

    @Test
    void given_aDeactivatedUser_when_refreshing_then_invalidRefreshTokenAndTheSessionIsDeleted() {
        // Given
        User inactiveUser = aUser(false);
        AuthSession session = aSessionFor(inactiveUser, Instant.now().plus(Duration.ofDays(2)));
        givenTheSessionIsFound(session);
        when(userRepository.findById(inactiveUser.getId())).thenReturn(Optional.of(inactiveUser));

        // When / Then
        assertThatThrownBy(() -> authenticationService.refresh(REFRESH_TOKEN))
                .isInstanceOf(InvalidRefreshTokenException.class);
        verify(authSessionRepository).deleteById(session.getId());
        verify(accessTokenIssuer, never()).issue(any());
    }

    @Test
    void given_aConcurrentRefreshAlreadyRotatedTheToken_when_refreshing_then_invalidRefreshToken() {
        // Given
        User user = aUser(true);
        AuthSession session = aSessionFor(user, Instant.now().plus(Duration.ofDays(2)));
        givenTheSessionIsFound(session);
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        when(refreshTokenGenerator.generate()).thenReturn(NEW_REFRESH_TOKEN);
        when(refreshTokenHasher.hash(NEW_REFRESH_TOKEN)).thenReturn(NEW_REFRESH_TOKEN_HASH);
        when(authSessionRepository.rotateRefreshTokenHash(session.getId(), REFRESH_TOKEN_HASH, NEW_REFRESH_TOKEN_HASH))
                .thenReturn(false);

        // When / Then
        assertThatThrownBy(() -> authenticationService.refresh(REFRESH_TOKEN))
                .isInstanceOf(InvalidRefreshTokenException.class);
        verify(accessTokenIssuer, never()).issue(any());
    }

    @Test
    void given_aRefreshToken_when_loggingOut_then_deletesItsSession() {
        // Given
        when(refreshTokenHasher.hash(REFRESH_TOKEN)).thenReturn(REFRESH_TOKEN_HASH);

        // When
        authenticationService.logout(REFRESH_TOKEN);

        // Then
        verify(authSessionRepository).deleteByRefreshTokenHash(REFRESH_TOKEN_HASH);
    }

    private void givenTheSessionIsFound(AuthSession session) {
        when(refreshTokenHasher.hash(REFRESH_TOKEN)).thenReturn(REFRESH_TOKEN_HASH);
        when(authSessionRepository.findByRefreshTokenHash(REFRESH_TOKEN_HASH)).thenReturn(Optional.of(session));
    }

    private User aUser(boolean active) {
        return new User(UUID.randomUUID(), "staff@example.com", "hashed-password", Role.STAFF, active, Instant.now());
    }

    private AuthSession aSessionFor(User user, Instant expiresAt) {
        return new AuthSession(UUID.randomUUID(), user.getId(), REFRESH_TOKEN_HASH, Instant.now(), expiresAt);
    }
}
