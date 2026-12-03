package br.edu.iftm.uberhub_mentorias_auth_service.service;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import br.edu.iftm.uberhub_mentorias_auth_service.dto.UserResponse;
import br.edu.iftm.uberhub_mentorias_auth_service.model.Credencial;
import br.edu.iftm.uberhub_mentorias_auth_service.model.FcmToken;
import br.edu.iftm.uberhub_mentorias_auth_service.repository.CredencialRepository;
import br.edu.iftm.uberhub_mentorias_auth_service.repository.FcmTokenRepository;

@Service
@Profile("!postman-mock")
public class UserManagementService {

    private static final Set<String> ALLOWED_ROLES = Set.of("MENTEE", "MENTOR", "ADMIN");
    private static final Set<String> ALLOWED_STATUSES = Set.of("ACTIVE", "SUSPENDED");

    private final CredencialRepository credencialRepository;
    private final FcmTokenRepository fcmTokenRepository;

    public UserManagementService(
            CredencialRepository credencialRepository,
            FcmTokenRepository fcmTokenRepository) {
        this.credencialRepository = credencialRepository;
        this.fcmTokenRepository = fcmTokenRepository;
    }

    public UserResponse getById(String id) {
        Credencial user = credencialRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuário não encontrado."));
        return UserResponse.from(user);
    }

    public List<UserResponse> listAll() {
        return credencialRepository.findAll().stream()
                .map(UserResponse::from)
                .toList();
    }

    public UserResponse updateStatus(String id, String rawStatus) {
        String normalized = rawStatus == null ? "" : rawStatus.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_STATUSES.contains(normalized)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Status inválido. Use ACTIVE ou SUSPENDED.");
        }

        Credencial user = credencialRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuário não encontrado."));

        user.setStatus(normalized);
        user.setUpdatedAt(Instant.now());
        return UserResponse.from(credencialRepository.save(user));
    }

    public UserResponse addRole(String idOrEmail, String rawRole) {
        String normalized = normalizeRole(rawRole);
        if (normalized == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid_role");
        }

        Credencial user = findByIdOrEmail(idOrEmail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuário não encontrado."));

        Set<String> updatedRoles = new LinkedHashSet<>();
        if (user.getRoles() != null) {
            updatedRoles.addAll(user.getRoles());
        }
        if (updatedRoles.isEmpty()) {
            updatedRoles.add("ROLE_MENTEE");
        }
        updatedRoles.add("ROLE_" + normalized);

        user.setRoles(updatedRoles);
        user.setUpdatedAt(Instant.now());
        return UserResponse.from(credencialRepository.save(user));
    }

    public FcmToken registerFcmToken(String userId, String token, String deviceId) {
        if (token == null || token.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Token FCM é obrigatório.");
        }

        String normalizedDevice = (deviceId != null && !deviceId.isBlank()) ? deviceId.trim() : "default";
        FcmToken entity = fcmTokenRepository.findByUserIdAndDeviceId(userId, normalizedDevice)
                .orElseGet(() -> FcmToken.builder()
                        .userId(userId)
                        .deviceId(normalizedDevice)
                        .build());

        entity.setToken(token.trim());
        entity.setUpdatedAt(Instant.now());
        return fcmTokenRepository.save(entity);
    }

    public List<FcmToken> listFcmTokens(String userId) {
        return fcmTokenRepository.findByUserId(userId);
    }

    private Optional<Credencial> findByIdOrEmail(String idOrEmail) {
        if (idOrEmail == null || idOrEmail.isBlank()) {
            return Optional.empty();
        }
        String trimmed = idOrEmail.trim();
        Optional<Credencial> byId = credencialRepository.findById(trimmed);
        if (byId.isPresent()) {
            return byId;
        }
        return credencialRepository.findByEmailIgnoreCase(trimmed);
    }

    private String normalizeRole(String rawRole) {
        if (rawRole == null || rawRole.isBlank()) {
            return null;
        }
        String upper = rawRole.trim().toUpperCase(Locale.ROOT);
        if (upper.startsWith("ROLE_")) {
            upper = upper.substring(5);
        }
        return ALLOWED_ROLES.contains(upper) ? upper : null;
    }
}
