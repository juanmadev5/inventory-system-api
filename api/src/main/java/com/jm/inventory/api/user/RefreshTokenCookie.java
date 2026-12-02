package com.jm.inventory.api.user;

import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * The only way the refresh token ever reaches the browser - {@code HttpOnly} so page
 * scripts can never read it, {@code SameSite=Strict} so no cross-site request carries it.
 * See docs/specs/16-session-refresh/requirements.md.
 */
@Component
@RequiredArgsConstructor
public class RefreshTokenCookie {

    public static final String NAME = "inventory_refresh_token";

    private static final String SAME_SITE = "Strict";

    private final RefreshTokenCookieProperties properties;

    public ResponseCookie issued(String refreshToken, Instant sessionExpiresAt) {
        return builder(refreshToken).maxAge(Duration.between(Instant.now(), sessionExpiresAt)).build();
    }

    public ResponseCookie cleared() {
        return builder("").maxAge(Duration.ZERO).build();
    }

    private ResponseCookie.ResponseCookieBuilder builder(String value) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(properties.secure())
                .sameSite(SAME_SITE)
                .path(AuthPaths.BASE);
    }
}
