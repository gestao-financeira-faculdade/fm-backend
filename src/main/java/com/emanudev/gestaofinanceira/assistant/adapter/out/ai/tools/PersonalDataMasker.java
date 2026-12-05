package com.emanudev.gestaofinanceira.assistant.adapter.out.ai.tools;

import com.emanudev.gestaofinanceira.reference.domain.CounterpartyType;

final class PersonalDataMasker {

    static final String EMPLOYEE_PLACEHOLDER = "Colaborador (nome omitido)";

    private PersonalDataMasker() {
    }

    static String counterpartyName(String name, CounterpartyType type) {
        return type == CounterpartyType.EMPLOYEE ? EMPLOYEE_PLACEHOLDER : name;
    }

    static String counterpartyName(String name, boolean employee) {
        return employee ? EMPLOYEE_PLACEHOLDER : name;
    }
}
