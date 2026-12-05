package com.emanudev.gestaofinanceira.assistant.adapter.out.ai.tools;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.UUID;

final class ToolArguments {

    static final long MAX_PERIOD_DAYS = 366;

    private ToolArguments() {
    }

    static LocalDate optionalDate(String value, String name) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException ex) {
            throw new AssistantToolException("Parâmetro '" + name + "' deve estar no formato AAAA-MM-DD.");
        }
    }

    static LocalDate requiredDate(String value, String name) {
        LocalDate date = optionalDate(value, name);
        if (date == null) {
            throw new AssistantToolException("Parâmetro '" + name + "' é obrigatório (AAAA-MM-DD).");
        }
        return date;
    }

    static void requirePeriod(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            return;
        }
        if (to.isBefore(from)) {
            throw new AssistantToolException("A data final não pode ser anterior à data inicial.");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_PERIOD_DAYS) {
            throw new AssistantToolException("O período máximo por consulta é de 12 meses.");
        }
    }

    static <E extends Enum<E>> E optionalEnum(String value, Class<E> type, String name) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new AssistantToolException("Valor inválido para '" + name + "'.");
        }
    }

    static UUID optionalUuid(String value, String name) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException ex) {
            throw new AssistantToolException("Parâmetro '" + name + "' deve ser um identificador (UUID) válido.");
        }
    }

    static UUID requiredUuid(String value, String name) {
        UUID uuid = optionalUuid(value, name);
        if (uuid == null) {
            throw new AssistantToolException("Parâmetro '" + name + "' é obrigatório.");
        }
        return uuid;
    }

    static int limit(Integer value, int defaultValue, int max) {
        if (value == null || value < 1) {
            return defaultValue;
        }
        return Math.min(value, max);
    }

    static String optionalText(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
    }
}
