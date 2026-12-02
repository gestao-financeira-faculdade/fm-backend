package com.emanudev.gestaofinanceira.identity.application.usecase;

import com.emanudev.gestaofinanceira.identity.application.port.in.CreateUserCommand;
import com.emanudev.gestaofinanceira.identity.application.port.in.UserProfileResult;
import com.emanudev.gestaofinanceira.identity.application.port.out.UserRepositoryPort;
import com.emanudev.gestaofinanceira.identity.domain.model.Role;
import com.emanudev.gestaofinanceira.identity.domain.model.User;
import com.emanudev.gestaofinanceira.shared.application.AuditAction;
import com.emanudev.gestaofinanceira.shared.application.AuditTrailPort;
import com.emanudev.gestaofinanceira.shared.domain.exception.BusinessRuleViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreateUserUseCaseTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-02T12:00:00Z");

    @Mock
    private UserRepositoryPort userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private AuditTrailPort auditTrailPort;

    private CreateUserUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new CreateUserUseCase(userRepository, passwordEncoder, auditTrailPort, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("Cria usuário ativo com senha em hash, e-mail normalizado e auditoria sem a senha")
    void shouldCreateActiveUserWithHashedPasswordAndAuditWithoutSecret() {
        when(userRepository.findByEmail("Maria@Empresa.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("Senha123")).thenReturn("$2a$10$hash");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserProfileResult result = useCase.execute(new CreateUserCommand(" Maria Souza ", "Maria@Empresa.com", "Senha123", Role.ANALISTA));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().passwordHash()).isEqualTo("$2a$10$hash");
        assertThat(saved.getValue().email()).isEqualTo("maria@empresa.com");
        assertThat(saved.getValue().fullName()).isEqualTo("Maria Souza");
        assertThat(saved.getValue().active()).isTrue();
        assertThat(saved.getValue().createdAt()).isEqualTo(FIXED_NOW);

        assertThat(result.role()).isEqualTo(Role.ANALISTA);
        assertThat(result.email()).isEqualTo("maria@empresa.com");

        ArgumentCaptor<Object> auditState = ArgumentCaptor.forClass(Object.class);
        verify(auditTrailPort).recordTransition(eq("USER"), eq(result.id()), eq(AuditAction.CREATE), isNull(), auditState.capture());
        assertThat(auditState.getValue()).isInstanceOf(UserProfileResult.class);
    }

    @Test
    @DisplayName("E-mail já cadastrado é recusado com DUPLICATE_USER_EMAIL sem gravar nem auditar")
    void shouldRejectDuplicateEmail() {
        User existing = new User(UUID.randomUUID(), "Outro", "maria@empresa.com", "hash", Role.AUDITOR, true, FIXED_NOW, FIXED_NOW);
        when(userRepository.findByEmail("maria@empresa.com")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> useCase.execute(new CreateUserCommand("Maria", "maria@empresa.com", "Senha123", Role.ADMIN)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .extracting("errorCode").isEqualTo("DUPLICATE_USER_EMAIL");

        verify(userRepository, never()).save(any());
        verifyNoInteractions(auditTrailPort);
    }

    @Test
    @DisplayName("Senha acima de 72 bytes em UTF-8 é recusada antes do BCrypt")
    void shouldRejectPasswordLongerThanBcryptLimit() {
        String password = "á1".repeat(25);

        assertThatThrownBy(() -> useCase.execute(new CreateUserCommand("Maria", "maria@empresa.com", password, Role.ADMIN)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .extracting("errorCode").isEqualTo("PASSWORD_TOO_LONG");

        verify(passwordEncoder, never()).encode(anyString());
    }

    @Test
    @DisplayName("O comando não expõe a senha no toString")
    void commandShouldNotLeakPassword() {
        assertThat(new CreateUserCommand("Maria", "maria@empresa.com", "Senha123", Role.ADMIN).toString())
                .doesNotContain("Senha123");
    }
}
