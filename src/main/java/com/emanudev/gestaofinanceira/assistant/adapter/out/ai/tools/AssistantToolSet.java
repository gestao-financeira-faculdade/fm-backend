package com.emanudev.gestaofinanceira.assistant.adapter.out.ai.tools;

import java.util.Set;

public interface AssistantToolSet {

    Set<String> ALL_ROLES = Set.of("ADMIN", "ANALISTA", "AUDITOR");

    default Set<String> allowedRoles() {
        return ALL_ROLES;
    }
}
