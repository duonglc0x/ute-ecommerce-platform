package com.ute.utecommerce.service;

import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.constant.UserStatus;
import com.ute.utecommerce.dto.CustomerAccount.Notice;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import com.ute.utecommerce.repository.NotificationRepository;
import com.ute.utecommerce.service.AuditLogService.OperationCommitted;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Persist notices atomically with the decision. Only the integration event leaves after commit. */
@Service
@RequiredArgsConstructor
public class OperationNotifications {
    private final NotificationRepository notifications;
    private final EntityManager em;
    private final ApplicationEventPublisher publisher;

    public record OrderNotice(Long notificationId, Long recipientId, Long shopOrderId, String action) {}

    public record Ready(Long recipient, Notice body) {}

    private static final Pattern TARGET = Pattern.compile(
            "/(?:products(?:/[0-9]+)?|promotions|shops/[a-z0-9-]+|account/orders(?:/[0-9]+)?|seller/register"
            + "|manage#(?:shopProfile|products|orders|cancellations|shopReviews|inventory)"
            + "|manager/(?:shops|products|shipments|cancellations)|admin/(?:orders(?:/[0-9]+)?|audit-logs))");

    static Notice view(Notification n) {
        String url = n.getTargetUrl();
        return new Notice(n.getId(), n.getTitle(), n.getContent(), n.getType(),
                url != null && TARGET.matcher(url).matches() ? url : null, n.getIsRead(), n.getCreatedAt());
    }

    private Notification save(User user, String type, String title, String content, String url) {
        var notice = new Notification();
        notice.setUser(user);
        notice.setType(type);
        notice.setTitle(title);
        notice.setContent(content);
        notice.setTargetUrl(url);
        notifications.save(notice);
        publisher.publishEvent(new Ready(user.getId(), view(notice)));
        return notice;
    }

    private static final Set<String> STAFF = Set.of("MANAGER", "ADMIN");
    private static final Set<String> ADMINS = Set.of("ADMIN");

    private void staff(Set<String> roles, Long excluded, String type, String title, String content, String url) {
        var ids = em.createQuery("""
                select distinct g.user.id from UserRole g
                where g.role.name in :roles and g.user.status = :active and g.user.emailVerified = true
                order by g.user.id
                """, Long.class).setParameter("roles",roles).setParameter("active", UserStatus.ACTIVE).getResultList();
        for (Long id : ids) {
            if (!id.equals(excluded)) save(em.getReference(User.class, id), type, title, content, url);
        }
    }

    void placed(Order order) {
        save(order.getUser(), "ORDER_CREATED", "Đặt hàng thành công", order.getOrderCode(), "/account/orders/" + order.getId());
    }

    void paid(Order order, List<ShopOrder> parcels) {
        String title = "Thanh toán VietQR thành công";
        save(order.getUser(), "PAYMENT_SUCCESS", title, order.getOrderCode(), "/account/orders/" + order.getId());
        for (var parcel : parcels) {
            save(parcel.getShop().getOwner(), "PAYMENT_SUCCESS", title, parcel.getShopOrderCode(), "/manage#orders");
        }
    }

    void reconcile(Order order) {
        staff(ADMINS, null, "PAYMENT_REVIEW", "Cần đối soát giao dịch VietQR", order.getOrderCode(), "/admin/orders/" + order.getId());
    }

    void pending(Product product) {
        staff(STAFF, product.getShop().getOwner().getId(), "PRODUCT_PENDING", "Sản phẩm chờ duyệt",
                product.getName(), "/manager/products");
    }

    void lowStock(ProductVariant variant) {
        save(variant.getProduct().getShop().getOwner(), "LOW_STOCK", "Tồn kho sắp hết", variant.getSku(), "/manage#inventory");
    }

    void review(Review review, boolean reply) {
        var item = review.getOrderItem();
        var parcel = item.getShopOrder();
        if (reply) {
            save(review.getUser(), "REVIEW_REPLY", "Cửa hàng đã phản hồi đánh giá", item.getProductName(),
                    "/account/orders/" + parcel.getOrder().getId());
        } else {
            save(parcel.getShop().getOwner(), "REVIEW_CREATED", "Có đánh giá mới", item.getProductName(), "/manage#shopReviews");
        }
    }

