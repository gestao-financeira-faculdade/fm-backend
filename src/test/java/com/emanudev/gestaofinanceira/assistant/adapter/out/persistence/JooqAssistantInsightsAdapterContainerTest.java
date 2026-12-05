package com.emanudev.gestaofinanceira.assistant.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.emanudev.gestaofinanceira.assistant.application.insight.AmountOutlier;
import com.emanudev.gestaofinanceira.assistant.application.insight.CategoryTotal;
import com.emanudev.gestaofinanceira.assistant.application.insight.CounterpartyTotal;
import com.emanudev.gestaofinanceira.assistant.application.insight.MissingAttachmentEntry;
import com.emanudev.gestaofinanceira.assistant.application.insight.PossibleDuplicate;
import com.emanudev.gestaofinanceira.entry.domain.EntryType;
import com.emanudev.gestaofinanceira.reference.domain.CounterpartyType;
import com.emanudev.gestaofinanceira.shared.application.PagedResult;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@EnabledIf("isDockerAvailable")
class JooqAssistantInsightsAdapterContainerTest {

    private static final String ACCOUNT = "01950000-0000-7000-8000-000000000001";
    private static final String TAXES = "01950000-0000-7000-8000-000000000101";
    private static final String SUPPLIERS = "01950000-0000-7000-8000-000000000102";
    private static final String PAYROLL = "01950000-0000-7000-8000-000000000103";
    private static final String CONTRACTS = "01950000-0000-7000-8000-000000000105";
    private static final String TAX_AUTHORITY = "01950000-0000-7000-8000-000000000201";
    private static final String CLOUD_CORP = "01950000-0000-7000-8000-000000000202";
    private static final String ENTERPRISE = "01950000-0000-7000-8000-000000000203";
    private static final String EMPLOYEE = "01950000-0000-7000-8000-000000000204";

    private static final UUID OUTLIER_ID = UUID.fromString("01960000-0000-7000-8000-000000000001");
    private static final UUID DUPLICATE_A = UUID.fromString("01960000-0000-7000-8000-000000000002");
    private static final UUID DUPLICATE_B = UUID.fromString("01960000-0000-7000-8000-000000000003");
    private static final UUID CANCELLED_COPY = UUID.fromString("01960000-0000-7000-8000-000000000004");
    private static final UUID TAX_WITHOUT_ATTACHMENT = UUID.fromString("01960000-0000-7000-8000-000000000005");
    private static final UUID TAX_WITH_ATTACHMENT = UUID.fromString("01960000-0000-7000-8000-000000000006");

    private static final LocalDate MARCH_START = LocalDate.of(2026, 3, 1);
    private static final LocalDate MARCH_END = LocalDate.of(2026, 3, 31);

    private static PostgreSQLContainer postgres;
    private static JooqAssistantInsightsAdapter adapter;

