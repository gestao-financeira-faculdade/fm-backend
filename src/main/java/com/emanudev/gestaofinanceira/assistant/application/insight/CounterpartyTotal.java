package com.emanudev.gestaofinanceira.assistant.application.insight;

import com.emanudev.gestaofinanceira.reference.domain.CounterpartyType;
import java.math.BigDecimal;
import java.util.UUID;

public record CounterpartyTotal(
        UUID counterpartyId,
        String displayName,
        CounterpartyType counterpartyType,
        BigDecimal total,
        long entryCount
) {
}
