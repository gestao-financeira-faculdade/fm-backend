package com.emanudev.gestaofinanceira.assistant.application.port.out;

import com.emanudev.gestaofinanceira.assistant.application.insight.AmountOutlier;
import com.emanudev.gestaofinanceira.assistant.application.insight.CategoryTotal;
import com.emanudev.gestaofinanceira.assistant.application.insight.CounterpartyTotal;
import com.emanudev.gestaofinanceira.assistant.application.insight.MissingAttachmentEntry;
import com.emanudev.gestaofinanceira.assistant.application.insight.PossibleDuplicate;
import com.emanudev.gestaofinanceira.entry.domain.EntryType;
import com.emanudev.gestaofinanceira.shared.application.PagedResult;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface AssistantInsightsQueryPort {

    List<CategoryTotal> totalsByCategory(LocalDate from, LocalDate to, EntryType entryType);

    List<CounterpartyTotal> totalsByCounterparty(LocalDate from, LocalDate to, EntryType entryType, int limit);

    List<AmountOutlier> amountOutliers(LocalDate from, LocalDate to, LocalDate baselineFrom, int limit);

    List<PossibleDuplicate> possibleDuplicates(LocalDate from, LocalDate to, int maxDaysApart, int limit);

    PagedResult<MissingAttachmentEntry> openPayablesMissingAttachment(LocalDate from, LocalDate to, int limit);

    Set<UUID> employeeCounterpartyIds(Collection<UUID> counterpartyIds);
}
