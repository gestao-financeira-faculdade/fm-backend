package com.emanudev.gestaofinanceira.identity.application.usecase;

import com.emanudev.gestaofinanceira.identity.application.port.in.CreateUserCommand;
import com.emanudev.gestaofinanceira.identity.application.port.in.UserProfileResult;
import com.emanudev.gestaofinanceira.identity.application.port.out.UserRepositoryPort;
import com.emanudev.gestaofinanceira.identity.domain.model.User;
import com.emanudev.gestaofinanceira.shared.application.AuditAction;
import com.emanudev.gestaofinanceira.shared.application.AuditTrailPort;
import com.emanudev.gestaofinanceira.shared.domain.exception.BusinessRuleViolationException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CreateUserUseCase {

    public static final String AUDIT_ENTITY_TYPE = "USER";
    static final int BCRYPT_MAX_PASSWORD_BYTES = 72;

    private final UserRepositoryPort userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditTrailPort auditTrailPort;
    private final Clock clock;

    public CreateUserUseCase(
            UserRepositoryPort userRepository,
            PasswordEncoder passwordEncoder,
            AuditTrailPort auditTrailPort,
            Clock clock
    ) {
        this.userRepository = Objects.requireNonNull(userRepository, "userRepository must not be null");
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder, "passwordEncoder must not be null");
        this.auditTrailPort = Objects.requireNonNull(auditTrailPort, "auditTrailPort must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Transactional
    public UserProfileResult execute(CreateUserCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        if (command.password().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_PASSWORD_BYTES) {
            throw new BusinessRuleViolationException(
                    "PASSWORD_TOO_LONG",
                    "A senha deve ter no máximo " + BCRYPT_MAX_PASSWORD_BYTES + " bytes."
            );
        }
        userRepository.findByEmail(command.email()).ifPresent(existing -> {
            throw new BusinessRuleViolationException(
                    "DUPLICATE_USER_EMAIL",
                    "Já existe um usuário com o e-mail " + existing.email() + "."
            );
        });

        User created = userRepository.save(User.create(
                command.fullName(),
                command.email(),
                passwordEncoder.encode(command.password()),
                command.role(),
                Instant.now(clock)
        ));
        UserProfileResult result = UserProfileResult.from(created);
        auditTrailPort.recordTransition(AUDIT_ENTITY_TYPE, created.id(), AuditAction.CREATE, null, result);
        return result;
    }
}
