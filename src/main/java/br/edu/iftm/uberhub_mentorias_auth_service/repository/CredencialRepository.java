package br.edu.iftm.uberhub_mentorias_auth_service.repository;

import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import br.edu.iftm.uberhub_mentorias_auth_service.model.Credencial;

@Repository
public interface CredencialRepository extends MongoRepository<Credencial, String> {

    Optional<Credencial> findByFirebaseUid(String firebaseUid);

    Optional<Credencial> findByEmailIgnoreCase(String email);

    boolean existsByFirebaseUid(String firebaseUid);
}
