package br.edu.iftm.uberhub_mentorias_auth_service.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import com.google.firebase.ErrorCode;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;

import br.edu.iftm.uberhub_mentorias_auth_service.exception.AuthErrorCode;
import br.edu.iftm.uberhub_mentorias_auth_service.exception.AuthException;
import br.edu.iftm.uberhub_mentorias_auth_service.port.PasswordRecoveryGateway;

/**
 * Password recovery adapter backed by Firebase Admin SDK when enabled.
 * Preserves anti-enumeration: unknown/ineligible accounts return normally without throwing.
 */
@Component
@Profile("!postman-mock")
public class FirebasePasswordRecoveryAdapter implements PasswordRecoveryGateway {

    private static final Logger log = LoggerFactory.getLogger(FirebasePasswordRecoveryAdapter.class);

    private final FirebaseAuth firebaseAuth;

    public FirebasePasswordRecoveryAdapter(@Autowired(required = false) FirebaseAuth firebaseAuth) {
        this.firebaseAuth = firebaseAuth;
    }

    @Override
    public void requestRecovery(String email) {
        if (firebaseAuth == null) {
            log.info("Password recovery requested while Firebase Admin SDK is disabled (firebase.enabled=false).");
            return;
        }

        try {
            firebaseAuth.generatePasswordResetLink(email);
            log.info("Password recovery link generated via Firebase Admin SDK.");
        } catch (FirebaseAuthException ex) {
            if (ex.getErrorCode() == ErrorCode.NOT_FOUND
                    || ex.getAuthErrorCode() == com.google.firebase.auth.AuthErrorCode.USER_NOT_FOUND
                    || ex.getAuthErrorCode() == com.google.firebase.auth.AuthErrorCode.EMAIL_NOT_FOUND) {
                return;
            }
            throw new AuthException(AuthErrorCode.DEPENDENCY_UNAVAILABLE, ex);
        } catch (Exception ex) {
            throw new AuthException(AuthErrorCode.DEPENDENCY_UNAVAILABLE, ex);
        }
    }
}
