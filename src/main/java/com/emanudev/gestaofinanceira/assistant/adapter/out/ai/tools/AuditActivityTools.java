package com.emanudev.gestaofinanceira.assistant.adapter.out.ai.tools;

import com.emanudev.gestaofinanceira.audit.application.port.in.AuditLogFilter;
import com.emanudev.gestaofinanceira.audit.application.port.in.AuditLogItemResponse;
import com.emanudev.gestaofinanceira.audit.application.port.in.QueryAuditLogsUseCase;
import com.emanudev.gestaofinanceira.shared.application.AuditAction;
import com.emanudev.gestaofinanceira.shared.application.PageQuery;
import com.emanudev.gestaofinanceira.shared.application.PagedResult;
import com.emanudev.gestaofinanceira.shared.config.TimeConfig;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
public class AuditActivityTools implements AssistantToolSet {

    static final Set<String> AUDIT_ROLES = Set.of("ADMIN", "AUDITOR");
    static final int SCANNED_EVENTS = 200;
    static final int MAX_RECENT_EVENTS = 30;
    static final int MAX_REASON_LENGTH = 200;

    private final AssistantToolGuard guard;
    private final QueryAuditLogsUseCase auditLogsUseCase;
    private final ObjectMapper objectMapper;

    public AuditActivityTools(AssistantToolGuard guard, QueryAuditLogsUseCase auditLogsUseCase, ObjectMapper objectMapper) {
        this.guard = guard;
        this.auditLogsUseCase = auditLogsUseCase;
        this.objectMapper = objectMapper;
    }

    @Override
    public Set<String> allowedRoles() {
        return AUDIT_ROLES;
    }

    @Tool(name = "summarizeAuditActivity", description = """
            Resumo da trilha de auditoria num período: quantidade de eventos por ação e por usuário e os eventos \
            mais recentes (data, ação, lançamento afetado, usuário e motivo de cancelamento quando houver). \
            Ações: CREATE, UPDATE, SETTLE, PARTIAL_SETTLE_SPLIT, CANCEL_SOFT_DELETE, AUTO_OVERDUE_TRANSITION, \
            UPLOAD_ATTACHMENT. Analisa até 200 eventos mais recentes do período.""")
    public AuditActivity summarizeAuditActivity(
            @ToolParam(description = "Início do período (AAAA-MM-DD)") String from,
            @ToolParam(description = "Fim do período (AAAA-MM-DD)") String to,
            @ToolParam(required = false, description = "Filtrar por uma ação específica") String action,
            ToolContext toolContext
    ) {
        return guard.run(toolContext, "summarizeAuditActivity", allowedRoles(), () -> {
            LocalDate start = ToolArguments.requiredDate(from, "from");
            LocalDate end = ToolArguments.requiredDate(to, "to");
            ToolArguments.requirePeriod(start, end);
            AuditLogFilter filter = new AuditLogFilter(
                    null,
                    null,
                    null,
                    ToolArguments.optionalEnum(action, AuditAction.class, "action"),
                    start.atStartOfDay(TimeConfig.BUSINESS_ZONE).toInstant(),
                    end.plusDays(1).atStartOfDay(TimeConfig.BUSINESS_ZONE).toInstant().minusMillis(1)
            );
            PagedResult<AuditLogItemResponse> page = auditLogsUseCase.queryAuditLogs(filter, PageQuery.of(0, SCANNED_EVENTS));
            List<AuditLogItemResponse> events = page.items();
            return new AuditActivity(
                    start,
                    end,
                    page.totalElements(),
                    events.size(),
                    countBy(events, event -> event.action().name()),
                    countBy(events, event -> event.actorName() + " (" + event.actorRole() + ")"),
                    events.stream()
                            .sorted(Comparator.comparing(AuditLogItemResponse::occurredAt).reversed())
                            .limit(MAX_RECENT_EVENTS)
                            .map(this::toEvent)
                            .toList()
            );
        });
    }

    private AuditEvent toEvent(AuditLogItemResponse item) {
        return new AuditEvent(
                item.occurredAt(),
                item.action().name(),
                item.entityType(),
                item.entityId(),
                item.actorName(),
                item.actorRole(),
                item.action() == AuditAction.CANCEL_SOFT_DELETE ? cancellationReason(item.newState()) : null
        );
    }

    private String cancellationReason(String newState) {
        if (newState == null || newState.isBlank()) {
            return null;
        }
        try {
            JsonNode reason = objectMapper.readTree(newState).path("cancellationReason");
            return reason.isString() ? ToolArguments.optionalText(reason.stringValue(), MAX_REASON_LENGTH) : null;
        } catch (JacksonException ex) {
            return null;
        }
    }

    private static Map<String, Long> countBy(List<AuditLogItemResponse> events, Function<AuditLogItemResponse, String> key) {
        return events.stream().collect(Collectors.groupingBy(key, TreeMap::new, Collectors.counting()));
    }

    public record AuditEvent(
            Instant occurredAt,
            String action,
            String entityType,
            UUID entityId,
            String actorName,
            String actorRole,
            String cancellationReason
    ) {
    }

    public record AuditActivity(
            LocalDate from,
            LocalDate to,
            long totalEventsInPeriod,
            int analyzedEvents,
            Map<String, Long> eventsByAction,
            Map<String, Long> eventsByUser,
            List<AuditEvent> recentEvents
    ) {
    }
}
