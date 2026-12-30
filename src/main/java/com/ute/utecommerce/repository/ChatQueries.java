package com.ute.utecommerce.repository;

import com.ute.utecommerce.dto.Chat.Side;
import com.ute.utecommerce.entity.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Repository
@RequiredArgsConstructor
public class ChatQueries {
    private final EntityManager em;
    public static final int PAGE_SIZE = 25;

    // Only the active customer and the current active shop owner can see a room.
    // A stale membership (e.g. after transfer of ownership) grants no access.
    private static final String MEMBERS = """
            from ConversationMember cm join cm.conversation c join c.shop s join c.customer u join s.owner o
            join ConversationMember peer on peer.conversation = c
            where cm.user.id = :actor and s.status = ACTIVE
              and u.status = ACTIVE and u.emailVerified = true and o.status = ACTIVE and o.emailVerified = true
              and exists (select 1 from UserRole g where g.user = u and g.role.name = 'CUSTOMER')
              and exists (select 1 from UserRole g where g.user = o and g.role.name = 'SELLER')
              and peer.user.id = case when u.id = :actor then o.id else u.id end
              and ((u.id = :actor and :buyer = true) or (o.id = :actor and :seller = true))
            """;
    private static final String UNREAD = """
            from Message m where m.conversationId = c.id and m.senderId <> :actor
                and (cm.lastReadAt is null or m.createdAt > cm.lastReadAt)
            """;

    private <T> TypedQuery<T> scope(String hql, Class<T> type, Long actor, Side side) {
        return em.createQuery(hql, type).setParameter("actor", actor)
                .setParameter("buyer", side != Side.SELLER).setParameter("seller", side != Side.CUSTOMER);
    }

    public ConversationMember member(Long actor, Long id) {
        return scope("select cm " + MEMBERS + " and c.id = :id", ConversationMember.class, actor, null)
                .setParameter("id", id).getResultStream().findFirst().orElseThrow(ChatQueries::missing);
    }

    public long unread(Long actor, Side side) {
        return scope("select coalesce(sum((select count(m) " + UNREAD + ")), 0) " + MEMBERS,
                Long.class, actor, side).getSingleResult();
    }

    public record Inbox(Long id, Long shopId, Long customerId, String customerName, String avatar,
                        String shopName, String logo, Long peerId, LocalDateTime readAt, Long lastId, Long unread) {}

    public List<Long> contacts(Long actor) {
        return scope("select distinct peer.user.id " + MEMBERS, Long.class, actor, null).getResultList();
    }

    public List<Inbox> inbox(Long actor, Side side, Long id) {
        String hql = """
                select c.id, s.id, u.id, u.fullName, u.avatarUrl, s.name, s.logoUrl, peer.user.id, peer.lastReadAt,
                  (select m.id from Message m where m.conversationId = c.id
                    order by m.createdAt desc, m.id desc limit 1),
                  (select count(m)
                """ + UNREAD + ") " + MEMBERS + (id == null ? "" : " and c.id = :id")
                + " order by c.updatedAt desc, c.id desc";
        var query = scope(hql, Inbox.class, actor, side);
        if (id != null) query.setParameter("id", id);
        return query.getResultList();
    }

    public List<Message> latest(List<Long> ids) {
        if (ids.isEmpty()) return List.of();
        return em.createQuery("select m from Message m join fetch m.sender where m.id in :ids", Message.class)
                .setParameter("ids", ids).getResultList();
    }

    public Message cursor(Long id, Long messageId) {
        var row = em.find(Message.class, messageId);
        if (row == null || !id.equals(row.getConversationId())) throw missing();
        return row;
    }

    public List<Message> history(Long id, Long before, Long after) {
        if (before != null && after != null) throw new ResponseStatusException(BAD_REQUEST, "Chỉ chọn một mốc tin nhắn.");
        String op = after == null ? "<" : ">";
        String order = after == null ? "desc" : "asc";
        String where = before == null && after == null ? "" :
                " and (m.createdAt " + op + " :time or (m.createdAt = :time and m.id " + op + " :cursor))";
        var query = em.createQuery("select m from Message m join fetch m.sender where m.conversationId = :id" + where
                + " order by m.createdAt " + order + ", m.id " + order, Message.class).setParameter("id", id);
        if (!where.isEmpty()) {
            var cursor = cursor(id, after == null ? before : after);
            query.setParameter("time", cursor.getCreatedAt()).setParameter("cursor", cursor.getId());
        }
        return query.setMaxResults(PAGE_SIZE + 1).getResultList();
    }

    public static ResponseStatusException missing() {
        return new ResponseStatusException(NOT_FOUND, "Không tìm thấy cuộc trò chuyện hoặc tin nhắn.");
    }
}
