package com.emanudev.gestaofinanceira.assistant.application.insight;

import com.emanudev.gestaofinanceira.entry.domain.EntryType;
import java.math.BigDecimal;

public record CategoryTotal(String categoryName, EntryType entryType, BigDecimal total, long entryCount) {
}
