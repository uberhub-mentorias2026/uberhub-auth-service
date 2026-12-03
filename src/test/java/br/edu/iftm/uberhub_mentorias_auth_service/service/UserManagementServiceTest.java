package br.edu.iftm.uberhub_mentorias_auth_service.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import br.edu.iftm.uberhub_mentorias_auth_service.dto.UserResponse;
import br.edu.iftm.uberhub_mentorias_auth_service.model.Credencial;
import br.edu.iftm.uberhub_mentorias_auth_service.repository.CredencialRepository;
import br.edu.iftm.uberhub_mentorias_auth_service.repository.FcmTokenRepository;

class UserManagementServiceTest {

    private CredencialRepository credencialRepository;
    private FcmTokenRepository fcmTokenRepository;
    private UserManagementService service;

    @BeforeEach
    void setUp() {
        credencialRepository = mock(CredencialRepository.class);
        fcmTokenRepository = mock(FcmTokenRepository.class);
        service = new UserManagementService(credencialRepository, fcmTokenRepository);
    }

    @Test
    void addRolePreservesExistingRolesAndAddsMentor() {
        Credencial user = Credencial.builder()
                .id("u1")
                .firebaseUid("uid-1")
                .email("mentor@iftm.edu.br")
                .roles(new LinkedHashSet<>(Set.of("ROLE_MENTEE")))
                .status("ACTIVE")
                .build();

        when(credencialRepository.findById("u1")).thenReturn(Optional.of(user));
        when(credencialRepository.save(any(Credencial.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponse updated = service.addRole("u1", "ROLE_MENTOR");

        assertTrue(updated.role().contains("MENTEE"));
        assertTrue(updated.role().contains("MENTOR"));
    }

    @Test
    void updateStatusSuspendsAccount() {
        Credencial user = Credencial.builder()
                .id("u1")
                .firebaseUid("uid-1")
                .email("user@iftm.edu.br")
                .status("ACTIVE")
                .build();

        when(credencialRepository.findById("u1")).thenReturn(Optional.of(user));
        when(credencialRepository.save(any(Credencial.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponse updated = service.updateStatus("u1", "SUSPENDED");

        assertEquals("SUSPENDED", updated.status());
    }

    @Test
    void addRoleRejectsInvalidRoleName() {
        assertThrows(ResponseStatusException.class, () -> service.addRole("u1", "SUPERHERO"));
        verifyNoInteractions(credencialRepository);
    }
}
