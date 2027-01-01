package com.ute.utecommerce.service;

import com.ute.utecommerce.entity.*;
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
        var notice = new Notification();
        notice.setUser(seller ? parcel.getShop().getOwner() : parcel.getOrder().getUser());
        notice.setType(action);
        notice.setContent(parcel.getShopOrderCode());
        notice.setTitle(title);
        notice.setTargetUrl(seller ? ("CANCELLATION_REQUESTED".equals(action) ? "/manage#cancellations" : "/manage#orders")
                : "/account/orders/" + parcel.getOrder().getId());
        notifications.save(notice);
        var event = new OrderNotice(notice.getId(), notice.getUser().getId(), parcel.getId(), action);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                publisher.publishEvent(event);
            }
        });
    }

    void saveFor(OperationCommitted event) {
        var title = switch (event.action()) {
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
        var notice = new Notification();
        notice.setType(event.action());
        notice.setTitle(title);
        if ("SHOP".equals(event.entityType())) {
            var shop = em.find(Shop.class, event.entityId());
            notice.setUser(shop.getOwner());
            notice.setContent(shop.getName());
            notice.setTargetUrl(switch (event.action()) {
                case "SHOP_APPROVED", "SHOP_REACTIVATED" -> "/manage#shopProfile";
                default -> "/seller/register";
            });
        } else {
            var product = em.find(Product.class, event.entityId());
            notice.setUser(product.getShop().getOwner());
            notice.setContent(product.getName());
            notice.setTargetUrl("/manage#products");
        }
        notifications.save(notice);
    }
}
