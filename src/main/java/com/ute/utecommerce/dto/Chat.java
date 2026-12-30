package com.ute.utecommerce.dto;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;

public final class Chat {
    private Chat() {}

    public enum Side { CUSTOMER, SELLER }
    public record Start(@NotNull @Positive Long shopId) {}
    public record Send(@NotNull @Positive Long conversationId, @NotBlank @Size(max=2000) String content,
                       @Pattern(regexp="TEXT") String messageType) {}
    public record Read(@NotNull @Positive Long conversationId, @NotNull @Positive Long messageId) {}
    public record Typing(@NotNull @Positive Long conversationId) {}
    public record Share(@NotNull @Positive Long conversationId, @NotNull @Positive Long productId) {}
    public record Unread(long unreadCount) {}
    public record Entry(Long id, Long conversationId, Long senderId, String senderName, String messageType,
                        String content, String mediaUrl, Instant createdAt) {}
    public record History(List<Entry> items, boolean hasMore) {}
    public record Room(Long id, Long shopId, Side side, String peerName, String avatarUrl,
                       Entry lastMessage, long unreadCount, boolean online, Instant peerReadAt) {}
}
