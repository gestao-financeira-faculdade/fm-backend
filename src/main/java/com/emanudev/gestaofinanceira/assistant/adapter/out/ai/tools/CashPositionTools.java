package com.emanudev.gestaofinanceira.assistant.adapter.out.ai.tools;

import com.emanudev.gestaofinanceira.reference.application.usecase.GetAccountBalancesUseCase;
import com.emanudev.gestaofinanceira.reference.application.usecase.ListCategoriesUseCase;
import com.emanudev.gestaofinanceira.reference.application.usecase.ListFinancialAccountsUseCase;
import com.emanudev.gestaofinanceira.reference.domain.FinancialAccount;
import com.emanudev.gestaofinanceira.reporting.application.ExecutiveKpiResponse;
import com.emanudev.gestaofinanceira.reporting.application.GetExecutiveKpisUseCase;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
public class CashPositionTools implements AssistantToolSet {

    private final AssistantToolGuard guard;
    private final GetExecutiveKpisUseCase executiveKpisUseCase;
    private final ListFinancialAccountsUseCase listAccountsUseCase;
    private final GetAccountBalancesUseCase accountBalancesUseCase;
    private final ListCategoriesUseCase listCategoriesUseCase;

    public CashPositionTools(
            AssistantToolGuard guard,
            GetExecutiveKpisUseCase executiveKpisUseCase,
            ListFinancialAccountsUseCase listAccountsUseCase,
            GetAccountBalancesUseCase accountBalancesUseCase,
            ListCategoriesUseCase listCategoriesUseCase
    ) {
        this.guard = guard;
        this.executiveKpisUseCase = executiveKpisUseCase;
        this.listAccountsUseCase = listAccountsUseCase;
        this.accountBalancesUseCase = accountBalancesUseCase;
        this.listCategoriesUseCase = listCategoriesUseCase;
    }

    @Tool(name = "getCashOverview", description = """
            Indicadores executivos do caixa numa data de referência: saldo consolidado das contas ativas, \
            valores a receber e a pagar que vencem no dia, valores vencidos em aberto e a taxa de \
            inadimplência do mês. Valores em BRL.""")
    public CashOverview getCashOverview(
            @ToolParam(required = false, description = "Data de referência AAAA-MM-DD. Padrão: hoje.") String referenceDate,
            ToolContext toolContext
    ) {
        return guard.run(toolContext, "getCashOverview", allowedRoles(), () -> {
            LocalDate date = ToolArguments.optionalDate(referenceDate, "referenceDate");
            ExecutiveKpiResponse kpis = date == null ? executiveKpisUseCase.execute() : executiveKpisUseCase.execute(date);
            return new CashOverview(
                    kpis.referenceDate(),
                    kpis.consolidatedBalance().amount(),
                    kpis.totalReceivableToday().amount(),
                    kpis.totalPayableToday().amount(),
                    kpis.totalReceivableOverdue().amount(),
                    kpis.totalPayableOverdue().amount(),
                    kpis.monthlyDelinquencyRatePct().value(),
                    kpis.consolidatedBalance().currency()
            );
        });
    }

    @Tool(name = "getAccountBalances", description = """
            Saldo atual de cada conta financeira ativa (saldo inicial mais lançamentos já liquidados) \
            e o total somado.""")
    public AccountBalances getAccountBalances(ToolContext toolContext) {
        return guard.run(toolContext, "getAccountBalances", allowedRoles(), () -> {
            List<FinancialAccount> accounts = listAccountsUseCase.execute();
            Map<UUID, BigDecimal> balances = accountBalancesUseCase.currentBalances(accounts);
            List<AccountBalance> items = accounts.stream()
                    .map(account -> new AccountBalance(
                            account.id(),
                            account.name(),
                            account.accountType().name(),
                            account.initialBalance().currency(),
                            balances.getOrDefault(account.id(), BigDecimal.ZERO)
                    ))
                    .sorted(Comparator.comparing(AccountBalance::name))
                    .toList();
            BigDecimal total = items.stream().map(AccountBalance::balance).reduce(BigDecimal.ZERO, BigDecimal::add);
            return new AccountBalances(items, total);
        });
    }

    @Tool(name = "listReferenceData", description = """
            Lista as categorias e contas ativas com seus identificadores. Use para descobrir o id de \
            uma categoria ou conta citada pelo usuário antes de filtrar lançamentos.""")
    public ReferenceData listReferenceData(ToolContext toolContext) {
        return guard.run(toolContext, "listReferenceData", allowedRoles(), () -> new ReferenceData(
                listCategoriesUseCase.execute().stream()
                        .map(category -> new ReferenceItem(category.id(), category.name(), category.categoryType().name()))
                        .toList(),
                listAccountsUseCase.execute().stream()
                        .map(account -> new ReferenceItem(account.id(), account.name(), account.accountType().name()))
                        .toList()
        ));
    }

    public record CashOverview(
            LocalDate referenceDate,
            BigDecimal consolidatedBalance,
            BigDecimal receivableDueOnDate,
            BigDecimal payableDueOnDate,
            BigDecimal receivableOverdue,
            BigDecimal payableOverdue,
            BigDecimal monthlyDelinquencyRatePct,
            String currency
    ) {
    }

    public record AccountBalance(UUID id, String name, String accountType, String currency, BigDecimal balance) {
    }

    public record AccountBalances(List<AccountBalance> accounts, BigDecimal totalBalance) {
    }

    public record ReferenceItem(UUID id, String name, String type) {
    }

    public record ReferenceData(List<ReferenceItem> categories, List<ReferenceItem> accounts) {
    }
}
