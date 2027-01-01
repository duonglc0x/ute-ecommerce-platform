package com.ute.utecommerce.config;

import com.ute.utecommerce.service.TokenService;
import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.config.*;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.socket.*;
import org.springframework.web.socket.config.annotation.*;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;

@Configuration
@EnableWebSocketMessageBroker
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {
    private static final Set<String> SEND = Set.of("/app/chat.send", "/app/chat.read", "/app/chat.typing", "/app/chat.product");
    private static final Set<String> SUBSCRIBE = Set.of("/user/queue/messages", "/user/queue/chat-events",
            "/user/queue/chat-errors");
    private static final String NOTIFICATIONS = "/user/queue/notifications";
    private static final Set<String> ROLES = Set.of("ROLE_CUSTOMER", "ROLE_SELLER", "ROLE_MANAGER", "ROLE_ADMIN");
    private final TokenService tokens;
    private final Map<String,TokenService.SessionRef> identities = new ConcurrentHashMap<>();
    private final Map<String,WebSocketSession> sockets = new ConcurrentHashMap<>();

    @Value("${app.websocket.allowed-origins:}")
    private String origins;

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        var endpoint = registry.addEndpoint("/ws");
        if (!origins.isBlank()) {
            if (origins.contains("*")) throw new IllegalArgumentException("Use exact WebSocket origins");
            endpoint.setAllowedOrigins(origins.strip().split("\\s*,\\s*"));
        }
        registry.setPreserveReceiveOrder(true);
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/queue", "/topic");
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
        registry.setPreservePublishOrder(true);
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration transport) {
        transport.setMessageSizeLimit(32 * 1024).setTimeToFirstMessage(10000);
        transport.addDecoratorFactory(handler -> new WebSocketHandlerDecorator(handler) {
            @Override
            public void afterConnectionEstablished(WebSocketSession session) throws Exception {
                super.afterConnectionEstablished(session);
                sockets.put(session.getId(), session);
            }
            @Override
            public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
                sockets.remove(session.getId());
                identities.remove(session.getId());
                super.afterConnectionClosed(session, status);
            }
        });
    }

    @Scheduled(fixedDelay = 5000)
    public void expire() {
        identities.forEach((id, ref) -> {
            if (!ref.expiresAt().isAfter(Instant.now())) close(id);
        });
    }

    private void close(String id) {
        identities.remove(id);
        var session = sockets.remove(id);
        if (session != null) {
            try { session.close(CloseStatus.POLICY_VIOLATION); }
            catch (IOException ignored) { /* Already disconnected. */ }
        }
    }

    private Authentication authorize(TokenService.SessionRef ref) {
        var auth = tokens.resume(ref);
        if (auth == null || auth.getAuthorities().stream().noneMatch(a -> ROLES.contains(a.getAuthority()))) {
            throw new AccessDeniedException("Invalid socket session");
        }
        return auth;
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                var h = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
                if (h == null) throw new AccessDeniedException("Expected STOMP");
                try {
                    return checkFrame(message, h);
                } catch (AccessDeniedException denied) {
                    // The ordered inbound channel can consume interceptor failures without ending the socket.
                    close(h.getSessionId());
                    return null;
                }
            }

            private Message<?> checkFrame(Message<?> message, StompHeaderAccessor h) {
                var command = h.getCommand();
                if (command == StompCommand.DISCONNECT || h.getMessageType() == SimpMessageType.HEARTBEAT) return message;
                String id = h.getSessionId();
                if (command == StompCommand.CONNECT || command == StompCommand.STOMP) {
                    String header = h.getFirstNativeHeader("Authorization");
                    h.removeNativeHeader("Authorization");
                    if (header == null || !header.startsWith("Bearer ") || identities.containsKey(id))
                        throw new AccessDeniedException("Invalid CONNECT");
                    var verified = tokens.verify(header.substring(7));
                    h.setUser(authorize(verified));
                    identities.put(id, verified);
                    return message;
                }
                var auth = authorize(identities.get(id));
                String destination = h.getDestination();
                boolean chat = auth.getAuthorities().stream().anyMatch(a ->
                        "ROLE_CUSTOMER".equals(a.getAuthority()) || "ROLE_SELLER".equals(a.getAuthority()));
                boolean allowed = command == StompCommand.UNSUBSCRIBE
                        || command == StompCommand.SUBSCRIBE && NOTIFICATIONS.equals(destination)
                        || chat && destination != null && (command == StompCommand.SEND && SEND.contains(destination)
                        || command == StompCommand.SUBSCRIBE && SUBSCRIBE.contains(destination));
                if (!allowed || h.getUser() == null || !auth.getName().equals(h.getUser().getName())) {
                    throw new AccessDeniedException("Forbidden destination");
                }
                return message;
            }
        });
    }

    @Override
    public void configureClientOutboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                var headers = message.getHeaders();
                if (SimpMessageHeaderAccessor.getMessageType(headers) == SimpMessageType.MESSAGE) {
                    String id = SimpMessageHeaderAccessor.getSessionId(headers);
                    try { authorize(identities.get(id)); }
                    catch (AccessDeniedException denied) {
                        close(id);
                        return null;
                    }
                }
                return message;
            }
        });
    }
}
