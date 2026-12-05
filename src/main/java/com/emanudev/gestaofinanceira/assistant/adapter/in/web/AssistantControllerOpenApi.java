package com.emanudev.gestaofinanceira.assistant.adapter.in.web;

import com.emanudev.gestaofinanceira.assistant.adapter.in.web.dto.AssistantChatRequest;
import com.emanudev.gestaofinanceira.assistant.adapter.in.web.dto.AssistantStatusResponse;
import com.emanudev.gestaofinanceira.assistant.adapter.in.web.dto.AssistantStreamEvent;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import reactor.core.publisher.Flux;

@Tag(
        name = "Assistente Financeiro (IA)",
        description = "Chat somente leitura sobre os dados financeiros, com respostas em streaming (Server-Sent Events)."
)
@SecurityRequirement(name = "bearerAuth")
@RequestMapping("/v1/assistant")
public interface AssistantControllerOpenApi {

    @Operation(summary = "Consultar disponibilidade do assistente")
    @ApiResponse(
            responseCode = "200",
            description = "Disponibilidade retornada",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = AssistantStatusResponse.class))
    )
    @GetMapping("/status")
    ResponseEntity<AssistantStatusResponse> status();

    @Operation(
            summary = "Enviar pergunta ao assistente (streaming SSE)",
            description = """
                    Retorna text/event-stream com os eventos: `token` ({"text": "..."}) a cada trecho gerado, \
                    `done` ao final e `error` ({"code","message","traceId"}) se a resposta falhar no meio. \
                    Comentários `:ping` mantêm a conexão viva. Erros anteriores ao início do stream \
                    (validação, autenticação, limite de uso, assistente desabilitado) retornam application/problem+json."""
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Stream de eventos iniciado",
                    content = @Content(mediaType = MediaType.TEXT_EVENT_STREAM_VALUE)),
            @ApiResponse(responseCode = "400", description = "Requisição inválida",
                    content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Não autenticado",
                    content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "Mensagem vazia ou longa demais",
                    content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "429", description = "Limite de perguntas atingido",
                    content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "503", description = "Assistente desabilitado neste ambiente",
                    content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @PostMapping(
            value = "/chat",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.TEXT_EVENT_STREAM_VALUE
    )
    Flux<ServerSentEvent<AssistantStreamEvent>> chat(
            @Valid @RequestBody AssistantChatRequest request,
            @Parameter(hidden = true) HttpServletResponse response
    );
}
