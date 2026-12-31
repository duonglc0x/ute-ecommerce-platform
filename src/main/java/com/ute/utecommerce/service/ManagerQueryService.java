package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.*;
import com.ute.utecommerce.dto.ManagerOperations.*;
import com.ute.utecommerce.dto.Products.Detail;
import com.ute.utecommerce.dto.Products.Results;
import com.ute.utecommerce.entity.Review;
import com.ute.utecommerce.repository.ProductRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
@PreAuthorize("hasAnyRole('MANAGER','ADMIN')")
public class ManagerQueryService {
    private static final int SIZE = 12;
    private static final String SHOPS = """
            select s.id, s.name, s.slug, s.logoUrl, s.bannerUrl, s.description, s.address, s.phone,
                   u.id, u.fullName, u.email, s.status, s.rejectionReason, s.createdAt,
                   (select count(p) from Product p where p.shop = s and p.deletedAt is null)
            """;
    private static final String PRODUCTS = """
            select p.id, p.name, p.shop.id, p.shop.name, p.category.id, p.category.name,
                   p.status, p.approvalStatus, p.rejectionReason, p.updatedAt
            """;
    private static final String PENDING = "p.status = ACTIVE and p.approvalStatus = PENDING";
    private static final String HIDDEN = "p.status = INACTIVE and p.approvalStatus = APPROVED and p.rejectionReason is not null";
    private static final String PRODUCT_ORDER = " order by p.updatedAt desc, p.id desc";
    private static final String FEEDBACK = """
            select r from Review r join fetch r.user join fetch r.orderItem i
            join fetch i.shopOrder o join fetch o.shop
            """;

    private final EntityManager em;
    private final AuditLogService audit;
    private final ProductRepository products;
    private final ProductQueryService productQueries;
    private final ReviewService reviews;

    public Dashboard dashboard() {
        var shops = new EnumMap<ShopStatus,Long>(ShopStatus.class);
        for (var row : em.createQuery("select s.status, count(s) from Shop s group by s.status", Object[].class)
                .getResultList()) {
            shops.put((ShopStatus) row[0], (Long) row[1]);
        }
        var recent = em.createQuery(SHOPS + "from Shop s join s.owner u order by s.createdAt desc, s.id desc",
                ShopRow.class).setMaxResults(5).getResultList();
        var pending = em.createQuery(PRODUCTS + "from Product p where p.deletedAt is null and " + PENDING +
                PRODUCT_ORDER, ProductRow.class).setMaxResults(5).getResultList();
        return new Dashboard(shops.values().stream().mapToLong(Long::longValue).sum(),
                shops.getOrDefault(ShopStatus.PENDING, 0L), shops.getOrDefault(ShopStatus.ACTIVE, 0L),
                shops.getOrDefault(ShopStatus.REJECTED, 0L), shops.getOrDefault(ShopStatus.SUSPENDED, 0L),
                count("from Product p where p.deletedAt is null"),
                count("from Product p where p.deletedAt is null and " + PENDING),
                count("from Review r where r.status = 'VISIBLE'"),
                count("from Review r where r.status = 'HIDDEN'"),
                count("from ShopOrder o where o.status = PROCESSING"),
                recent, pending, audit.recent());
    }

    public Results<ShopRow> shops(String q, ShopStatus status, LocalDate from, LocalDate to, String sort, int page) {
        if ((from != null && to != null && from.isAfter(to)) || LocalDate.MAX.equals(to)) {
            throw new ResponseStatusException(BAD_REQUEST, "Khoảng ngày đăng ký không hợp lệ.");
        }
        String filter = """
                from Shop s join s.owner u
                where (:status is null or s.status = :status)
                  and (:start is null or s.createdAt >= :start)
                  and (:end is null or s.createdAt < :end)
                  and (:q = '' or cast(s.id as String) = :q or locate(lower(:q), lower(s.name)) > 0
                       or locate(lower(:q), lower(u.fullName)) > 0)
                """;
        String order = switch (sort) {
            case "oldest" -> "order by s.createdAt, s.id";
            case "name" -> "order by s.name, s.id";
            default -> "order by s.createdAt desc, s.id desc";
        };
        return page(SHOPS, filter, order, ShopRow.class, page, query -> query.setParameter("q", q)
                .setParameter("status", status)
                .setParameter("start", from == null ? null : from.atStartOfDay())
                .setParameter("end", to == null ? null : to.plusDays(1).atStartOfDay()));
    }

    public ShopDetail shop(Long id) {
        var row = em.createQuery(SHOPS + "from Shop s join s.owner u where s.id = :id", ShopRow.class)
                .setParameter("id", id).getSingleResultOrNull();
        if (row == null) throw new ResponseStatusException(NOT_FOUND, "Không tìm thấy cửa hàng.");
        var latest = em.createQuery(PRODUCTS + "from Product p where p.shop.id = :id and p.deletedAt is null" +
                PRODUCT_ORDER, ProductRow.class).setParameter("id", id).setMaxResults(5).getResultList();
        return new ShopDetail(row, latest, audit.shopHistory(id));
    }

