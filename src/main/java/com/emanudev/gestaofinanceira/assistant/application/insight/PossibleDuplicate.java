package com.emanudev.gestaofinanceira.assistant.application.insight;

import com.emanudev.gestaofinanceira.entry.domain.EntryType;
import com.emanudev.gestaofinanceira.reference.domain.CounterpartyType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record PossibleDuplicate(
        UUID firstEntryId,
        UUID secondEntryId,
        EntryType entryType,
        String counterpartyName,
        CounterpartyType counterpartyType,
        BigDecimal amount,
        LocalDate firstDueDate,
        LocalDate secondDueDate,
        String firstDescription,
        String secondDescription
) {
}
