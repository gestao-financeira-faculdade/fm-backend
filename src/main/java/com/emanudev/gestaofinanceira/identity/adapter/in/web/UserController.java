package com.emanudev.gestaofinanceira.identity.adapter.in.web;

import com.emanudev.gestaofinanceira.identity.adapter.in.web.dto.CreateUserRequest;
import com.emanudev.gestaofinanceira.identity.adapter.in.web.dto.UserSummaryResponse;
import com.emanudev.gestaofinanceira.identity.application.port.in.CreateUserCommand;
import com.emanudev.gestaofinanceira.identity.application.port.in.UserProfileResult;
import com.emanudev.gestaofinanceira.identity.application.usecase.CreateUserUseCase;
import com.emanudev.gestaofinanceira.identity.application.usecase.ListUsersUseCase;
import com.emanudev.gestaofinanceira.shared.application.PageQuery;
import com.emanudev.gestaofinanceira.shared.application.PagedResult;
import java.util.Objects;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
public class UserController implements UserControllerOpenApi {

    private final CreateUserUseCase createUserUseCase;
    private final ListUsersUseCase listUsersUseCase;

    public UserController(CreateUserUseCase createUserUseCase, ListUsersUseCase listUsersUseCase) {
        this.createUserUseCase = Objects.requireNonNull(createUserUseCase, "createUserUseCase must not be null");
        this.listUsersUseCase = Objects.requireNonNull(listUsersUseCase, "listUsersUseCase must not be null");
    }

    @Override
    public ResponseEntity<PagedResult<UserSummaryResponse>> listUsers(int page, int size) {
        PagedResult<UserProfileResult> result = listUsersUseCase.execute(PageQuery.of(page, size));
        return ResponseEntity.ok(PagedResult.of(
                result.items().stream().map(UserSummaryResponse::from).toList(),
                result.totalElements(),
                result.page(),
                result.size()
        ));
    }

    @Override
    public ResponseEntity<UserSummaryResponse> createUser(CreateUserRequest request) {
        UserProfileResult created = createUserUseCase.execute(new CreateUserCommand(
                request.fullName(),
                request.email(),
                request.password(),
                request.role()
        ));
        return ResponseEntity.created(ServletUriComponentsBuilder.fromCurrentRequestUri()
                        .path("/{id}").buildAndExpand(created.id()).toUri())
                .body(UserSummaryResponse.from(created));
    }
}
