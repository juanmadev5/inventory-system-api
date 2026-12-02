package com.jm.inventory.api.user;

/** Shared by {@link AuthController}, the security chain's public paths and the refresh token cookie. */
public final class AuthPaths {

    public static final String BASE = "/api/v1/auth";
    public static final String LOGIN = BASE + "/login";
    public static final String REFRESH = BASE + "/refresh";
    public static final String LOGOUT = BASE + "/logout";

    private AuthPaths() {
    }
}
