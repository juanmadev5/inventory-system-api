# Feature spec: Session refresh

Status: **implemented and tested**.

Scope: platform-level, cross-cutting. Extends the login flow in
[docs/security.md](../../security.md) with short-lived access tokens plus a rotating
refresh token, so a session survives a page reload and stays open for up to seven days
without long-lived bearer tokens. Builds on
[11-user-management](../11-user-management/requirements.md).

## Decision

- **Access tokens live 15 minutes** (`app.security.jwt.expiration-minutes`, default `15`).
  A stolen access token is useful only for that window.
- **A session lives at most 7 days from login, never extended** (`app.security.session.max-lifetime`,
  default `7d`). Refreshing issues new tokens but keeps the session's original expiry -
  after seven days the user logs in again, however active they were.
- **The refresh token is an opaque, cryptographically random value** (256 bits), not a
  JWT. Only its SHA-256 hash is persisted, so a database leak does not leak usable tokens.
- **Sessions are persisted in Postgres (`auth_sessions`), not Redis.** A session is a
  system-of-record fact (revoking it must survive a Redis flush), and
  [data-and-infra.md](../../conventions/data-and-infra.md) restricts Redis to rebuildable
  caches and rate-limit counters.
- **Every refresh rotates the token.** The presented token stops working the moment a new
  one is issued. The rotation is a single conditional `UPDATE` (matching the current hash),
  so two concurrent refreshes with the same token cannot both succeed.
- **The refresh token travels only in a cookie**: `HttpOnly` (unreadable to page scripts),
  `Secure` (`app.security.session.cookie.secure`, default `true` - browsers accept it on
  `http://localhost` too), `SameSite=Strict`, `Path=/api/v1/auth`, `Max-Age` = the
  session's remaining lifetime. It is never in a response body.
- **CSRF**: the cookie-authenticated endpoints (`refresh`, `logout`) are protected by
  `SameSite=Strict` - a cross-site request never carries the cookie - and `refresh` returns
  the new access token only in the body, which CORS keeps unreadable to any origin outside
  `app.cors.allowed-origins`.
- **Refresh re-reads the user.** The new access token carries the user's current role, and
  a deactivated user's refresh fails and deletes the session.
- **Deactivating a user revokes all of their sessions** (`UserManagementService`). Their
  current access token still works until it expires (at most 15 minutes) - accepted, since
  access tokens are not checked against the database on every request.
- **Expired sessions are purged** by a scheduled job
  (`app.security.session.cleanup-interval-ms`, default hourly). An expired session is
  rejected whether or not it has been purged yet.
- **No rate limit on `refresh`/`logout`.** A 256-bit random token cannot be brute-forced,
  so `LoginRateLimitFilter` stays scoped to `login`.

## Entities

- **AuthSession**: `id`, `userId` (FK `users`), `refreshTokenHash` (unique), `createdAt`,
  `expiresAt`.

## Endpoints

- `POST /api/v1/auth/login` - unchanged body and response; additionally sets the refresh
  token cookie and opens a session.
- `POST /api/v1/auth/refresh` - no body, reads the cookie. Returns a new access token and
  sets a new (rotated) refresh token cookie.
- `POST /api/v1/auth/logout` - no body, reads the cookie. Deletes the session if the
  cookie matches one, always clears the cookie, `204`. Idempotent.

All three are public (no bearer token) - `refresh` and `logout` are authenticated by the
cookie alone, since the caller's access token may already have expired.

## Acceptance criteria

1. A successful login sets an `HttpOnly`, `SameSite=Strict` refresh token cookie scoped to
   `/api/v1/auth`.
2. `refresh` with a valid cookie returns `200` with a new access token that authenticates,
   and a new cookie value.
3. After a refresh, the previous refresh token is rejected with `401`, `UNAUTHENTICATED`.
4. `refresh` without a cookie, with an unknown token, or with an expired session fails with
   `401`, `UNAUTHENTICATED`.
5. A refreshed session keeps its original expiry - never later than 7 days after login.
6. `refresh` for a deactivated user fails with `401`, `UNAUTHENTICATED`, and deletes the
   session.
7. Deactivating a user deletes all of that user's sessions.
8. After `logout`, the same refresh token is rejected with `401`, `UNAUTHENTICATED`, and the
   response clears the cookie.
9. The access token expires 15 minutes after it is issued.

## Out of scope for this feature

- Listing or revoking one's other sessions ("log out everywhere").
- Revoking access tokens before they expire (would need a per-request lookup).
- Reuse detection (revoking the whole session when an already-rotated token is presented).
