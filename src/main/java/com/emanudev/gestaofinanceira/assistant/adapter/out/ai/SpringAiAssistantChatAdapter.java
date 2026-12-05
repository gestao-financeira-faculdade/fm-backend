package com.emanudev.gestaofinanceira.assistant.adapter.out.ai;

import com.emanudev.gestaofinanceira.assistant.adapter.out.ai.tools.AssistantToolContext;
import com.emanudev.gestaofinanceira.assistant.adapter.out.ai.tools.AssistantToolSet;
import com.emanudev.gestaofinanceira.assistant.application.AssistantPrompt;
import com.emanudev.gestaofinanceira.assistant.application.AssistantReplyException;
import com.emanudev.gestaofinanceira.assistant.application.ChatRole;
import com.emanudev.gestaofinanceira.assistant.application.ChatTurn;
import com.emanudev.gestaofinanceira.assistant.application.port.out.AssistantChatPort;
import com.emanudev.gestaofinanceira.assistant.config.AssistantProperties;
import com.emanudev.gestaofinanceira.shared.application.ActorContext;
import com.emanudev.gestaofinanceira.shared.domain.exception.ServiceUnavailableException;
import com.google.genai.errors.ApiException;
import io.micrometer.observation.ObservationRegistry;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.Executors;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;

@Component
public class SpringAiAssistantChatAdapter implements AssistantChatPort, DisposableBean {

    private static final DateTimeFormatter TODAY_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy (EEEE)", Locale.of("pt", "BR"));

    private final ObjectProvider<ChatModel> chatModelProvider;
    private final ObjectProvider<ObservationRegistry> observationRegistryProvider;
    private final List<AssistantToolSet> toolSets;
    private final AssistantProperties properties;
    private final Clock clock;
    private final String systemPromptTemplate;
    private final Scheduler modelScheduler = Schedulers.fromExecutorService(
            Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("assistant-model-", 0).factory()),
            "assistant-model");
    private volatile ChatClient chatClient;

    public SpringAiAssistantChatAdapter(
            ObjectProvider<ChatModel> chatModelProvider,
            ObjectProvider<ObservationRegistry> observationRegistryProvider,
            List<AssistantToolSet> toolSets,
            AssistantProperties properties,
            Clock clock,
            @Value("classpath:prompts/assistant-system.md") Resource systemPrompt
    ) {
        this.chatModelProvider = Objects.requireNonNull(chatModelProvider, "chatModelProvider must not be null");
        this.observationRegistryProvider = observationRegistryProvider;
        this.toolSets = List.copyOf(toolSets);
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.systemPromptTemplate = read(systemPrompt);
    }

    @Override
    public boolean isAvailable() {
        return chatModelProvider.getIfAvailable() != null;
    }

    @Override
    public Flux<String> stream(AssistantPrompt prompt, ActorContext actor) {
        return Flux.defer(() -> chatClient()
                .prompt()
                .messages(messages(prompt, actor))
                .tools(toolsFor(actor))
                .toolContext(AssistantToolContext.create(actor, properties.maxToolCalls()))
                .stream()
                .content())
                .subscribeOn(modelScheduler)
                .onErrorMap(ex -> !(ex instanceof ServiceUnavailableException), SpringAiAssistantChatAdapter::translate);
    }

    static AssistantReplyException translate(Throwable error) {
        for (Throwable current = error; current != null; current = current.getCause()) {
            if (current instanceof ApiException apiException) {
                int code = apiException.code();
                AssistantReplyException.Reason reason = switch (code) {
                    case 429, 500, 503, 504 -> AssistantReplyException.Reason.BUSY;
                    case 401, 403, 404 -> AssistantReplyException.Reason.MISCONFIGURED;
                    default -> AssistantReplyException.Reason.FAILED;
                };
                return new AssistantReplyException(reason, error);
            }
        }
        return new AssistantReplyException(AssistantReplyException.Reason.FAILED, error);
    }

    List<Message> messages(AssistantPrompt prompt, ActorContext actor) {
        List<Message> messages = new ArrayList<>(prompt.history().size() + 2);
        messages.add(new SystemMessage(systemPrompt(actor)));
        for (ChatTurn turn : prompt.history()) {
            messages.add(turn.role() == ChatRole.USER
                    ? new UserMessage(turn.content())
                    : new AssistantMessage(turn.content()));
        }
        messages.add(new UserMessage(prompt.message()));
        return messages;
    }

    Object[] toolsFor(ActorContext actor) {
        String role = actor.role() == null ? "" : actor.role().toUpperCase(Locale.ROOT);
        return toolSets.stream()
                .filter(toolSet -> toolSet.allowedRoles().contains(role))
                .toArray();
    }

    private String systemPrompt(ActorContext actor) {
        return systemPromptTemplate
                .replace("{today}", LocalDate.now(clock).format(TODAY_FORMAT))
                .replace("{role}", actor.role() == null ? "desconhecido" : actor.role());
    }

    private ChatClient chatClient() {
        ChatClient client = chatClient;
        if (client != null) {
            return client;
        }
        ChatModel chatModel = chatModelProvider.getIfAvailable();
        if (chatModel == null) {
            throw new ServiceUnavailableException("ASSISTANT_UNAVAILABLE", "O assistente não está habilitado neste ambiente.");
        }
        synchronized (this) {
            if (chatClient == null) {
                chatClient = ChatClient.create(chatModel, observationRegistryProvider.getIfAvailable(() -> ObservationRegistry.NOOP));
            }
            return chatClient;
        }
    }

    @Override
    public void destroy() {
        modelScheduler.dispose();
    }

    private static String read(Resource resource) {
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException("Assistant system prompt could not be loaded", ex);
        }
    }
}
