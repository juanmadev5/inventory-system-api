package com.jm.inventory.api.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.jm.inventory.application.user.PasswordHasher;
import com.jm.inventory.domain.user.Role;
import com.jm.inventory.domain.user.User;
import com.jm.inventory.domain.user.UserRepository;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Exercises the real login/refresh/logout path end to end - real user and session rows, a
 * real signed/decoded JWT (never mocked, unlike every other controller test in this suite)
 * and the real refresh token cookie. See docs/specs/16-session-refresh/requirements.md.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@Testcontainers
class AuthControllerIntegrationTest {

    private static final String CORRECT_PASSWORD = "correct-password";
    private static final Duration ACCESS_TOKEN_LIFETIME = Duration.ofMinutes(15);
    private static final Duration SESSION_MAX_LIFETIME = Duration.ofDays(7);

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.cache.type", () -> "simple");
        // Many test classes share one real local Redis across a single test run under
        // the same mocked JWT subject - without this, their cumulative request count
        // can cross the production default and spuriously trip ApiRateLimitFilter.
        registry.add("app.rate-limit.api-wide.max-requests", () -> 1_000_000);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordHasher passwordHasher;

    @Autowired
    private JwtDecoder jwtDecoder;

    @Test
    void given_aValidEmailAndPassword_when_loggingIn_then_issuesABearerTokenThatAuthenticates() throws Exception {
        // Given
        User user = anActiveUser();

        // When
        MvcResult loginResult = logIn(user);

        // Then
        mockMvc.perform(get("/api/v1/categories").header(HttpHeaders.AUTHORIZATION, bearer(loginResult)))
                .andExpect(status().isOk());
    }

    @Test
    void given_aSuccessfulLogin_when_inspectingTheTokens_then_accessTokenLasts15MinutesAndSession7Days()
            throws Exception {
        // Given
        User user = anActiveUser();

        // When
        MvcResult loginResult = logIn(user);

        // Then
        Jwt accessToken = jwtDecoder.decode(accessToken(loginResult));
        assertThat(Duration.between(accessToken.getIssuedAt(), accessToken.getExpiresAt()))
                .isEqualTo(ACCESS_TOKEN_LIFETIME);
        Cookie refreshTokenCookie = refreshTokenCookie(loginResult);
        assertThat(refreshTokenCookie.getMaxAge())
                .isBetween((int) SESSION_MAX_LIFETIME.minusMinutes(1).toSeconds(), (int) SESSION_MAX_LIFETIME.toSeconds());
    }

    @Test
    void given_aSuccessfulLogin_when_inspectingTheCookie_then_itIsHttpOnlyStrictAndScopedToAuth() throws Exception {
        // Given
        User user = anActiveUser();

        // When
        MvcResult loginResult = logIn(user);

        // Then
        String setCookieHeader = loginResult.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookieHeader)
                .startsWith(RefreshTokenCookie.NAME + "=")
                .contains("HttpOnly", "Secure", "SameSite=Strict", "Path=" + AuthPaths.BASE);
    }

    @Test
    void given_aSession_when_refreshing_then_issuesAWorkingAccessTokenAndRejectsTheOldRefreshToken()
            throws Exception {
        // Given
        Cookie loginCookie = refreshTokenCookie(logIn(anActiveUser()));

        // When
        MvcResult refreshResult = mockMvc.perform(post(AuthPaths.REFRESH).cookie(loginCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType", is("Bearer")))
                .andReturn();

        // Then
        assertThat(refreshTokenCookie(refreshResult).getValue()).isNotEqualTo(loginCookie.getValue());
        mockMvc.perform(get("/api/v1/categories").header(HttpHeaders.AUTHORIZATION, bearer(refreshResult)))
                .andExpect(status().isOk());
        mockMvc.perform(post(AuthPaths.REFRESH).cookie(loginCookie))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("UNAUTHENTICATED")));
    }

    @Test
    void given_aSession_when_loggingOut_then_clearsTheCookieAndTheRefreshTokenStopsWorking() throws Exception {
        // Given
        Cookie loginCookie = refreshTokenCookie(logIn(anActiveUser()));

        // When
        MvcResult logoutResult = mockMvc.perform(post(AuthPaths.LOGOUT).cookie(loginCookie))
                .andExpect(status().isNoContent())
                .andReturn();

        // Then
        assertThat(refreshTokenCookie(logoutResult).getMaxAge()).isZero();
        mockMvc.perform(post(AuthPaths.REFRESH).cookie(loginCookie))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("UNAUTHENTICATED")));
    }

    @Test
    void given_aSession_when_anAdminDeactivatesTheUser_then_theRefreshTokenStopsWorking() throws Exception {
        // Given
        User user = anActiveUser();
        Cookie loginCookie = refreshTokenCookie(logIn(user));

        // When
        mockMvc.perform(post("/api/v1/users/" + user.getId() + "/deactivation")
                        .with(jwt().authorities(new SimpleGrantedAuthority(Role.ADMIN.authorityName()))))
                .andExpect(status().isOk());

        // Then
        mockMvc.perform(post(AuthPaths.REFRESH).cookie(loginCookie))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("UNAUTHENTICATED")));
    }

    @Test
    void given_aWrongPassword_when_loggingIn_then_unauthorized() throws Exception {
        // Given
        User user = anActiveUser();

        // When / Then
        mockMvc.perform(post(AuthPaths.LOGIN)
                        .contentType("application/json")
                        .content(credentialsJson(user.getEmail(), "wrong-password")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("UNAUTHENTICATED")));
    }

    @Test
    void given_anUnknownEmail_when_loggingIn_then_unauthorized() throws Exception {
        mockMvc.perform(post(AuthPaths.LOGIN)
                        .contentType("application/json")
                        .content(credentialsJson("nobody@example.com", "whatever")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("UNAUTHENTICATED")));
    }

    @Test
    void given_aDeactivatedUser_when_loggingIn_then_unauthorized() throws Exception {
        // Given
        User inactiveUser = saveUser(false);

        // When / Then
        mockMvc.perform(post(AuthPaths.LOGIN)
                        .contentType("application/json")
                        .content(credentialsJson(inactiveUser.getEmail(), CORRECT_PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("UNAUTHENTICATED")));
    }

    private User anActiveUser() {
        return saveUser(true);
    }

    private User saveUser(boolean active) {
        String email = "staff-" + UUID.randomUUID() + "@example.com";
        return userRepository.save(new User(
                UUID.randomUUID(), email, passwordHasher.hash(CORRECT_PASSWORD), Role.STAFF, active, Instant.now()));
    }

    private MvcResult logIn(User user) throws Exception {
        return mockMvc.perform(post(AuthPaths.LOGIN)
                        .contentType("application/json")
                        .content(credentialsJson(user.getEmail(), CORRECT_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType", is("Bearer")))
                .andReturn();
    }

    private String credentialsJson(String email, String password) {
        return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
    }

    private String accessToken(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private String bearer(MvcResult result) throws Exception {
        return "Bearer " + accessToken(result);
    }

    private Cookie refreshTokenCookie(MvcResult result) {
        Cookie cookie = result.getResponse().getCookie(RefreshTokenCookie.NAME);
        assertThat(cookie).isNotNull();
        return cookie;
    }
}
