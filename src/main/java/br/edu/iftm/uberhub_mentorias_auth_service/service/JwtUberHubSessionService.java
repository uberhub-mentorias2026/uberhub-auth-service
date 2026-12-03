package br.edu.iftm.uberhub_mentorias_auth_service.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.json.JsonParser;
import org.springframework.boot.json.JsonParserFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import br.edu.iftm.uberhub_mentorias_auth_service.exception.AuthErrorCode;
import br.edu.iftm.uberhub_mentorias_auth_service.exception.AuthException;
import br.edu.iftm.uberhub_mentorias_auth_service.model.TokenPair;
import br.edu.iftm.uberhub_mentorias_auth_service.model.UserAccount;
import br.edu.iftm.uberhub_mentorias_auth_service.port.UberHubSessionService;
import br.edu.iftm.uberhub_mentorias_auth_service.port.UserAccountPort;

/**
 * Issues and rotates HMAC-SHA256 JWT access (1h) and refresh (24h) tokens signed with JWT_SECRET.
 */
@Service
@Profile("!postman-mock")
public class JwtUberHubSessionService implements UberHubSessionService {

    public static final long ACCESS_TOKEN_TTL_SECONDS = 3600L;
    public static final long REFRESH_TOKEN_TTL_SECONDS = 86400L;

