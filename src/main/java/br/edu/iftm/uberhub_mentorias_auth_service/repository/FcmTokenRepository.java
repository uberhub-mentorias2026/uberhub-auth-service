package br.edu.iftm.uberhub_mentorias_auth_service.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import br.edu.iftm.uberhub_mentorias_auth_service.model.FcmToken;

@Repository
public interface FcmTokenRepository extends MongoRepository<FcmToken, String> {

    List<FcmToken> findByUserId(String userId);

    Optional<FcmToken> findByUserIdAndDeviceId(String userId, String deviceId);
}