    void order(ShopOrder parcel, String action) {
        String title = switch (action) {
            case "ORDER_CREATED" -> "Cửa hàng có đơn mới";
            case "ORDER_CONFIRMED" -> "Cửa hàng đã xác nhận đơn";
            case "ORDER_PROCESSING" -> "Cửa hàng đang chuẩn bị hàng";
            case "ORDER_SHIPPED" -> "Đã bàn giao vận chuyển";
            case "ORDER_DELIVERED" -> "Đơn đã giao, vui lòng kiểm tra hàng";
            case "ORDER_COMPLETED" -> "Khách đã xác nhận nhận hàng";
            case "ORDER_CANCELLED" -> "Đơn hàng đã hủy";
            case "CANCELLATION_REQUESTED" -> "Khách yêu cầu hủy đơn";
            case "CANCELLATION_APPROVED" -> "Yêu cầu hủy đơn đã được chấp nhận";
            case "CANCELLATION_REJECTED" -> "Yêu cầu hủy đơn bị từ chối";
            case "COD_COLLECTED" -> "Đã ghi nhận thanh toán COD";
            case "REFUND_REQUESTED" -> "Đã tạo yêu cầu hoàn tiền";
            default -> throw new IllegalArgumentException("Sự kiện đơn hàng không hợp lệ");
        };
        boolean seller = switch (action) {
            case "ORDER_CREATED", "ORDER_COMPLETED", "CANCELLATION_REQUESTED", "ORDER_CANCELLED" -> true;
            default -> false;
        };
        var buyer = parcel.getOrder().getUser();
        String detail = "/account/orders/" + parcel.getOrder().getId();
        String code = parcel.getShopOrderCode();
        String sellerUrl = "CANCELLATION_REQUESTED".equals(action) ? "/manage#cancellations" : "/manage#orders";
        var notice = save(seller ? parcel.getShop().getOwner() : buyer, action, title, code, seller ? sellerUrl : detail);
        Long recipient = notice.getUser().getId();
        switch (action) {
            case "ORDER_CANCELLED" -> {
                if (!buyer.getId().equals(recipient)) save(buyer, action, title, code, detail);
            }
            case "CANCELLATION_REQUESTED" -> staff(STAFF, recipient, action, title, code, "/manager/cancellations");
            case "ORDER_SHIPPED" -> staff(STAFF, recipient, action, title, code, "/manager/shipments");
            case "REFUND_REQUESTED" -> staff(ADMINS, recipient, action, title, code, "/admin/orders/" + parcel.getOrder().getId());
        }
        var event = new OrderNotice(notice.getId(), notice.getUser().getId(), parcel.getId(), action);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                publisher.publishEvent(event);
            }
        });
    }

    void saveFor(OperationCommitted event) {
        String action = event.action();
        if ("SHIPMENT_OUT_FOR_DELIVERY".equals(action) || "SHIPMENT_FAILED".equals(action)) {
            var parcel = em.find(Shipment.class, event.entityId()).getShopOrder();
            var buyer = parcel.getOrder().getUser();
            boolean failed = "SHIPMENT_FAILED".equals(action);
            String title = failed ? "Giao hàng chưa thành công" : "Đơn hàng đang được giao";
            save(buyer, action, title, parcel.getShopOrderCode(), "/account/orders/" + parcel.getOrder().getId());
            if (failed) staff(STAFF, buyer.getId(), action, title, parcel.getShopOrderCode(), "/manager/shipments");
            return;
        }
        if (action.startsWith("USER_") || action.startsWith("MANAGER_") || action.startsWith("COMMISSION_")) {
            staff(ADMINS, event.actorId(), action, "Có thay đổi trong quản trị sàn",
                    "Nhật ký #" + event.auditId(), "/admin/audit-logs");
            return;
        }
        var title = switch (action) {
            case "SHOP_REGISTERED" -> "Đã nhận hồ sơ đăng ký bán hàng";
            case "SHOP_RESUBMITTED" -> "Đã nhận hồ sơ bổ sung";
            case "SHOP_APPROVED" -> "Cửa hàng đã được duyệt";
            case "SHOP_REJECTED" -> "Hồ sơ cửa hàng bị từ chối";
            case "SHOP_SUSPENDED" -> "Cửa hàng bị tạm ngưng";
            case "SHOP_REACTIVATED" -> "Cửa hàng đã được khôi phục";
            case "PRODUCT_APPROVED" -> "Sản phẩm đã được duyệt";
            case "PRODUCT_REJECTED" -> "Sản phẩm bị từ chối";
            case "PRODUCT_HIDDEN" -> "Sản phẩm bị ẩn";
            case "PRODUCT_RESTORED" -> "Sản phẩm đã được khôi phục";
            default -> null;
        };
        if (title == null) return;
        if ("SHOP".equals(event.entityType())) {
            var shop = em.find(Shop.class, event.entityId());
            String url = switch (action) {
                case "SHOP_APPROVED", "SHOP_REACTIVATED" -> "/manage#shopProfile";
                default -> "/seller/register";
            };
            save(shop.getOwner(), action, title, shop.getName(), url);
            if (action.equals("SHOP_REGISTERED") || action.equals("SHOP_RESUBMITTED")) {
                staff(STAFF, shop.getOwner().getId(), action, "Có hồ sơ cửa hàng chờ duyệt", shop.getName(), "/manager/shops");
            }
        } else {
            var product = em.find(Product.class, event.entityId());
            save(product.getShop().getOwner(), action, title, product.getName(), "/manage#products");
        }
    }
}
