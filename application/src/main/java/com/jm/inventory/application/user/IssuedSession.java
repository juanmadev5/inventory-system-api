package com.jm.inventory.application.user;

import com.jm.inventory.application.user.AccessTokenIssuer.IssuedAccessToken;
import java.time.Instant;

/** What a login or a refresh hands back: a new access token plus the rotated refresh token. */
public record IssuedSession(IssuedAccessToken accessToken, String refreshToken, Instant sessionExpiresAt) {
}
