package com.emanudev.gestaofinanceira.assistant.adapter.out.ai.tools;

import com.emanudev.gestaofinanceira.assistant.application.insight.AmountOutlier;
import com.emanudev.gestaofinanceira.assistant.application.insight.CategoryTotal;
import com.emanudev.gestaofinanceira.assistant.application.insight.CounterpartyTotal;
import com.emanudev.gestaofinanceira.assistant.application.insight.MissingAttachmentEntry;
import com.emanudev.gestaofinanceira.assistant.application.insight.PossibleDuplicate;
import com.emanudev.gestaofinanceira.assistant.application.port.out.AssistantInsightsQueryPort;
import com.emanudev.gestaofinanceira.entry.domain.EntryType;
import com.emanudev.gestaofinanceira.shared.application.PagedResult;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
public class FinancialInsightTools implements AssistantToolSet {

    static final int MAX_COMPARISON_ROWS = 25;
    static final int MAX_COUNTERPARTIES = 20;
    static final int MAX_ANOMALIES = 15;
    static final int MAX_MISSING_ATTACHMENTS = 50;
    static final int DUPLICATE_MAX_DAYS_APART = 3;

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final AssistantToolGuard guard;
    private final AssistantInsightsQueryPort insights;

    public FinancialInsightTools(AssistantToolGuard guard, AssistantInsightsQueryPort insights) {
        this.guard = guard;
        this.insights = insights;
    }

    @Tool(name = "summarizeByCategory", description = """
            Soma os lançamentos não cancelados por categoria num período, pela data de competência. \
            Retorna total e quantidade por categoria e os totais gerais a pagar e a receber. Período máximo: 12 meses.""")
    public CategorySummary summarizeByCategory(
            @ToolParam(description = "Início do período (AAAA-MM-DD)") String from,
            @ToolParam(description = "Fim do período (AAAA-MM-DD)") String to,
            @ToolParam(required = false, description = "PAYABLE ou RECEIVABLE. Vazio: ambos") String entryType,
            ToolContext toolContext
    ) {
        return guard.run(toolContext, "summarizeByCategory", allowedRoles(), () -> {
            Period period = Period.of(from, to);
            List<CategoryTotal> totals = insights.totalsByCategory(
                    period.from(), period.to(), ToolArguments.optionalEnum(entryType, EntryType.class, "entryType"));
            return new CategorySummary(
                    period.from(),
                    period.to(),
                    totalOf(totals, EntryType.PAYABLE),
                    totalOf(totals, EntryType.RECEIVABLE),
                    totals
            );
        });
    }

    @Tool(name = "comparePeriods", description = """
            Compara os totais por categoria (data de competência) entre um período atual e um período anterior. \
            Retorna a variação absoluta e percentual, ordenada pelas maiores mudanças.""")
    public PeriodComparison comparePeriods(
            @ToolParam(description = "Início do período atual (AAAA-MM-DD)") String currentFrom,
            @ToolParam(description = "Fim do período atual (AAAA-MM-DD)") String currentTo,
            @ToolParam(description = "Início do período anterior (AAAA-MM-DD)") String previousFrom,
            @ToolParam(description = "Fim do período anterior (AAAA-MM-DD)") String previousTo,
            @ToolParam(required = false, description = "PAYABLE ou RECEIVABLE. Vazio: ambos") String entryType,
            ToolContext toolContext
    ) {
        return guard.run(toolContext, "comparePeriods", allowedRoles(), () -> {
            Period current = Period.of(currentFrom, currentTo);
            Period previous = Period.of(previousFrom, previousTo);
            EntryType type = ToolArguments.optionalEnum(entryType, EntryType.class, "entryType");
            Map<String, CategoryTotal> currentTotals = byKey(insights.totalsByCategory(current.from(), current.to(), type));
            Map<String, CategoryTotal> previousTotals = byKey(insights.totalsByCategory(previous.from(), previous.to(), type));

            Map<String, CategoryTotal> keys = new LinkedHashMap<>(currentTotals);
            previousTotals.forEach(keys::putIfAbsent);
            List<CategoryVariation> variations = keys.entrySet().stream()
                    .map(entry -> variation(
                            entry.getValue(),
                            amountOf(currentTotals.get(entry.getKey())),
                            amountOf(previousTotals.get(entry.getKey()))
                    ))
                    .sorted(Comparator.comparing((CategoryVariation v) -> v.difference().abs()).reversed())
                    .limit(MAX_COMPARISON_ROWS)
                    .toList();
            return new PeriodComparison(current.from(), current.to(), previous.from(), previous.to(), variations);
        });
    }

