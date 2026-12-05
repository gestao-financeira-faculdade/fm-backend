package com.emanudev.gestaofinanceira.assistant.application.insight;

import com.emanudev.gestaofinanceira.entry.domain.EntryType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record AmountOutlier(
        UUID entryId,
        String description,
        String categoryName,
        EntryType entryType,
        LocalDate dueDate,
        BigDecimal amount,
        BigDecimal categoryAverage,
        BigDecimal standardDeviations
) {
}
