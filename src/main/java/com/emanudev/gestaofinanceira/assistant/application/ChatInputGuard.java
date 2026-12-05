package com.emanudev.gestaofinanceira.assistant.application;

import com.emanudev.gestaofinanceira.assistant.config.AssistantProperties;
import com.emanudev.gestaofinanceira.shared.domain.exception.BusinessRuleViolationException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class ChatInputGuard {

    private static final Pattern CONTROL_CHARACTERS = Pattern.compile("[\\p{Cntrl}&&[^\\n\\t]]");

    private final AssistantProperties properties;

    public ChatInputGuard(AssistantProperties properties) {
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
    }

    public AssistantPrompt sanitize(AssistantPrompt prompt) {
        String message = clean(prompt.message());
        if (message.isBlank()) {
            throw new BusinessRuleViolationException("ASSISTANT_EMPTY_MESSAGE", "A mensagem não pode ficar em branco.");
        }
        if (message.length() > properties.maxMessageChars()) {
            throw new BusinessRuleViolationException(
                    "ASSISTANT_MESSAGE_TOO_LONG",
                    "A mensagem pode ter no máximo " + properties.maxMessageChars() + " caracteres."
            );
        }
        return new AssistantPrompt(message, recentHistory(prompt.history()));
    }

    private List<ChatTurn> recentHistory(List<ChatTurn> history) {
        List<ChatTurn> kept = new ArrayList<>();
        int budget = properties.maxHistoryChars();
        for (int i = history.size() - 1; i >= 0 && kept.size() < properties.maxHistoryTurns(); i--) {
            ChatTurn turn = history.get(i);
            String content = clean(turn.content());
            if (content.isBlank()) {
                continue;
            }
            if (content.length() > budget) {
                break;
            }
            budget -= content.length();
            kept.addFirst(new ChatTurn(turn.role(), content));
        }
        while (!kept.isEmpty() && kept.getFirst().role() != ChatRole.USER) {
            kept.removeFirst();
        }
        return kept;
    }

    private static String clean(String text) {
        return text == null ? "" : CONTROL_CHARACTERS.matcher(text).replaceAll("").strip();
    }
}
