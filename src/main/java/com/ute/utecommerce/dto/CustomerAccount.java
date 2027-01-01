package com.ute.utecommerce.dto;

import com.ute.utecommerce.constant.ShopOrderStatus;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class CustomerAccount {
    private CustomerAccount() {}

    public record AddressInput(@NotBlank @Size(max=255) String receiverName,
                               @NotBlank @Pattern(regexp="[+]?[0-9]{8,19}") String receiverPhone,
                               @NotBlank @Size(max=100) String province, @Size(max=100) String district,
                               @NotBlank @Size(max=100) String ward,
                               @NotBlank @Size(max=500) String addressDetail, boolean isDefault) {}
    public record AddressView(Long id, String receiverName, String receiverPhone, String province,
                              String district, String ward, String addressDetail, boolean isDefault) {}
    public record Notice(Long id, String title, String content, String type, String targetUrl, boolean isRead,
                         LocalDateTime createdAt) {}
    public record Notices(List<Notice> items, int page, int totalPages, long unread) {}
    public record Line(String productName, String variantName, String sku, String imageUrl,
                       BigDecimal unitPrice, int quantity, BigDecimal totalPrice, Long orderItemId,
                       boolean canReview, boolean reviewed, Long reviewId) {}
    public record StatusEvent(String oldStatus, String newStatus, String note, LocalDateTime createdAt) {}
    public record Parcel(String shopName, String shopOrderCode, ShopOrderStatus status,
                         String carrier, String trackingNumber, List<Line> items, Long shopId,
                         BigDecimal subtotal, BigDecimal shippingFee, BigDecimal discountAmount,
                         BigDecimal totalAmount, String note, List<StatusEvent> history, Long id,
                         LocalDateTime updatedAt, Fulfilment.Delivery shipment, String refundStatus, BigDecimal refundAmount,
                         List<Fulfilment.Cancellation> cancellations, String paymentStatus, boolean canCancel,
                         boolean canRequestCancellation, boolean canConfirmReceipt, boolean canTrackShipment,
                         boolean hasPendingCancellation) {}
    public record Purchase(Long id, String orderCode, LocalDateTime createdAt, String paymentMethod,
                           String paymentStatus, BigDecimal totalAmount, BigDecimal subtotal,
                           BigDecimal shippingFee, BigDecimal discountAmount,
                           AddressView delivery, List<Parcel> shops, String aggregateStatus, boolean canCancelOrder) {}
    public record History(List<Purchase> items, int page, int totalPages) {}
}
