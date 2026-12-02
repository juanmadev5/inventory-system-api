package com.jm.inventory.api.user;

import com.jm.inventory.application.user.AccessTokenIssuer.IssuedAccessToken;

public record AccessTokenResponse(String accessToken, String tokenType, long expiresInSeconds) {

    private static final String BEARER_TOKEN_TYPE = "Bearer";

    public static AccessTokenResponse from(IssuedAccessToken issuedAccessToken) {
        return new AccessTokenResponse(
                issuedAccessToken.token(), BEARER_TOKEN_TYPE, issuedAccessToken.expiresInSeconds());
    }
}
