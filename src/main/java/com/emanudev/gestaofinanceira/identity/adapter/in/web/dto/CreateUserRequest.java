package com.emanudev.gestaofinanceira.identity.adapter.in.web.dto;

import com.emanudev.gestaofinanceira.identity.domain.model.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateUserRequest(
        @Schema(description = "Nome completo", example = "Maria Souza")
        @NotBlank(message = "O nome é obrigatório")
        @Size(max = 150, message = "O nome deve ter no máximo 150 caracteres")
        String fullName,

        @Schema(description = "E-mail corporativo, usado no login", example = "maria.souza@empresa.com")
        @NotBlank(message = "O e-mail é obrigatório")
        @Email(message = "Formato de e-mail inválido")
        @Size(max = 255, message = "O e-mail deve ter no máximo 255 caracteres")
        String email,

        @Schema(description = "Senha inicial: 8 a 72 caracteres, com ao menos uma letra e um número", accessMode = Schema.AccessMode.WRITE_ONLY)
        @NotBlank(message = "A senha é obrigatória")
        @Size(min = 8, max = 72, message = "A senha deve ter entre 8 e 72 caracteres")
        @Pattern(regexp = "^(?=.*\\p{L})(?=.*\\d).*$", message = "A senha deve conter ao menos uma letra e um número")
        String password,

        @Schema(description = "Papel RBAC do novo usuário")
        @NotNull(message = "O perfil é obrigatório")
        Role role
) {

    public CreateUserRequest {
        email = email == null ? null : email.trim();
        fullName = fullName == null ? null : fullName.trim();
    }

    @Override
    public String toString() {
        return "CreateUserRequest[fullName=" + fullName + ", email=" + email + ", role=" + role + "]";
    }
}