    static boolean isDockerAvailable() {
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable t) {
            return false;
        }
    }

    @BeforeAll
    static void startDatabase() {
        postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"));
        postgres.start();
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
        DSLContext dsl = DSL.using(dataSource, SQLDialect.POSTGRES);
        seed(dsl);
        adapter = new JooqAssistantInsightsAdapter(dsl);
    }

    @AfterAll
    static void stopDatabase() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    @Test
    void shouldTotalNonCancelledEntriesByCategoryUsingCompetenceDate() {
        List<CategoryTotal> totals = adapter.totalsByCategory(MARCH_START, MARCH_END, null);

        assertThat(totals).extracting(CategoryTotal::categoryName, CategoryTotal::total, CategoryTotal::entryCount)
                .containsExactly(
                        tuple("Fornecedores Operacionais", new BigDecimal("11400.00"), 3L),
                        tuple("Receita de Mensalidades / Contratos", new BigDecimal("8000.00"), 1L),
                        tuple("Folha e Encargos", new BigDecimal("3000.00"), 1L),
                        tuple("Impostos", new BigDecimal("1500.00"), 2L)
                );
        assertThat(adapter.totalsByCategory(MARCH_START, MARCH_END, EntryType.RECEIVABLE))
                .extracting(CategoryTotal::entryType)
                .containsOnly(EntryType.RECEIVABLE);
    }

    @Test
    void shouldRankCounterpartiesWithTypeForMasking() {
        List<CounterpartyTotal> totals = adapter.totalsByCounterparty(MARCH_START, MARCH_END, EntryType.PAYABLE, 10);

        assertThat(totals).extracting(CounterpartyTotal::displayName, CounterpartyTotal::counterpartyType, CounterpartyTotal::total)
                .containsExactly(
                        tuple("CloudCorp", CounterpartyType.SUPPLIER, new BigDecimal("11400.00")),
                        tuple("João da Silva", CounterpartyType.EMPLOYEE, new BigDecimal("3000.00")),
                        tuple("Receita Federal", CounterpartyType.GOVERNMENT, new BigDecimal("1500.00"))
                );
        assertThat(adapter.totalsByCounterparty(MARCH_START, MARCH_END, EntryType.PAYABLE, 1)).hasSize(1);
    }

    @Test
    void shouldFlagAmountsFarAboveTheCategoryBaseline() {
        List<AmountOutlier> outliers = adapter.amountOutliers(MARCH_START, MARCH_END, MARCH_END.minusMonths(12), 10);

        assertThat(outliers).singleElement().satisfies(outlier -> {
            assertThat(outlier.entryId()).isEqualTo(OUTLIER_ID);
            assertThat(outlier.categoryName()).isEqualTo("Fornecedores Operacionais");
            assertThat(outlier.amount()).isEqualByComparingTo("9000.00");
            assertThat(outlier.standardDeviations()).isGreaterThan(new BigDecimal("2.5"));
        });
    }

    @Test
    void shouldFindSameAmountSameCounterpartyEntriesDaysApartIgnoringCancelled() {
        List<PossibleDuplicate> duplicates = adapter.possibleDuplicates(MARCH_START, MARCH_END, 3, 10);

        assertThat(duplicates).singleElement().satisfies(duplicate -> {
            assertThat(List.of(duplicate.firstEntryId(), duplicate.secondEntryId()))
                    .containsExactlyInAnyOrder(DUPLICATE_A, DUPLICATE_B)
                    .doesNotContain(CANCELLED_COPY);
            assertThat(duplicate.counterpartyName()).isEqualTo("CloudCorp");
            assertThat(duplicate.amount()).isEqualByComparingTo("1200.00");
        });
    }

    @Test
    void shouldListOpenPayablesThatWillNeedAnAttachment() {
        PagedResult<MissingAttachmentEntry> missing = adapter.openPayablesMissingAttachment(null, null, 50);

        assertThat(missing.totalElements()).isEqualTo(2);
        assertThat(missing.items()).extracting(MissingAttachmentEntry::entryId)
                .containsExactly(OUTLIER_ID, TAX_WITHOUT_ATTACHMENT)
                .doesNotContain(TAX_WITH_ATTACHMENT);
        assertThat(adapter.openPayablesMissingAttachment(LocalDate.of(2026, 3, 18), null, 50).items())
                .extracting(MissingAttachmentEntry::entryId)
                .containsExactly(TAX_WITHOUT_ATTACHMENT);
    }

    @Test
    void shouldIdentifyEmployeeCounterparties() {
        assertThat(adapter.employeeCounterpartyIds(List.of(UUID.fromString(CLOUD_CORP), UUID.fromString(EMPLOYEE))))
                .containsExactly(UUID.fromString(EMPLOYEE));
        assertThat(adapter.employeeCounterpartyIds(List.of())).isEmpty();
    }

    private static void seed(DSLContext dsl) {
        dsl.execute("""
                INSERT INTO counterparties (id, legal_name, trade_name, tax_id, counterparty_type)
                VALUES (?::uuid, 'João da Silva', NULL, '52998224725', 'EMPLOYEE')""", EMPLOYEE);

        for (int month = 0; month < 10; month++) {
            LocalDate due = LocalDate.of(2025, 5, 10).plusMonths(month);
            String amount = month % 2 == 0 ? "900.00" : "1100.00";
            insertEntry(dsl, UUID.randomUUID(), SUPPLIERS, CLOUD_CORP, "PAYABLE", "PAID",
                    "Mensalidade cloud", due, amount);
        }
        insertEntry(dsl, OUTLIER_ID, SUPPLIERS, CLOUD_CORP, "PAYABLE", "PENDING",
                "Licenças anuais", LocalDate.of(2026, 3, 10), "9000.00");
        insertEntry(dsl, DUPLICATE_A, SUPPLIERS, CLOUD_CORP, "PAYABLE", "PENDING",
                "Servidor dedicado", LocalDate.of(2026, 3, 15), "1200.00");
        insertEntry(dsl, DUPLICATE_B, SUPPLIERS, CLOUD_CORP, "PAYABLE", "PENDING",
                "Servidor dedicado março", LocalDate.of(2026, 3, 17), "1200.00");
        insertEntry(dsl, CANCELLED_COPY, SUPPLIERS, CLOUD_CORP, "PAYABLE", "CANCELLED",
                "Servidor dedicado (lançado em dobro)", LocalDate.of(2026, 3, 16), "1200.00");
        insertEntry(dsl, UUID.randomUUID(), PAYROLL, EMPLOYEE, "PAYABLE", "PAID",
                "Salário março", LocalDate.of(2026, 3, 5), "3000.00");
        insertEntry(dsl, TAX_WITHOUT_ATTACHMENT, TAXES, TAX_AUTHORITY, "PAYABLE", "PENDING",
                "DARF março", LocalDate.of(2026, 3, 20), "800.00");
        insertEntry(dsl, TAX_WITH_ATTACHMENT, TAXES, TAX_AUTHORITY, "PAYABLE", "OVERDUE",
                "ISS março", LocalDate.of(2026, 3, 12), "700.00");
        insertEntry(dsl, UUID.randomUUID(), CONTRACTS, ENTERPRISE, "RECEIVABLE", "RECEIVED",
                "Contrato março", LocalDate.of(2026, 3, 8), "8000.00");
        insertEntry(dsl, UUID.randomUUID(), CONTRACTS, ENTERPRISE, "RECEIVABLE", "RECEIVED",
                "Contrato fevereiro", LocalDate.of(2026, 2, 8), "5000.00");

        dsl.execute("""
                INSERT INTO fiscal_attachments (entry_id, original_file_name, storage_key, content_type, file_size_bytes, sha256_checksum)
                VALUES (?::uuid, 'iss.pdf', 'attachments/iss.pdf', 'application/pdf', 1024, ?)""",
                TAX_WITH_ATTACHMENT.toString(), "a".repeat(64));
    }

    private static void insertEntry(
            DSLContext dsl,
            UUID id,
            String categoryId,
            String counterpartyId,
            String type,
            String status,
            String description,
            LocalDate dueDate,
            String amount
    ) {
        boolean settled = "PAID".equals(status) || "RECEIVED".equals(status);
        dsl.execute("""
                INSERT INTO financial_entries (id, account_id, category_id, counterparty_id, entry_type, status, description,
                    competence_date, due_date, original_amount, settlement_date, settled_amount)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, ?, ?, ?, ?, ?, ?::numeric, ?, ?::numeric)""",
                id.toString(), ACCOUNT, categoryId, counterpartyId, type, status, description,
                dueDate, dueDate, amount, settled ? dueDate : null, settled ? amount : null);
    }
}
