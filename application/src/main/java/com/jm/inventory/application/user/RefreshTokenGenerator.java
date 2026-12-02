package com.jm.inventory.application.user;

/**
 * Application-owned abstraction for generating an opaque refresh token - see
 * docs/specs/16-session-refresh/requirements.md. {@code infrastructure} provides the real
 * (cryptographically random) implementation.
 */
public interface RefreshTokenGenerator {

    String generate();
}
