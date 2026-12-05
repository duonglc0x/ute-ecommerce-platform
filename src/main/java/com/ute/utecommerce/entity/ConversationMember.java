package com.ute.utecommerce.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "conversation_members")
@Getter
@Setter
@NoArgsConstructor
public class ConversationMember {
    @EmbeddedId
    private ConversationMemberId id = new ConversationMemberId();

    @MapsId("conversationId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", nullable = false)
    private Conversation conversation;

    @MapsId("userId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "last_read_at", columnDefinition = "DATETIME(6)")
    private LocalDateTime lastReadAt;

    @Column(name = "joined_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime joinedAt;

    @PrePersist
    private void initializeTimestamps() {
        if (joinedAt == null) joinedAt = LocalDateTime.now(java.time.Clock.systemUTC());
    }

}
