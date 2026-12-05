package com.emanudev.gestaofinanceira.assistant.adapter.out.persistence;

import com.emanudev.gestaofinanceira.assistant.application.insight.AmountOutlier;
import com.emanudev.gestaofinanceira.assistant.application.insight.CategoryTotal;
import com.emanudev.gestaofinanceira.assistant.application.insight.CounterpartyTotal;
import com.emanudev.gestaofinanceira.assistant.application.insight.MissingAttachmentEntry;
import com.emanudev.gestaofinanceira.assistant.application.insight.PossibleDuplicate;
import com.emanudev.gestaofinanceira.assistant.application.port.out.AssistantInsightsQueryPort;
import com.emanudev.gestaofinanceira.entry.domain.EntryStatus;
import com.emanudev.gestaofinanceira.entry.domain.EntryType;
import com.emanudev.gestaofinanceira.entry.domain.FinancialEntry;
import com.emanudev.gestaofinanceira.reference.domain.CounterpartyType;
import com.emanudev.gestaofinanceira.shared.application.PagedResult;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class JooqAssistantInsightsAdapter implements AssistantInsightsQueryPort {

    private static final String CANCELLED = EntryStatus.CANCELLED.name();
    private static final BigDecimal OUTLIER_THRESHOLD_DEVIATIONS = new BigDecimal("2.5");
    private static final int OUTLIER_MIN_SAMPLES = 5;

    private static final Table<Record> FE = DSL.table(DSL.name("financial_entries")).as("fe");
    private static final Table<Record> FE2 = DSL.table(DSL.name("financial_entries")).as("fe2");
    private static final Table<Record> ROOT = DSL.table(DSL.name("financial_entries")).as("root");
    private static final Table<Record> C = DSL.table(DSL.name("categories")).as("c");
    private static final Table<Record> CP = DSL.table(DSL.name("counterparties")).as("cp");
    private static final Table<Record> ATT = DSL.table(DSL.name("fiscal_attachments")).as("att");

    private final DSLContext dsl;

    public JooqAssistantInsightsAdapter(DSLContext dsl) {
        this.dsl = Objects.requireNonNull(dsl, "dsl must not be null");
    }

    @Override
    public List<CategoryTotal> totalsByCategory(LocalDate from, LocalDate to, EntryType entryType) {
        Field<String> categoryName = DSL.field(DSL.name("c", "name"), String.class);
        Field<String> type = entryField("fe", "entry_type", String.class);
        Field<BigDecimal> total = DSL.sum(amount("fe")).as("total");
        Field<Integer> count = DSL.count().as("entry_count");

        return dsl.select(categoryName, type, total, count)
                .from(FE)
                .join(C).on(DSL.field(DSL.name("c", "id"), UUID.class).eq(entryField("fe", "category_id", UUID.class)))
                .where(notCancelled("fe"))
                .and(competenceBetween(from, to))
                .and(entryTypeCondition("fe", entryType))
                .groupBy(categoryName, type)
                .orderBy(DSL.sum(amount("fe")).desc())
                .fetch(row -> new CategoryTotal(
                        row.get(categoryName),
                        EntryType.valueOf(row.get(type)),
                        nonNull(row.get(total)),
                        row.get(count)
                ));
    }

    @Override
    public List<CounterpartyTotal> totalsByCounterparty(LocalDate from, LocalDate to, EntryType entryType, int limit) {
        Field<UUID> counterpartyId = DSL.field(DSL.name("cp", "id"), UUID.class);
        Field<String> displayName = DSL.coalesce(
                DSL.field(DSL.name("cp", "trade_name"), String.class),
                DSL.field(DSL.name("cp", "legal_name"), String.class)
        ).as("display_name");
        Field<String> counterpartyType = DSL.field(DSL.name("cp", "counterparty_type"), String.class);
        Field<BigDecimal> total = DSL.sum(amount("fe")).as("total");
        Field<Integer> count = DSL.count().as("entry_count");

        return dsl.select(counterpartyId, displayName, counterpartyType, total, count)
                .from(FE)
                .join(CP).on(counterpartyId.eq(entryField("fe", "counterparty_id", UUID.class)))
                .where(notCancelled("fe"))
                .and(competenceBetween(from, to))
                .and(entryTypeCondition("fe", entryType))
                .groupBy(
                        counterpartyId,
                        DSL.field(DSL.name("cp", "trade_name")),
                        DSL.field(DSL.name("cp", "legal_name")),
                        counterpartyType
                )
                .orderBy(DSL.sum(amount("fe")).desc())
                .limit(limit)
                .fetch(row -> new CounterpartyTotal(
                        row.get(counterpartyId),
                        row.get(displayName),
                        CounterpartyType.valueOf(row.get(counterpartyType)),
                        nonNull(row.get(total)),
                        row.get(count)
                ));
    }

    @Override
    public List<AmountOutlier> amountOutliers(LocalDate from, LocalDate to, LocalDate baselineFrom, int limit) {
        Field<UUID> statsCategory = DSL.field(DSL.name("category_id"), UUID.class);
        Field<String> statsType = DSL.field(DSL.name("entry_type"), String.class);
        Field<BigDecimal> statsAmount = DSL.field(DSL.name("original_amount"), BigDecimal.class);
        Table<?> stats = dsl.select(
                        statsCategory,
                        statsType,
                        DSL.avg(statsAmount).as("avg_amount"),
                        DSL.stddevSamp(statsAmount).as("stddev_amount"),
                        DSL.count().as("samples")
                )
                .from(DSL.table(DSL.name("financial_entries")))
                .where(DSL.field(DSL.name("status"), String.class).ne(CANCELLED))
                .and(DSL.field(DSL.name("due_date"), LocalDate.class).between(baselineFrom, to))
                .groupBy(statsCategory, statsType)
                .asTable("s");

        Field<BigDecimal> average = stats.field("avg_amount", BigDecimal.class);
        Field<BigDecimal> deviation = stats.field("stddev_amount", BigDecimal.class);
        Field<Integer> samples = stats.field("samples", Integer.class);
        Field<BigDecimal> entryAmount = amount("fe");
        Field<BigDecimal> deviations = entryAmount.minus(average).div(deviation).as("deviations");

        return dsl.select(
                        entryField("fe", "id", UUID.class),
                        entryField("fe", "description", String.class),
                        DSL.field(DSL.name("c", "name"), String.class),
                        entryField("fe", "entry_type", String.class),
                        entryField("fe", "due_date", LocalDate.class),
                        entryAmount,
                        average,
                        deviations
                )
                .from(FE)
                .join(stats).on(stats.field("category_id", UUID.class).eq(entryField("fe", "category_id", UUID.class)))
                .and(stats.field("entry_type", String.class).eq(entryField("fe", "entry_type", String.class)))
                .join(C).on(DSL.field(DSL.name("c", "id"), UUID.class).eq(entryField("fe", "category_id", UUID.class)))
                .where(notCancelled("fe"))
                .and(entryField("fe", "due_date", LocalDate.class).between(from, to))
                .and(samples.ge(OUTLIER_MIN_SAMPLES))
                .and(deviation.gt(BigDecimal.ZERO))
                .and(entryAmount.gt(average.plus(deviation.times(OUTLIER_THRESHOLD_DEVIATIONS))))
                .orderBy(DSL.field(DSL.name("deviations")).desc())
                .limit(limit)
                .fetch(row -> new AmountOutlier(
                        row.get(entryField("fe", "id", UUID.class)),
                        row.get(entryField("fe", "description", String.class)),
                        row.get(DSL.field(DSL.name("c", "name"), String.class)),
                        EntryType.valueOf(row.get(entryField("fe", "entry_type", String.class))),
                        row.get(entryField("fe", "due_date", LocalDate.class)),
                        row.get(entryAmount),
                        scale(row.get(average)),
                        nonNull(row.get(deviations)).setScale(1, RoundingMode.HALF_UP)
                ));
    }

    @Override
    public List<PossibleDuplicate> possibleDuplicates(LocalDate from, LocalDate to, int maxDaysApart, int limit) {
        Field<LocalDate> firstDue = entryField("fe", "due_date", LocalDate.class);
        Field<LocalDate> secondDue = entryField("fe2", "due_date", LocalDate.class);
        Field<UUID> firstId = entryField("fe", "id", UUID.class);
        Field<UUID> secondId = entryField("fe2", "id", UUID.class);
        Field<String> counterpartyName = DSL.coalesce(
                DSL.field(DSL.name("cp", "trade_name"), String.class),
                DSL.field(DSL.name("cp", "legal_name"), String.class)
        ).as("counterparty_name");
        Field<String> counterpartyType = DSL.field(DSL.name("cp", "counterparty_type"), String.class);
        Field<String> firstDescription = entryField("fe", "description", String.class);
        Field<String> secondDescription = entryField("fe2", "description", String.class).as("second_description");

        return dsl.select(
                        firstId,
                        secondId.as("second_id"),
                        entryField("fe", "entry_type", String.class),
                        counterpartyName,
                        counterpartyType,
                        amount("fe"),
                        firstDue,
                        secondDue.as("second_due_date"),
                        firstDescription,
                        secondDescription
                )
                .from(FE)
                .join(FE2)
                .on(entryField("fe2", "counterparty_id", UUID.class).eq(entryField("fe", "counterparty_id", UUID.class)))
                .and(entryField("fe2", "entry_type", String.class).eq(entryField("fe", "entry_type", String.class)))
                .and(amount("fe2").eq(amount("fe")))
                .and(secondId.gt(firstId))
                .and(DSL.abs(DSL.localDateDiff(firstDue, secondDue)).le(maxDaysApart))
                .and(lineageRoot("fe2").ne(lineageRoot("fe")))
                .join(CP).on(DSL.field(DSL.name("cp", "id"), UUID.class).eq(entryField("fe", "counterparty_id", UUID.class)))
                .where(notCancelled("fe"))
                .and(notCancelled("fe2"))
                .and(firstDue.between(from, to))
                .orderBy(firstDue.desc())
                .limit(limit)
                .fetch(row -> new PossibleDuplicate(
                        row.get(firstId),
                        row.get("second_id", UUID.class),
                        EntryType.valueOf(row.get(entryField("fe", "entry_type", String.class))),
                        row.get(counterpartyName),
                        CounterpartyType.valueOf(row.get(counterpartyType)),
                        row.get(amount("fe")),
                        row.get(firstDue),
                        row.get("second_due_date", LocalDate.class),
                        row.get(firstDescription),
                        row.get(secondDescription)
                ));
    }

    @Override
    public PagedResult<MissingAttachmentEntry> openPayablesMissingAttachment(LocalDate from, LocalDate to, int limit) {
        Field<String> categoryName = DSL.field(DSL.name("c", "name"), String.class);
        Field<BigDecimal> rootAmount = DSL.coalesce(amount("root"), amount("fe"));
        Condition requiresAttachment = DSL.field(DSL.name("c", "requires_attachment_always"), Boolean.class).isTrue()
                .or(DSL.lower(DSL.trim(categoryName)).eq("impostos"))
                .or(amount("fe").ge(FinancialEntry.FISCAL_ATTACHMENT_THRESHOLD))
                .or(rootAmount.ge(FinancialEntry.FISCAL_ATTACHMENT_THRESHOLD));
        Condition withoutAttachment = DSL.notExists(DSL.selectOne()
                .from(ATT)
                .where(DSL.field(DSL.name("att", "entry_id"), UUID.class).eq(entryField("fe", "id", UUID.class))));
        Condition condition = entryField("fe", "entry_type", String.class).eq(EntryType.PAYABLE.name())
                .and(entryField("fe", "status", String.class).in(EntryStatus.PENDING.name(), EntryStatus.OVERDUE.name()))
                .and(requiresAttachment)
                .and(withoutAttachment)
                .and(dueDateRange(from, to));

        long total = dsl.selectCount()
                .from(FE)
                .join(C).on(DSL.field(DSL.name("c", "id"), UUID.class).eq(entryField("fe", "category_id", UUID.class)))
                .leftJoin(ROOT).on(entryField("root", "id", UUID.class).eq(entryField("fe", "root_entry_id", UUID.class)))
                .where(condition)
                .fetchOne(0, Long.class);

        List<MissingAttachmentEntry> items = dsl.select(
                        entryField("fe", "id", UUID.class),
                        entryField("fe", "description", String.class),
                        categoryName,
                        entryField("fe", "status", String.class),
                        entryField("fe", "due_date", LocalDate.class),
                        amount("fe")
                )
                .from(FE)
                .join(C).on(DSL.field(DSL.name("c", "id"), UUID.class).eq(entryField("fe", "category_id", UUID.class)))
                .leftJoin(ROOT).on(entryField("root", "id", UUID.class).eq(entryField("fe", "root_entry_id", UUID.class)))
                .where(condition)
                .orderBy(entryField("fe", "due_date", LocalDate.class).asc())
                .limit(limit)
                .fetch(row -> new MissingAttachmentEntry(
                        row.get(entryField("fe", "id", UUID.class)),
                        row.get(entryField("fe", "description", String.class)),
                        row.get(categoryName),
                        EntryStatus.valueOf(row.get(entryField("fe", "status", String.class))),
                        row.get(entryField("fe", "due_date", LocalDate.class)),
                        row.get(amount("fe"))
                ));
        return PagedResult.of(items, total, 0, Math.max(1, limit));
    }

    @Override
    public Set<UUID> employeeCounterpartyIds(Collection<UUID> counterpartyIds) {
        if (counterpartyIds == null || counterpartyIds.isEmpty()) {
            return Set.of();
        }
        Field<UUID> id = DSL.field(DSL.name("id"), UUID.class);
        return new HashSet<>(dsl.select(id)
                .from(DSL.table(DSL.name("counterparties")))
                .where(id.in(counterpartyIds))
                .and(DSL.field(DSL.name("counterparty_type"), String.class).eq(CounterpartyType.EMPLOYEE.name()))
                .fetch(id));
    }

    private static <T> Field<T> entryField(String alias, String column, Class<T> type) {
        return DSL.field(DSL.name(alias, column), type);
    }

    private static Field<BigDecimal> amount(String alias) {
        return entryField(alias, "original_amount", BigDecimal.class);
    }

    private static Field<UUID> lineageRoot(String alias) {
        return DSL.coalesce(entryField(alias, "root_entry_id", UUID.class), entryField(alias, "id", UUID.class));
    }

    private static Condition notCancelled(String alias) {
        return entryField(alias, "status", String.class).ne(CANCELLED);
    }

    private static Condition competenceBetween(LocalDate from, LocalDate to) {
        return entryField("fe", "competence_date", LocalDate.class).between(from, to);
    }

    private static Condition dueDateRange(LocalDate from, LocalDate to) {
        Field<LocalDate> dueDate = entryField("fe", "due_date", LocalDate.class);
        Condition condition = DSL.trueCondition();
        if (from != null) {
            condition = condition.and(dueDate.ge(from));
        }
        if (to != null) {
            condition = condition.and(dueDate.le(to));
        }
        return condition;
    }

    private static Condition entryTypeCondition(String alias, EntryType entryType) {
        return entryType == null
                ? DSL.trueCondition()
                : entryField(alias, "entry_type", String.class).eq(entryType.name());
    }

    private static BigDecimal nonNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static BigDecimal scale(BigDecimal value) {
        return nonNull(value).setScale(2, RoundingMode.HALF_UP);
    }
}
