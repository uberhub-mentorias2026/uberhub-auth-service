package br.edu.iftm.uberhub_mentorias_auth_service.controller;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import br.edu.iftm.uberhub_mentorias_auth_service.dto.UserResponse;
import br.edu.iftm.uberhub_mentorias_auth_service.model.FcmToken;
import br.edu.iftm.uberhub_mentorias_auth_service.service.JwtUberHubSessionService;
import br.edu.iftm.uberhub_mentorias_auth_service.service.UserManagementService;

@RestController
@Profile("!postman-mock")
public class UserController {

    private final UserManagementService userService;

    public UserController(UserManagementService userService) {
        this.userService = userService;
    }

    @GetMapping({"/users/me", "/api/v1/users/me"})
    public ResponseEntity<UserResponse> getMe(Authentication authentication) {
        String userId = extractUserId(authentication);
        return ResponseEntity.ok(userService.getById(userId));
    }

    @PutMapping({"/users/me/fcm-token", "/api/v1/users/me/fcm-token"})
    public ResponseEntity<FcmToken> updateFcmToken(
            Authentication authentication,
            @RequestBody Map<String, String> body) {
        String userId = extractUserId(authentication);
        String token = body.get("token") != null ? body.get("token") : body.get("fcmToken");
        String deviceId = body.get("deviceId");
        return ResponseEntity.ok(userService.registerFcmToken(userId, token, deviceId));
    }

    @GetMapping({"/users/{id}/fcm-tokens", "/api/v1/users/{id}/fcm-tokens"})
    public ResponseEntity<List<FcmToken>> listFcmTokens(@PathVariable String id) {
        return ResponseEntity.ok(userService.listFcmTokens(id));
    }

    @GetMapping({"/users", "/api/v1/users"})
    public ResponseEntity<List<UserResponse>> listUsers() {
        return ResponseEntity.ok(userService.listAll());
    }

    @GetMapping({"/users/{id}", "/api/v1/users/{id}"})
    public ResponseEntity<UserResponse> getUserById(@PathVariable String id) {
        return ResponseEntity.ok(userService.getById(id));
    }

    @PutMapping({"/users/{id}/status", "/api/v1/users/{id}/status"})
    public ResponseEntity<UserResponse> updateStatus(
            @PathVariable String id,
            @RequestBody Map<String, String> body) {
        return ResponseEntity.ok(userService.updateStatus(id, body.get("status")));
    }

    @PutMapping({"/users/{idOrEmail}/add-role", "/api/v1/users/{idOrEmail}/add-role"})
    public ResponseEntity<UserResponse> addRole(
            @PathVariable String idOrEmail,
            @RequestBody Map<String, String> body) {
        return ResponseEntity.ok(userService.addRole(idOrEmail, body.get("role")));
    }

    @GetMapping({"/auth/health", "/api/v1/auth/health"})
    public ResponseEntity<Map<String, Object>> health() {
        return ResponseEntity.ok(Map.of(
                "status", "UP",
                "service", "uberhub-auth-service",
                "timestamp", Instant.now().toString()
        ));
    }

    private String extractUserId(Authentication authentication) {
        if (authentication == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Não autenticado.");
        }
        if (authentication.getPrincipal() instanceof JwtUberHubSessionService.JwtPrincipal principal) {
            return principal.userId();
        }
        return authentication.getName();
    }
}
