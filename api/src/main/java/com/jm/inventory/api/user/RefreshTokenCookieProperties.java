package com.jm.inventory.api.user;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Bound from {@code app.security.session.cookie.*}. {@code secure} stays {@code true} even
 * in local dev - browsers accept {@code Secure} cookies on {@code http://localhost}.
 */
@ConfigurationProperties(prefix = "app.security.session.cookie")
public record RefreshTokenCookieProperties(boolean secure) {
}
