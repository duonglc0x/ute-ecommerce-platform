package com.ute.utecommerce.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.ute.utecommerce.constant.*;
import com.ute.utecommerce.service.AuditLogService.Entry;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class ManagerOperations {
    private ManagerOperations() {}

    public record Dashboard(long totalShops, long pendingShops, long activeShops, long rejectedShops,
                            long suspendedShops, long totalProducts, long pendingProducts,
                            long visibleReviews, long hiddenReviews, long processingOrders,
                            List<ShopRow> recentShops, List<ProductRow> pendingItems, List<Entry> recentActivity) {}

    public record ShopRow(Long id, String name, String slug, String logoUrl, String bannerUrl,
                          String description, String address, String phone, Long ownerId, String ownerName,
                          String ownerEmail, ShopStatus status, String rejectionReason,
                          LocalDateTime createdAt, long productCount) {}

    public record ShopDetail(@JsonUnwrapped ShopRow shop, List<ProductRow> products, List<Entry> history) {}

    public enum ProductFilter { PENDING, APPROVED, REJECTED, HIDDEN, INACTIVE, DRAFT }

    public record ProductRow(Long id, String name, Long shopId, String shopName, Long categoryId,
                             String categoryName, ProductStatus status, ApprovalStatus approvalStatus,
                             String rejectionReason, LocalDateTime updatedAt) {}

    public record Moderation(@NotNull LocalDateTime updatedAt, @Size(max=2000) String reason) {}

    public record Feedback(Long id, Long shopId, String shopName, String productName, String reviewerName,
                           byte rating, String comment, List<String> images, String sellerReply,
                           LocalDateTime createdAt, String status) {}

    public record Visibility(@NotNull Boolean visible, @Size(max=2000) String reason) {}

    public record Parcel(Long id, String orderCode, String shopOrderCode, String shopName,
                         BigDecimal totalAmount, ShopOrderStatus status, LocalDateTime createdAt) {}
}