    public Results<ProductRow> products(String q, Long shopId, Long categoryId, ProductFilter status, int page) {
        String filter = """
                from Product p where p.deletedAt is null
                  and (:shop is null or p.shop.id = :shop)
                  and (:category is null or p.category.id = :category)
                  and (:q = '' or locate(lower(:q), lower(p.name)) > 0 or locate(lower(:q), lower(p.shop.name)) > 0
                       or exists (select v.id from ProductVariant v where v.product = p and locate(lower(:q), lower(v.sku)) > 0))
                """ + switch (status) {
            case null -> "";
            case PENDING -> "and " + PENDING;
            case APPROVED -> "and p.status = ACTIVE and p.approvalStatus = APPROVED";
            case REJECTED -> "and p.status = ACTIVE and p.approvalStatus = REJECTED";
            case HIDDEN -> "and " + HIDDEN;
            case INACTIVE -> "and p.status = INACTIVE and not (" + HIDDEN + ")";
            case DRAFT -> "and p.status = DRAFT";
        };
        return page(PRODUCTS, filter, PRODUCT_ORDER, ProductRow.class, page, query -> query.setParameter("q", q)
                .setParameter("shop", shopId).setParameter("category", categoryId));
    }

    public Detail product(Long id) {
        var product = products.findByIdAndDeletedAtIsNull(id).orElseThrow(ProductQueryService::missing);
        return productQueries.detail(product, false);
    }

    public Results<Feedback> reviews(String q, Long shopId, byte rating, String status, int page) {
        String filter = """
                where (:shop is null or r.orderItem.shopOrder.shop.id = :shop)
                  and (:rating = 0 or r.rating = :rating)
                  and (:status = '' or r.status = :status)
                  and (:q = '' or locate(lower(:q), lower(r.orderItem.productName)) > 0
                       or locate(lower(:q), lower(r.user.fullName)) > 0 or locate(lower(:q), lower(r.comment)) > 0)
                """;
        Consumer<Query> bind = query -> query.setParameter("q", q).setParameter("shop", shopId)
                .setParameter("rating", rating).setParameter("status", status);
        var rows = em.createQuery(FEEDBACK + filter + "order by r.createdAt desc, r.id desc", Review.class);
        bind.accept(rows);
        var list = rows.setFirstResult(page * SIZE).setMaxResults(SIZE).getResultList();
        return results(feedback(list), "from Review r " + filter, bind);
    }

    public Feedback review(Long id) {
        var row = em.createQuery(FEEDBACK + "where r.id = :id", Review.class)
                .setParameter("id", id).getSingleResultOrNull();
        if (row == null) throw new ResponseStatusException(NOT_FOUND, "Không tìm thấy đánh giá.");
        return feedback(List.of(row)).getFirst();
    }

    private List<Feedback> feedback(List<Review> rows) {
        var photos = reviews.images(rows.stream().map(Review::getId).toList());
        return rows.stream().map(r -> {
            var item = r.getOrderItem();
            var shop = item.getShopOrder().getShop();
            return new Feedback(r.getId(), shop.getId(), shop.getName(), item.getProductName(),
                    r.getUser().getFullName(), r.getRating(), r.getComment(),
                    photos.getOrDefault(r.getId(), List.of()), r.getSellerReply(), r.getCreatedAt(), r.getStatus());
        }).toList();
    }

    public Results<Parcel> orders(String q, ShopOrderStatus status, int page) {
        return page("""
                select o.id, o.order.orderCode, o.shopOrderCode, o.shop.name, o.totalAmount, o.status, o.createdAt
                """, """
                from ShopOrder o where (:status is null or o.status = :status)
                  and (:q = '' or locate(lower(:q), lower(o.order.orderCode)) > 0
                       or locate(lower(:q), lower(o.shopOrderCode)) > 0 or locate(lower(:q), lower(o.shop.name)) > 0)
                """, "order by o.createdAt desc, o.id desc", Parcel.class, page,
                query -> query.setParameter("q", q).setParameter("status", status));
    }

    private long count(String filter) {
        return em.createQuery("select count(*) " + filter, Long.class).getSingleResult();
    }

    private <T> Results<T> page(String projection, String filter, String order, Class<T> type,
                                int page, Consumer<Query> bind) {
        var query = em.createQuery(projection + filter + order, type);
        bind.accept(query);
        return results(query.setFirstResult(page * SIZE).setMaxResults(SIZE).getResultList(), filter, bind);
    }

    private <T> Results<T> results(List<T> rows, String filter, Consumer<Query> bind) {
        var total = em.createQuery("select count(*) " + filter, Long.class);
        bind.accept(total);
        long count = total.getSingleResult();
        return new Results<>(rows, (int) Math.ceilDiv(count, SIZE), count);
    }
}
