package com.jm.inventory.api.user;

import com.jm.inventory.application.user.AuthenticationService;
import com.jm.inventory.application.user.IssuedSession;
import com.jm.inventory.domain.user.InvalidRefreshTokenException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The only public business endpoints - see {@code SecurityConfig}'s {@code PUBLIC_PATHS}.
 * {@code refresh} and {@code logout} are authenticated by the refresh token cookie alone,
 * since the caller's access token may already have expired.
 */
@RestController
@Tag(name = "Auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthenticationService authenticationService;
    private final RefreshTokenCookie refreshTokenCookie;

    @PostMapping(AuthPaths.LOGIN)
    @Operation(summary = "Exchange an email/password for an access token and open a session.")
    @ApiResponse(responseCode = "200", description = "Login succeeded")
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED - invalid email or password")
    public ResponseEntity<AccessTokenResponse> login(@Valid @RequestBody LoginRequest request) {
        return withRefreshTokenCookie(authenticationService.login(request.email(), request.password()));
    }

    @PostMapping(AuthPaths.REFRESH)
    @Operation(summary = "Rotate the refresh token cookie and issue a new access token.")
    @ApiResponse(responseCode = "200", description = "Session refreshed")
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED - missing, unknown or expired session")
    public ResponseEntity<AccessTokenResponse> refresh(
            @CookieValue(name = RefreshTokenCookie.NAME, required = false) String refreshToken) {
        if (refreshToken == null) {
            throw new InvalidRefreshTokenException();
        }
        return withRefreshTokenCookie(authenticationService.refresh(refreshToken));
    }

    @PostMapping(AuthPaths.LOGOUT)
    @Operation(summary = "End the session and clear the refresh token cookie.")
    @ApiResponse(responseCode = "204", description = "Session ended, or there was none")
    public ResponseEntity<Void> logout(
            @CookieValue(name = RefreshTokenCookie.NAME, required = false) String refreshToken) {
        if (refreshToken != null) {
            authenticationService.logout(refreshToken);
        }
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, refreshTokenCookie.cleared().toString())
                .build();
    }

    private ResponseEntity<AccessTokenResponse> withRefreshTokenCookie(IssuedSession session) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE,
                        refreshTokenCookie.issued(session.refreshToken(), session.sessionExpiresAt()).toString())
                .body(AccessTokenResponse.from(session.accessToken()));
    }
}
