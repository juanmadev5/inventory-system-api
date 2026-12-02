package com.jm.inventory.domain.user;

/**
 * Thrown for any refresh failure - a missing, unknown, already-rotated or expired refresh
 * token, or a deactivated user - deliberately without distinguishing which.
 */
public class InvalidRefreshTokenException extends RuntimeException {

    public InvalidRefreshTokenException() {
        super("Invalid or expired session");
    }
}
