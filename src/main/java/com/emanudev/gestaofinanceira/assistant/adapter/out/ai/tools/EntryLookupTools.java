package com.emanudev.gestaofinanceira.assistant.adapter.out.ai.tools;

import com.emanudev.gestaofinanceira.assistant.application.port.out.AssistantInsightsQueryPort;
import com.emanudev.gestaofinanceira.entry.application.FinancialEntryFilter;
import com.emanudev.gestaofinanceira.entry.application.FinancialEntryLineageNode;
import com.emanudev.gestaofinanceira.entry.application.FinancialEntrySummaryView;
import com.emanudev.gestaofinanceira.entry.application.usecase.GetFinancialEntryLineageUseCase;
import com.emanudev.gestaofinanceira.entry.application.usecase.GetFinancialEntryUseCase;
import com.emanudev.gestaofinanceira.entry.application.usecase.ListFinancialEntriesUseCase;
import com.emanudev.gestaofinanceira.entry.domain.EntryStatus;
import com.emanudev.gestaofinanceira.entry.domain.EntryType;
import com.emanudev.gestaofinanceira.shared.application.PageQuery;
import com.emanudev.gestaofinanceira.shared.application.PagedResult;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
public class EntryLookupTools implements AssistantToolSet {

    static final int MAX_RESULTS = 50;

    private final AssistantToolGuard guard;
    private final ListFinancialEntriesUseCase listEntriesUseCase;
    private final GetFinancialEntryUseCase getEntryUseCase;
    private final GetFinancialEntryLineageUseCase lineageUseCase;
    private final AssistantInsightsQueryPort insightsQueryPort;

    public EntryLookupTools(
            AssistantToolGuard guard,
            ListFinancialEntriesUseCase listEntriesUseCase,
            GetFinancialEntryUseCase getEntryUseCase,
            GetFinancialEntryLineageUseCase lineageUseCase,
            AssistantInsightsQueryPort insightsQueryPort
    ) {
        this.guard = guard;
        this.listEntriesUseCase = listEntriesUseCase;
        this.getEntryUseCase = getEntryUseCase;
        this.lineageUseCase = lineageUseCase;
        this.insightsQueryPort = insightsQueryPort;
    }

    @Tool(name = "searchEntries", description = """
            Busca lançamentos financeiros (contas a pagar e a receber) com filtros opcionais. \
            Retorna no máximo 50 itens, o total de resultados encontrados e as somas dos itens retornados. \
            Status: PENDING (em aberto), OVERDUE (vencido), PAID (pago), RECEIVED (recebido), CANCELLED.""")
    public EntrySearchResult searchEntries(
            @ToolParam(required = false, description = "PAYABLE (a pagar) ou RECEIVABLE (a receber)") String entryType,
            @ToolParam(required = false, description = "PENDING, OVERDUE, PAID, RECEIVED ou CANCELLED") String status,
            @ToolParam(required = false, description = "Id da categoria (use listReferenceData)") String categoryId,
            @ToolParam(required = false, description = "Id da conta (use listReferenceData)") String accountId,
            @ToolParam(required = false, description = "Vencimento a partir de (AAAA-MM-DD)") String dueDateFrom,
            @ToolParam(required = false, description = "Vencimento até (AAAA-MM-DD)") String dueDateTo,
            @ToolParam(required = false, description = "Texto livre na descrição, categoria ou contraparte") String text,
            @ToolParam(required = false, description = "Quantidade máxima de itens (1 a 50, padrão 20)") Integer limit,
            ToolContext toolContext
    ) {
        return guard.run(toolContext, "searchEntries", allowedRoles(), () -> {
            LocalDate from = ToolArguments.optionalDate(dueDateFrom, "dueDateFrom");
            LocalDate to = ToolArguments.optionalDate(dueDateTo, "dueDateTo");
            ToolArguments.requirePeriod(from, to);
            FinancialEntryFilter filter = new FinancialEntryFilter(
                    ToolArguments.optionalEnum(entryType, EntryType.class, "entryType"),
                    ToolArguments.optionalEnum(status, EntryStatus.class, "status"),
                    ToolArguments.optionalUuid(categoryId, "categoryId"),
                    ToolArguments.optionalUuid(accountId, "accountId"),
                    from,
                    to,
                    ToolArguments.optionalText(text, 100)
            );
            PagedResult<FinancialEntrySummaryView> page = listEntriesUseCase.execute(
                    filter,
                    PageQuery.of(0, ToolArguments.limit(limit, 20, MAX_RESULTS))
            );
            Function<FinancialEntrySummaryView, EntryView> mapper = viewMapper(page.items());
            List<EntryView> items = page.items().stream().map(mapper).toList();
            return new EntrySearchResult(
                    page.totalElements(),
                    items.size(),
                    sum(items, EntryView::originalAmount),
                    sum(items, EntryView::outstandingAmount),
                    items
            );
        });
    }

