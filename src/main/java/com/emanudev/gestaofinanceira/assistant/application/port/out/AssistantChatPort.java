package com.emanudev.gestaofinanceira.assistant.application.port.out;

import com.emanudev.gestaofinanceira.assistant.application.AssistantPrompt;
import com.emanudev.gestaofinanceira.shared.application.ActorContext;
import reactor.core.publisher.Flux;

public interface AssistantChatPort {

    boolean isAvailable();

    Flux<String> stream(AssistantPrompt prompt, ActorContext actor);
}
