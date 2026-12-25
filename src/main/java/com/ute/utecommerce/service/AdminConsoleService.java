package com.ute.utecommerce.service;

import com.ute.utecommerce.dto.AdminConsole.*;
import com.ute.utecommerce.entity.ConversationMember;
import com.ute.utecommerce.entity.ConversationMemberId;
import com.ute.utecommerce.entity.Order;
import com.ute.utecommerce.entity.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static java.util.stream.Collectors.joining;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminConsoleService {
    private static final int SIZE = 12;
    private final EntityManager em;

    private <T> Slice<T> slice(TypedQuery<T> query, int page) {
        var rows = query.setFirstResult(page * SIZE).setMaxResults(SIZE + 1).getResultList();
        return new Slice<>(rows.stream().limit(SIZE).toList(), rows.size() > SIZE);
    }

    private long count(String hql) {
        return em.createQuery(hql, Long.class).getSingleResult();
    }

    // Completed shop orders are the accounting unit. Item subtotals omit order-level fees and discounts.
    public Summary summary(Integer requestYear) {
        int year = requestYear == null ? LocalDate.now().getYear() : requestYear;
        LocalDateTime from = LocalDate.of(year, 1, 1).atStartOfDay();
        var months = em.createQuery("""
                select month(s.createdAt), count(s), sum(s.totalAmount) from ShopOrder s
                where s.status = COMPLETED and s.createdAt >= :start and s.createdAt < :end
                group by month(s.createdAt) order by month(s.createdAt)
                """, Monthly.class).setParameter("start", from).setParameter("end", from.plusYears(1)).getResultList();
        return new Summary(year, months, ranking(from, false), ranking(from, true),
                count("select count(u) from User u"),
                count("select count(p) from Product p where p.deletedAt is null and p.status = ACTIVE and p.approvalStatus = APPROVED"),
                count("select count(p) from Product p where p.deletedAt is null and p.status = ACTIVE and p.approvalStatus = PENDING"),
                count("select count(s) from Shop s where s.status = ACTIVE"));
    }

    private List<Ranking> ranking(LocalDateTime from, boolean categories) {
        String group = categories ? "p.category" : "p";
        return em.createQuery("""
                select %1$s.name, sum(i.quantity), sum(i.totalPrice)
                from OrderItem i join i.shopOrder s join i.variant.product p
                where s.status = COMPLETED and s.createdAt >= :start and s.createdAt < :end
                group by %1$s.id, %1$s.name order by sum(i.quantity) desc, %1$s.id
                """.formatted(group), Ranking.class).setParameter("start", from)
                .setParameter("end", from.plusYears(1)).setMaxResults(6).getResultList();
    }

    public Slice<Purchase> orders(String q, String payment, int page) {
        return slice(em.createQuery("""
                select o.id, o.orderCode, o.receiverName, o.receiverPhone, o.createdAt,
                    o.totalAmount, o.paymentMethod, o.paymentStatus
                from Order o where (:q = '' or locate(lower(:q),lower(o.orderCode)) > 0
                    or locate(lower(:q),lower(o.receiverName)) > 0 or locate(:q,o.receiverPhone) > 0)
                    and (:payment = '' or o.paymentStatus = :payment)
                order by o.createdAt desc, o.id desc
                """, Purchase.class).setParameter("q", q.strip()).setParameter("payment", payment), page);
    }

    public OrderDetail order(Long id) {
        var o = em.find(Order.class, id);
        if (o == null) throw new ResponseStatusException(NOT_FOUND);
        var purchase = new Purchase(id, o.getOrderCode(), o.getReceiverName(), o.getReceiverPhone(),
                o.getCreatedAt(), o.getTotalAmount(), o.getPaymentMethod(), o.getPaymentStatus());
        var address = Stream.of(o.getAddressDetail(), o.getWard(), o.getDistrict(), o.getProvince())
                .filter(s -> s != null && !s.isBlank()).collect(joining(", "));
        var shipments = em.createQuery("""
                select s.shopOrderCode, s.shop.name, s.status, p.name, d.trackingNumber
                from ShopOrder s left join Shipment d on d.shopOrder = s left join d.provider p
                where s.order.id = :id order by s.id
                """, Fulfillment.class).setParameter("id", id).getResultList();
        var lines = em.createQuery("""
                select i.shopOrder.shopOrderCode, i.productName, i.variantName, i.sku, i.imageUrl,
                    i.unitPrice, i.quantity, i.totalPrice
                from OrderItem i where i.shopOrder.order.id = :id order by i.shopOrder.id, i.id
                """, Line.class).setParameter("id", id).getResultList();
        var history = em.createQuery("""
                select h.shopOrder.shopOrderCode, h.newStatus, h.note, h.createdAt
                from OrderStatusHistory h where h.shopOrder.order.id = :id order by h.createdAt desc, h.id desc
                """, Event.class).setParameter("id", id).getResultList();
        return new OrderDetail(purchase, address, o.getSubtotal(), o.getShippingFee(), o.getDiscountAmount(),
                shipments, lines, history);
    }

    public Slice<Discount> promotions(String q, int page) {
        return slice(em.createQuery("""
                select v.code, v.name, shop.name, v.discountType, v.discountValue, v.minOrderValue,
                    v.maxDiscount, v.startAt, v.endAt,
                    (select count(vu) from VoucherUsage vu where vu.voucher = v and vu.status = 'APPLIED'),
                    v.usageLimit, v.status
                from Voucher v left join v.shop shop
                where :q = '' or locate(lower(:q), lower(v.code)) > 0 or locate(lower(:q),lower(v.name)) > 0
                order by v.startAt desc, v.id desc
                """, Discount.class).setParameter("q", q.strip()), page);
    }

    public Reviews reviews(String q, byte rating, int page) {
        var distribution = em.createQuery("""
                select r.rating, count(r) from Review r group by r.rating order by r.rating desc
                """, Rating.class).getResultList();
        var results = slice(em.createQuery("""
                select r.orderItem.productName, r.user.fullName, r.rating, r.comment,
                    r.sellerReply, r.createdAt, r.status
                from Review r where (:rating = 0 or r.rating = :rating) and
                    (:q = '' or locate(lower(:q),lower(r.orderItem.productName)) > 0
                    or locate(lower(:q),lower(r.user.fullName)) > 0 or locate(lower(:q),lower(r.comment)) > 0)
                order by r.createdAt desc, r.id desc
                """, Feedback.class).setParameter("q", q.strip()).setParameter("rating", rating), page);
        return new Reviews(distribution, results);
    }

    public Slice<Person> users(String q, String role, int page) {
        var accounts = slice(em.createQuery("""
                select u from User u where (:q = '' or locate(lower(:q),lower(u.fullName)) > 0
                    or locate(lower(:q),lower(u.email)) > 0 or locate(:q,u.phone) > 0)
                    and (:role = '' or exists (select 1 from UserRole g where g.user = u and g.role.name = :role))
                order by u.id desc
                """, User.class).setParameter("q", q.strip()).setParameter("role", role), page);
        if (accounts.items().isEmpty()) return new Slice<>(List.of(), false);
        var roles = new HashMap<Long, List<String>>();
        for (var row : em.createQuery("""
                select g.user.id, g.role.name from UserRole g where g.user in :users order by g.role.name
                """, Object[].class).setParameter("users", accounts.items()).getResultList()) {
            roles.computeIfAbsent((Long) row[0], k -> new ArrayList<>()).add((String) row[1]);
        }
        var items = accounts.items().stream().map(u -> new Person(u.getId(), u.getFullName(), u.getEmail(),
                u.getPhone(), u.getStatus(), u.getEmailVerified(), u.getCreatedAt(),
                roles.getOrDefault(u.getId(), List.of()))).toList();
        return new Slice<>(items, accounts.hasNext());
    }

    public Slice<ConversationRow> chat(Long actor, String q, int page) {
        return slice(em.createQuery("""
                select c.id, c.shop.name, c.customer.fullName, c.updatedAt
                from ConversationMember m join m.conversation c
                where m.user.id = :actor and (:q = '' or locate(lower(:q),lower(c.shop.name)) > 0
                    or locate(lower(:q),lower(c.customer.fullName)) > 0)
                order by c.updatedAt desc, c.id desc
                """, ConversationRow.class).setParameter("actor", actor).setParameter("q", q.strip()), page);
    }

    public Slice<ChatMessage> messages(Long actor, Long id, int page) {
        if (em.find(ConversationMember.class, new ConversationMemberId(id, actor)) == null) {
            throw new ResponseStatusException(NOT_FOUND);
        }
        return slice(em.createQuery("""
                select m.sender.fullName, (m.senderId = :actor), m.content, m.messageType, m.createdAt
                from Message m where m.conversationId = :id order by m.createdAt desc, m.id desc
                """, ChatMessage.class).setParameter("id", id).setParameter("actor", actor), page);
    }
}
