package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.Chat.*;
import com.ute.utecommerce.service.ChatService;
import com.ute.utecommerce.service.OperationNotifications;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.handler.annotation.*;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.socket.messaging.AbstractSubProtocolEvent;
import org.springframework.web.socket.messaging.SessionConnectedEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

@lombok.extern.slf4j.Slf4j
@Controller
@RequiredArgsConstructor
public class ChatSocketController {
    private final ChatService chat;
    private final SimpMessagingTemplate messaging;
    private final SimpUserRegistry users;

    // Ordered delivery needs distinct mutable headers per session, including multiple tabs.
    private void sendPrivate(Long userId, String queue, Object body) {
        var user = users.getUser(userId.toString());
        if (user == null) return;
        for (var session : user.getSessions()) {
            var headers = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
            headers.setSessionId(session.getId());
            headers.setLeaveMutable(true);
            messaging.convertAndSendToUser(user.getName(), queue, body, headers.getMessageHeaders());
        }
    }

    @TransactionalEventListener
    public void deliver(OperationNotifications.Ready event) {
        try {
            sendPrivate(event.recipient(), "/queue/notifications", event.body());
        } catch (RuntimeException e) {
            // The committed REST inbox remains authoritative even if the broker is down.
            log.warn("Notification {} could not be delivered via STOMP", event.body().id());
        }
    }

    @MessageMapping("/chat.send")
    public void send(Principal principal, @Valid @Payload Send input) {
        chat.send(Long.valueOf(principal.getName()), input);
    }

    @MessageMapping("/chat.read")
    public void read(Principal principal, @Valid @Payload Read input) {
        chat.read(Long.valueOf(principal.getName()), input);
    }

    @MessageExceptionHandler
    @SendToUser(value="/queue/chat-errors", broadcast=false)
    public Map<String,String> error(Exception e) {
        String reason = e instanceof ResponseStatusException rejected ? rejected.getReason() : null;
        return Map.of("message", reason == null ? "Không thể gửi. Vui lòng kiểm tra nội dung và thử lại." : reason);
    }

    @MessageMapping("/chat.product")
    public void product(Principal principal, @Valid @Payload Share input) {
        chat.share(Long.valueOf(principal.getName()), input);
    }

    @MessageMapping("/chat.typing")
    public void typing(Principal principal, @Valid @Payload Typing input) {
        Long peer = chat.peer(Long.valueOf(principal.getName()), input.conversationId());
        sendPrivate(peer, "/queue/chat-events",
                Map.of("type", "TYPING", "conversationId", input.conversationId()));
    }

    // Clients re-read the aggregate presence from SimpUserRegistry, including any other open tabs.
    @EventListener({SessionConnectedEvent.class, SessionDisconnectEvent.class})
    public void presence(AbstractSubProtocolEvent event) {
        if (event.getUser() == null) return;
        for (Long peer : chat.contacts(Long.valueOf(event.getUser().getName()))) {
            sendPrivate(peer, "/queue/chat-events", Map.of("type", "PRESENCE"));
        }
    }

    @TransactionalEventListener
    public void deliver(ChatService.Delivered event) {
        sendPrivate(event.customer(), "/queue/messages", event.message());
        sendPrivate(event.seller(), "/queue/messages", event.message());
    }

    @TransactionalEventListener
    public void seen(ChatService.Seen event) {
        sendPrivate(event.actor(), "/queue/chat-events", event.marker());
        sendPrivate(event.peer(), "/queue/chat-events",
                Map.of("type", "SEEN", "conversationId", event.marker().conversationId()));
    }
}