    @Tool(name = "topCounterparties", description = """
            Maiores clientes (RECEIVABLE) ou fornecedores e demais contrapartes (PAYABLE) num período, pela data \
            de competência, com a participação percentual no total do tipo. Nomes de colaboradores são omitidos.""")
    public CounterpartyConcentration topCounterparties(
            @ToolParam(description = "Início do período (AAAA-MM-DD)") String from,
            @ToolParam(description = "Fim do período (AAAA-MM-DD)") String to,
            @ToolParam(description = "PAYABLE ou RECEIVABLE") String entryType,
            @ToolParam(required = false, description = "Quantidade (1 a 20, padrão 10)") Integer limit,
            ToolContext toolContext
    ) {
        return guard.run(toolContext, "topCounterparties", allowedRoles(), () -> {
            Period period = Period.of(from, to);
            EntryType type = ToolArguments.optionalEnum(entryType, EntryType.class, "entryType");
            if (type == null) {
                throw new AssistantToolException("Parâmetro 'entryType' é obrigatório (PAYABLE ou RECEIVABLE).");
            }
            BigDecimal typeTotal = totalOf(insights.totalsByCategory(period.from(), period.to(), type), type);
            List<CounterpartyShare> shares = insights.totalsByCounterparty(
                            period.from(), period.to(), type, ToolArguments.limit(limit, 10, MAX_COUNTERPARTIES))
                    .stream()
                    .map(item -> new CounterpartyShare(
                            PersonalDataMasker.counterpartyName(item.displayName(), item.counterpartyType()),
                            item.counterpartyType().name(),
                            item.total(),
                            item.entryCount(),
                            percentage(item.total(), typeTotal)
                    ))
                    .toList();
            return new CounterpartyConcentration(period.from(), period.to(), type.name(), typeTotal, shares);
        });
    }

    @Tool(name = "findAnomalies", description = """
            Procura lançamentos fora do padrão num período (data de vencimento): valores muito acima da média \
            da categoria nos últimos 12 meses (mais de 2,5 desvios-padrão) e possíveis duplicidades \
            (mesma contraparte, tipo e valor com vencimentos até 3 dias de diferença). São indícios para revisão, \
            não confirmações de erro.""")
    public AnomalyReport findAnomalies(
            @ToolParam(description = "Início do período (AAAA-MM-DD)") String from,
            @ToolParam(description = "Fim do período (AAAA-MM-DD)") String to,
            ToolContext toolContext
    ) {
        return guard.run(toolContext, "findAnomalies", allowedRoles(), () -> {
            Period period = Period.of(from, to);
            List<AmountOutlier> outliers = insights.amountOutliers(
                    period.from(), period.to(), period.to().minusMonths(12), MAX_ANOMALIES);
            List<DuplicateCandidate> duplicates = insights.possibleDuplicates(
                            period.from(), period.to(), DUPLICATE_MAX_DAYS_APART, MAX_ANOMALIES)
                    .stream()
                    .map(FinancialInsightTools::toCandidate)
                    .toList();
            return new AnomalyReport(period.from(), period.to(), outliers, duplicates);
        });
    }

