package br.edu.iftm.uberhub_mentorias_auth_service.model;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "fcmTokens")
public class FcmToken {

    @Id
    private String id;

    @Indexed
    private String userId;

    private String token;

    private String deviceId;

    private Instant updatedAt;
}
