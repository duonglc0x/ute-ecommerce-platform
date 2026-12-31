package com.ute.utecommerce.service;

import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.NotificationRepository;
import com.ute.utecommerce.service.AuditLogService.OperationCommitted;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Persist notices atomically with the decision. Only the integration event leaves after commit. */
@Service
@RequiredArgsConstructor
class OperationNotifications {
    private final NotificationRepository notifications;
    private final EntityManager em;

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
