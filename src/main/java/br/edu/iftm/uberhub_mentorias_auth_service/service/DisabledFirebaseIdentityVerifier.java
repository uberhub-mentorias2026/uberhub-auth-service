package br.edu.iftm.uberhub_mentorias_auth_service.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import br.edu.iftm.uberhub_mentorias_auth_service.exception.AuthErrorCode;
import br.edu.iftm.uberhub_mentorias_auth_service.exception.AuthException;
import br.edu.iftm.uberhub_mentorias_auth_service.model.VerifiedIdentity;
import br.edu.iftm.uberhub_mentorias_auth_service.port.FirebaseIdentityVerifier;

/**
 * Fallback verifier used when Firebase Admin SDK is disabled (firebase.enabled=false),
 * allowing the service to boot cleanly in environments without Firebase credentials
 * (e.g. Render health checks or local JWT/users testing).
 */
@Component
@Profile("!postman-mock")
@ConditionalOnProperty(name = "firebase.enabled", havingValue = "false", matchIfMissing = true)
public class DisabledFirebaseIdentityVerifier implements FirebaseIdentityVerifier {

    @Override
    public VerifiedIdentity verify(String idToken) {
        throw new AuthException(AuthErrorCode.DEPENDENCY_UNAVAILABLE);
    }
}
