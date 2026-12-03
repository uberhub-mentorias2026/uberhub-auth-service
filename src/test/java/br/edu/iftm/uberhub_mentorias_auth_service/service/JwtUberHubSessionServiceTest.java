package br.edu.iftm.uberhub_mentorias_auth_service.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.edu.iftm.uberhub_mentorias_auth_service.exception.AuthErrorCode;
import br.edu.iftm.uberhub_mentorias_auth_service.exception.AuthException;
import br.edu.iftm.uberhub_mentorias_auth_service.model.TokenPair;
import br.edu.iftm.uberhub_mentorias_auth_service.model.UserAccount;
import br.edu.iftm.uberhub_mentorias_auth_service.port.UserAccountPort;

class JwtUberHubSessionServiceTest {

    private static final String TEST_SECRET = "uberhub-test-secret-key-with-at-least-32-chars";

    private UserAccountPort userAccountPort;
    private JwtUberHubSessionService sessionService;

    @BeforeEach
    void setUp() {
        userAccountPort = mock(UserAccountPort.class);
        sessionService = new JwtUberHubSessionService(TEST_SECRET, userAccountPort);
    }

    @Test
    void issueGeneratesValidAccessAndRefreshTokens() {
        UserAccount account = new UserAccount("user-1", "uid-1", true, Set.of("MENTEE", "MENTOR"));

        TokenPair pair = sessionService.issue(account);

        assertEquals(3600L, pair.expiresIn());
        assertNotNull(pair.accessToken());
        assertNotNull(pair.refreshToken());

        var principal = sessionService.verifyAccessToken(pair.accessToken());
        assertTrue(principal.isPresent());
        assertEquals("user-1", principal.get().userId());
        assertEquals("uid-1", principal.get().firebaseUid());
        assertTrue(principal.get().roles().contains("ROLE_MENTEE"));
        assertTrue(principal.get().roles().contains("ROLE_MENTOR"));

        // Refresh token must be rejected as an access token
        assertTrue(sessionService.verifyAccessToken(pair.refreshToken()).isEmpty());
    }

    @Test
    void refreshRotatesTokensAndRejectsReuse() {
        UserAccount account = new UserAccount("user-1", "uid-1", true, Set.of("MENTEE"));
        when(userAccountPort.findByFirebaseUid("uid-1")).thenReturn(Optional.of(account));

        TokenPair initial = sessionService.issue(account);
        TokenPair rotated = sessionService.refresh(initial.refreshToken());

        assertNotEquals(initial.refreshToken(), rotated.refreshToken());

        // Reusing an already-rotated refresh token must fail
        AuthException reuseEx = assertThrows(AuthException.class,
                () -> sessionService.refresh(initial.refreshToken()));
        assertEquals(AuthErrorCode.INVALID_REFRESH_TOKEN, reuseEx.code());
    }

    @Test
    void refreshRejectsSuspendedAccount() {
        UserAccount active = new UserAccount("user-1", "uid-1", true, Set.of("MENTEE"));
        UserAccount suspended = new UserAccount("user-1", "uid-1", false, Set.of("MENTEE"));
        when(userAccountPort.findByFirebaseUid("uid-1")).thenReturn(Optional.of(suspended));

        TokenPair pair = sessionService.issue(active);

        AuthException ex = assertThrows(AuthException.class,
                () -> sessionService.refresh(pair.refreshToken()));
        assertEquals(AuthErrorCode.ACCOUNT_INACTIVE, ex.code());
    }
}
