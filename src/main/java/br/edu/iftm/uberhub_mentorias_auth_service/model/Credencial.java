package br.edu.iftm.uberhub_mentorias_auth_service.model;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "credenciais")
public class Credencial {

    @Id
    private String id;

    @Indexed(unique = true)
    @Field("firebase_uid")
    private String firebaseUid;

    @Indexed(unique = true, sparse = true)
    private String email;

    private String name;

    private String picture;

    @Builder.Default
    private Set<String> roles = new LinkedHashSet<>();

    @Builder.Default
    private String status = "ACTIVE";

    private Instant createdAt;

    private Instant updatedAt;

    public boolean isActive() {
        return status == null || !"SUSPENDED".equalsIgnoreCase(status.trim());
    }

    public String formattedRoles() {
        if (roles == null || roles.isEmpty()) {
            return "MENTEE";
        }
        return String.join(",", roles.stream()
                .map(r -> r.startsWith("ROLE_") ? r.substring(5) : r)
                .toList());
    }
}
