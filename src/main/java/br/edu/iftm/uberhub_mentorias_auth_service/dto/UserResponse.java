package br.edu.iftm.uberhub_mentorias_auth_service.dto;

import java.time.Instant;

import br.edu.iftm.uberhub_mentorias_auth_service.model.Credencial;

public record UserResponse(
        String id,
        String firebaseUid,
        String name,
        String email,
        String picture,
        String role,
        String status,
        Instant createdAt
) {
    public static UserResponse from(Credencial credencial) {
        return new UserResponse(
                credencial.getId(),
                credencial.getFirebaseUid(),
                credencial.getName(),
                credencial.getEmail(),
                credencial.getPicture(),
                credencial.formattedRoles(),
                credencial.getStatus() != null ? credencial.getStatus() : "ACTIVE",
                credencial.getCreatedAt()
        );
    }
}