    @Tool(name = "getEntryDetails", description = """
            Detalhes de um lançamento pelo id, incluindo as parcelas geradas por baixas parciais.""")
    public EntryDetails getEntryDetails(
            @ToolParam(description = "Id (UUID) do lançamento") String entryId,
            ToolContext toolContext
    ) {
        return guard.run(toolContext, "getEntryDetails", allowedRoles(), () -> {
            UUID id = ToolArguments.requiredUuid(entryId, "entryId");
            FinancialEntrySummaryView summary = getEntryUseCase.getSummaryById(id);
            List<SplitView> splits = lineageUseCase.execute(id).stream()
                    .filter(node -> !node.id().equals(id))
                    .map(EntryLookupTools::toSplit)
                    .toList();
            return new EntryDetails(viewMapper(List.of(summary)).apply(summary), splits);
        });
    }

    private Function<FinancialEntrySummaryView, EntryView> viewMapper(List<FinancialEntrySummaryView> views) {
        Set<UUID> employees = insightsQueryPort.employeeCounterpartyIds(views.stream()
                .map(FinancialEntrySummaryView::counterpartyId)
                .filter(Objects::nonNull)
                .distinct()
                .toList());
        return view -> new EntryView(
                view.id(),
                view.entryType().name(),
                view.status().name(),
                view.description(),
                view.categoryName(),
                view.accountName(),
                view.counterpartyName() == null
                        ? null
                        : PersonalDataMasker.counterpartyName(view.counterpartyName(), employees.contains(view.counterpartyId())),
                view.competenceDate(),
                view.dueDate(),
                view.settlementDate(),
                view.originalAmount(),
                view.settledAmount(),
                view.outstandingAmount(),
                view.currency(),
                view.attachmentCount()
        );
    }

    private static SplitView toSplit(FinancialEntryLineageNode node) {
        return new SplitView(
                node.id(),
                node.status().name(),
                node.dueDate(),
                node.settlementDate(),
                node.originalAmount(),
                node.settledAmount(),
                node.outstandingAmount()
        );
    }

    private static BigDecimal sum(List<EntryView> items, Function<EntryView, BigDecimal> field) {
        return items.stream().map(field).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public record EntryView(
            UUID id,
            String entryType,
            String status,
            String description,
            String category,
            String account,
            String counterparty,
            LocalDate competenceDate,
            LocalDate dueDate,
            LocalDate settlementDate,
            BigDecimal originalAmount,
            BigDecimal settledAmount,
            BigDecimal outstandingAmount,
            String currency,
            int attachmentCount
    ) {
    }

    public record EntrySearchResult(
            long totalMatches,
            int returnedItems,
            BigDecimal returnedOriginalTotal,
            BigDecimal returnedOutstandingTotal,
            List<EntryView> items
    ) {
    }

    public record SplitView(
            UUID id,
            String status,
            LocalDate dueDate,
            LocalDate settlementDate,
            BigDecimal originalAmount,
            BigDecimal settledAmount,
            BigDecimal outstandingAmount
    ) {
    }

    public record EntryDetails(EntryView entry, List<SplitView> relatedSplits) {
    }
}
