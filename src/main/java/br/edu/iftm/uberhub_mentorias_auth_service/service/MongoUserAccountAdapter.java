package br.edu.iftm.uberhub_mentorias_auth_service.service;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import br.edu.iftm.uberhub_mentorias_auth_service.exception.AuthErrorCode;
import br.edu.iftm.uberhub_mentorias_auth_service.exception.AuthException;
import br.edu.iftm.uberhub_mentorias_auth_service.model.Credencial;
import br.edu.iftm.uberhub_mentorias_auth_service.model.UserAccount;
import br.edu.iftm.uberhub_mentorias_auth_service.model.VerifiedIdentity;
import br.edu.iftm.uberhub_mentorias_auth_service.port.UserAccountPort;
import br.edu.iftm.uberhub_mentorias_auth_service.repository.CredencialRepository;

/**
 * MongoDB implementation of UserAccountPort.
 * Guarantees atomic uniqueness by Firebase UID and creates accounts with no initial elevated permissions.
 */
@Component
@Profile("!postman-mock")
public class MongoUserAccountAdapter implements UserAccountPort {

    private final CredencialRepository credencialRepository;

    public MongoUserAccountAdapter(CredencialRepository credencialRepository) {
        this.credencialRepository = credencialRepository;
    }

    @Override
    public UserAccount register(VerifiedIdentity identity) {
        try {
            if (credencialRepository.existsByFirebaseUid(identity.firebaseUid())) {
                throw new AuthException(AuthErrorCode.ACCOUNT_ALREADY_EXISTS);
            }

            Instant now = Instant.now();
            Credencial entity = Credencial.builder()
                    .firebaseUid(identity.firebaseUid())
                    .email(identity.email())
                    .roles(new LinkedHashSet<>())
                    .status("ACTIVE")
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            Credencial saved = credencialRepository.save(entity);
            return toUserAccount(saved);
        } catch (AuthException ex) {
            throw ex;
        } catch (DuplicateKeyException ex) {
            throw new AuthException(AuthErrorCode.ACCOUNT_ALREADY_EXISTS, ex);
        } catch (DataAccessException ex) {
            throw new AuthException(AuthErrorCode.DEPENDENCY_UNAVAILABLE, ex);
        }
    }

    @Override
    public Optional<UserAccount> findByFirebaseUid(String firebaseUid) {
        try {
            return credencialRepository.findByFirebaseUid(firebaseUid).map(this::toUserAccount);
        } catch (DataAccessException ex) {
            throw new AuthException(AuthErrorCode.DEPENDENCY_UNAVAILABLE, ex);
        }
    }

    private UserAccount toUserAccount(Credencial credencial) {
        Set<String> perms = credencial.getRoles() == null ? Set.of() : Set.copyOf(credencial.getRoles());
        return new UserAccount(
                credencial.getId(),
                credencial.getFirebaseUid(),
                credencial.isActive(),
                perms);
    }
}
