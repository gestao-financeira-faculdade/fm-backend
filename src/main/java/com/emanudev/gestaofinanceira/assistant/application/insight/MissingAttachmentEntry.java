package com.emanudev.gestaofinanceira.assistant.application.insight;

import com.emanudev.gestaofinanceira.entry.domain.EntryStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record MissingAttachmentEntry(
        UUID entryId,
        String description,
        String categoryName,
        EntryStatus status,
        LocalDate dueDate,
        BigDecimal amount
) {
}