    @Tool(name = "listMissingAttachments", description = """
            Lançamentos a pagar em aberto que exigem nota fiscal e ainda não têm anexo (categoria que exige \
            anexo, categoria Impostos ou valor a partir de R$ 5.000,00). Sem o anexo a baixa é bloqueada.""")
    public MissingAttachments listMissingAttachments(
            @ToolParam(required = false, description = "Vencimento a partir de (AAAA-MM-DD)") String dueDateFrom,
            @ToolParam(required = false, description = "Vencimento até (AAAA-MM-DD)") String dueDateTo,
            ToolContext toolContext
    ) {
        return guard.run(toolContext, "listMissingAttachments", allowedRoles(), () -> {
            LocalDate from = ToolArguments.optionalDate(dueDateFrom, "dueDateFrom");
            LocalDate to = ToolArguments.optionalDate(dueDateTo, "dueDateTo");
            ToolArguments.requirePeriod(from, to);
            PagedResult<MissingAttachmentEntry> page = insights.openPayablesMissingAttachment(from, to, MAX_MISSING_ATTACHMENTS);
            BigDecimal returnedTotal = page.items().stream()
                    .map(MissingAttachmentEntry::amount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            return new MissingAttachments(page.totalElements(), returnedTotal, page.items());
        });
    }

    private static DuplicateCandidate toCandidate(PossibleDuplicate duplicate) {
        return new DuplicateCandidate(
                duplicate.firstEntryId(),
                duplicate.secondEntryId(),
                duplicate.entryType().name(),
                PersonalDataMasker.counterpartyName(duplicate.counterpartyName(), duplicate.counterpartyType()),
                duplicate.amount(),
                duplicate.firstDueDate(),
                duplicate.secondDueDate(),
                duplicate.firstDescription(),
                duplicate.secondDescription()
        );
    }

    private static Map<String, CategoryTotal> byKey(List<CategoryTotal> totals) {
        return totals.stream().collect(Collectors.toMap(
                total -> total.entryType() + "|" + total.categoryName(),
                total -> total,
                (first, second) -> first,
                LinkedHashMap::new
        ));
    }

    private static CategoryVariation variation(CategoryTotal key, BigDecimal current, BigDecimal previous) {
        BigDecimal difference = current.subtract(previous);
        BigDecimal pct = previous.signum() == 0
                ? null
                : difference.multiply(HUNDRED).divide(previous, 1, RoundingMode.HALF_UP);
        return new CategoryVariation(key.categoryName(), key.entryType().name(), current, previous, difference, pct);
    }

    private static BigDecimal amountOf(CategoryTotal total) {
        return total == null ? BigDecimal.ZERO : total.total();
    }

    private static BigDecimal totalOf(List<CategoryTotal> totals, EntryType type) {
        return totals.stream()
                .filter(total -> total.entryType() == type)
                .map(CategoryTotal::total)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal percentage(BigDecimal part, BigDecimal whole) {
        return whole.signum() == 0 ? BigDecimal.ZERO : part.multiply(HUNDRED).divide(whole, 1, RoundingMode.HALF_UP);
    }

    private record Period(LocalDate from, LocalDate to) {

        static Period of(String from, String to) {
            LocalDate start = ToolArguments.requiredDate(from, "from");
            LocalDate end = ToolArguments.requiredDate(to, "to");
            ToolArguments.requirePeriod(start, end);
            return new Period(start, end);
        }
    }

    public record CategorySummary(
            LocalDate from,
            LocalDate to,
            BigDecimal totalPayable,
            BigDecimal totalReceivable,
            List<CategoryTotal> categories
    ) {
    }

    public record CategoryVariation(
            String category,
            String entryType,
            BigDecimal currentTotal,
            BigDecimal previousTotal,
            BigDecimal difference,
            BigDecimal variationPct
    ) {
    }

    public record PeriodComparison(
            LocalDate currentFrom,
            LocalDate currentTo,
            LocalDate previousFrom,
            LocalDate previousTo,
            List<CategoryVariation> categories
    ) {
    }

    public record CounterpartyShare(
            String counterparty,
            String counterpartyType,
            BigDecimal total,
            long entryCount,
            BigDecimal sharePct
    ) {
    }

    public record CounterpartyConcentration(
            LocalDate from,
            LocalDate to,
            String entryType,
            BigDecimal typeTotal,
            List<CounterpartyShare> counterparties
    ) {
    }

    public record DuplicateCandidate(
            UUID firstEntryId,
            UUID secondEntryId,
            String entryType,
            String counterparty,
            BigDecimal amount,
            LocalDate firstDueDate,
            LocalDate secondDueDate,
            String firstDescription,
            String secondDescription
    ) {
    }

    public record AnomalyReport(
            LocalDate from,
            LocalDate to,
            List<AmountOutlier> unusualAmounts,
            List<DuplicateCandidate> possibleDuplicates
    ) {
    }

    public record MissingAttachments(long totalEntries, BigDecimal returnedTotal, List<MissingAttachmentEntry> entries) {
    }
}
