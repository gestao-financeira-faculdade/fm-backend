package com.emanudev.gestaofinanceira.assistant.adapter.out.ai.tools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.emanudev.gestaofinanceira.entry.domain.EntryType;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class ToolArgumentsTest {

    @Test
    void shouldParseOptionalValues() {
        assertThat(ToolArguments.optionalDate("2026-03-01", "from")).isEqualTo(LocalDate.of(2026, 3, 1));
        assertThat(ToolArguments.optionalDate(" ", "from")).isNull();
        assertThat(ToolArguments.optionalEnum("payable", EntryType.class, "entryType")).isEqualTo(EntryType.PAYABLE);
        assertThat(ToolArguments.limit(500, 20, 50)).isEqualTo(50);
        assertThat(ToolArguments.limit(null, 20, 50)).isEqualTo(20);
    }

    @Test
    void shouldRejectMalformedArguments() {
        assertThatThrownBy(() -> ToolArguments.optionalDate("01/03/2026", "from"))
                .isInstanceOf(AssistantToolException.class);
        assertThatThrownBy(() -> ToolArguments.optionalEnum("DROP TABLE", EntryType.class, "entryType"))
                .isInstanceOf(AssistantToolException.class);
        assertThatThrownBy(() -> ToolArguments.optionalUuid("1 OR 1=1", "entryId"))
                .isInstanceOf(AssistantToolException.class);
    }

    @Test
    void shouldRejectInvertedOrTooLongPeriods() {
        assertThatThrownBy(() -> ToolArguments.requirePeriod(LocalDate.of(2026, 5, 1), LocalDate.of(2026, 4, 1)))
                .isInstanceOf(AssistantToolException.class);
        assertThatThrownBy(() -> ToolArguments.requirePeriod(LocalDate.of(2024, 1, 1), LocalDate.of(2026, 1, 1)))
                .isInstanceOf(AssistantToolException.class);
    }
}
