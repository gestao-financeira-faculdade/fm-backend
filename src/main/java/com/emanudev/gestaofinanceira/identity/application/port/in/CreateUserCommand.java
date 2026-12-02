package com.emanudev.gestaofinanceira.identity.application.port.in;

import com.emanudev.gestaofinanceira.identity.domain.model.Role;
import java.util.Objects;

public record CreateUserCommand(String fullName, String email, String password, Role role) {

    public CreateUserCommand {
        Objects.requireNonNull(fullName, "fullName must not be null");
        Objects.requireNonNull(email, "email must not be null");
        Objects.requireNonNull(password, "password must not be null");
        Objects.requireNonNull(role, "role must not be null");
    }

    @Override
    public String toString() {
        return "CreateUserCommand[fullName=" + fullName + ", email=" + email + ", role=" + role + "]";
    }
}