    private static final String HMAC_ALG = "HmacSHA256";
    private static final String HEADER_B64 = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));

    private final String jwtSecret;
    private final UserAccountPort userAccountPort;
    private final JsonParser jsonParser = JsonParserFactory.getJsonParser();
    private final Set<String> usedRefreshJtis = ConcurrentHashMap.newKeySet();

    public JwtUberHubSessionService(
            @Value("${jwt.secret:${JWT_SECRET:uberhub-mentorias-default-dev-jwt-secret-key-2026}}") String jwtSecret,
            UserAccountPort userAccountPort) {
        this.jwtSecret = jwtSecret;
        this.userAccountPort = userAccountPort;
    }

    @Override
    public TokenPair issue(UserAccount account) {
        if (account == null || account.userId() == null || account.userId().isBlank()) {
            throw new AuthException(AuthErrorCode.INTERNAL_ERROR);
        }

        long now = Instant.now().getEpochSecond();
        String rolesClaim = formatRolesClaim(account.permissions());

        String accessPayload = buildAccessPayload(
                account.userId(),
                account.firebaseUid(),
                rolesClaim,
                now,
                now + ACCESS_TOKEN_TTL_SECONDS);

        String refreshPayload = buildRefreshPayload(
                account.userId(),
                account.firebaseUid(),
                UUID.randomUUID().toString(),
                now,
                now + REFRESH_TOKEN_TTL_SECONDS);

        String accessToken = signJwt(accessPayload);
        String refreshToken = signJwt(refreshPayload);

        return new TokenPair(accessToken, refreshToken, ACCESS_TOKEN_TTL_SECONDS);
    }

    @Override
    public TokenPair refresh(String refreshToken) {
        Map<String, Object> payload = parseAndVerify(refreshToken)
                .orElseThrow(() -> new AuthException(AuthErrorCode.INVALID_REFRESH_TOKEN));

        if (!"refresh".equalsIgnoreCase(String.valueOf(payload.get("token_type")))) {
            throw new AuthException(AuthErrorCode.INVALID_REFRESH_TOKEN);
        }

        String jti = payload.get("jti") != null ? String.valueOf(payload.get("jti")) : null;
        if (jti != null && !usedRefreshJtis.add(jti)) {
            throw new AuthException(AuthErrorCode.INVALID_REFRESH_TOKEN);
        }

        String firebaseUid = payload.get("firebaseUid") != null
                ? String.valueOf(payload.get("firebaseUid"))
                : null;
        if (firebaseUid == null || firebaseUid.isBlank()) {
            throw new AuthException(AuthErrorCode.INVALID_REFRESH_TOKEN);
        }

        UserAccount account = userAccountPort.findByFirebaseUid(firebaseUid)
                .orElseThrow(() -> new AuthException(AuthErrorCode.INVALID_REFRESH_TOKEN));

        if (!account.active()) {
            throw new AuthException(AuthErrorCode.ACCOUNT_INACTIVE);
        }

        return issue(account);
    }

    public Optional<JwtPrincipal> verifyAccessToken(String token) {
        Optional<Map<String, Object>> parsed = parseAndVerify(token);
        if (parsed.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> payload = parsed.get();
        if ("refresh".equalsIgnoreCase(String.valueOf(payload.get("token_type")))) {
            return Optional.empty();
        }
        String userId = payload.get("userId") != null
                ? String.valueOf(payload.get("userId"))
                : (payload.get("sub") != null ? String.valueOf(payload.get("sub")) : null);
        if (userId == null || userId.isBlank()) {
            return Optional.empty();
        }
        String firebaseUid = payload.get("firebaseUid") != null ? String.valueOf(payload.get("firebaseUid")) : userId;
        Set<String> roles = extractRoles(payload.get("roles"), payload.get("role"));
        return Optional.of(new JwtPrincipal(userId, firebaseUid, roles));
    }

    private Optional<Map<String, Object>> parseAndVerify(String token) {
        if (token == null || token.isBlank() || jwtSecret == null || jwtSecret.isBlank()) {
            return Optional.empty();
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            return Optional.empty();
        }
        try {
            byte[] expectedSig = hmacSha256(parts[0] + "." + parts[1]);
            byte[] actualSig = Base64.getUrlDecoder().decode(parts[2]);
            if (!MessageDigest.isEqual(expectedSig, actualSig)) {
                return Optional.empty();
            }

            String json = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
            Map<String, Object> payload = jsonParser.parseMap(json);

            Object expObj = payload.get("exp");
            if (expObj instanceof Number exp && Instant.now().getEpochSecond() >= exp.longValue()) {
                return Optional.empty();
            }
            return Optional.of(payload);
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    private String signJwt(String payloadJson) {
        String payloadB64 = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        String signingInput = HEADER_B64 + "." + payloadB64;
        String sigB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(hmacSha256(signingInput));
        return signingInput + "." + sigB64;
    }

    private byte[] hmacSha256(String data) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALG);
            mac.init(new SecretKeySpec(jwtSecret.getBytes(StandardCharsets.UTF_8), HMAC_ALG));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new AuthException(AuthErrorCode.INTERNAL_ERROR, ex);
        }
    }

    private String formatRolesClaim(Set<String> permissions) {
        if (permissions == null || permissions.isEmpty()) {
            return "ROLE_MENTEE";
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String p : permissions) {
            if (p != null && !p.isBlank()) {
                String upper = p.trim().toUpperCase(Locale.ROOT);
                normalized.add(upper.startsWith("ROLE_") ? upper : "ROLE_" + upper);
            }
        }
        return normalized.isEmpty() ? "ROLE_MENTEE" : String.join(",", normalized);
    }

    private Set<String> extractRoles(Object rolesClaim, Object roleClaim) {
        Object raw = rolesClaim != null ? rolesClaim : roleClaim;
        Set<String> roles = new LinkedHashSet<>();
        if (raw instanceof Collection<?> col) {
            for (Object item : col) {
                addNormalizedRole(roles, String.valueOf(item));
            }
        } else if (raw != null) {
            for (String part : String.valueOf(raw).split(",")) {
                addNormalizedRole(roles, part);
            }
        }
        if (roles.isEmpty()) {
            roles.add("ROLE_MENTEE");
        }
        return Collections.unmodifiableSet(roles);
    }

    private void addNormalizedRole(Set<String> target, String role) {
        String trimmed = role == null ? "" : role.trim().toUpperCase(Locale.ROOT);
        if (!trimmed.isEmpty()) {
            target.add(trimmed.startsWith("ROLE_") ? trimmed : "ROLE_" + trimmed);
        }
    }

    private String buildAccessPayload(String userId, String firebaseUid, String roles, long iat, long exp) {
        return "{\"sub\":\"" + escapeJson(userId)
                + "\",\"userId\":\"" + escapeJson(userId)
                + "\",\"firebaseUid\":\"" + escapeJson(firebaseUid)
                + "\",\"roles\":\"" + escapeJson(roles)
                + "\",\"iat\":" + iat
                + ",\"exp\":" + exp + "}";
    }

    private String buildRefreshPayload(String userId, String firebaseUid, String jti, long iat, long exp) {
        return "{\"sub\":\"" + escapeJson(userId)
                + "\",\"userId\":\"" + escapeJson(userId)
                + "\",\"firebaseUid\":\"" + escapeJson(firebaseUid)
                + "\",\"token_type\":\"refresh\""
                + ",\"jti\":\"" + escapeJson(jti)
                + "\",\"iat\":" + iat
                + ",\"exp\":" + exp + "}";
    }

    private String escapeJson(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    public record JwtPrincipal(String userId, String firebaseUid, Set<String> roles) {
    }
}
