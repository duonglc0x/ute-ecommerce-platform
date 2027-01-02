package com.ute.utecommerce.dto;

import com.ute.utecommerce.constant.*;
import com.ute.utecommerce.dto.CustomerAccount.*;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import java.util.Map;

public final class Fulfilment {
    private Fulfilment() {}

    public record Filters(@Size(max=255) String q, @Size(max=30) String status,
                          @Pattern(regexp="COD|VIETQR") String paymentMethod, @Positive Long shopId,
                          LocalDate from, LocalDate to, @Min(0) @Max(1000000) Integer page) {}
    public record Page<T>(List<T> items, int totalPages, long totalElements, Map<String,Long> stats) {}
    public record Handover(@NotNull @Positive Long providerId, @Size(max=500) String note) {}
    public record Update(@Size(max=255) String location, @Size(max=500) String description) {}
    public record Reason(@NotBlank @Size(max=500) String reason) {}
    public record Response(@Size(max=500) String responseNote) {}

    public record Carrier(Long id, String name, String code) {}
    public record TrackingEvent(String status, String location, String description, LocalDateTime eventAt) {}
    public record Delivery(Long id, String carrier, String trackingNumber, String status,
                           BigDecimal shippingFee, LocalDateTime shippedAt, LocalDateTime deliveredAt,
                           List<TrackingEvent> events) {}
    public record Cancellation(Long id, Long orderId, Long shopOrderId, String orderCode, String shopOrderCode,
                               String shopName, String customerName, String reason, OrderCancelRequestStatus status,
                               LocalDateTime createdAt, LocalDateTime reviewedAt, String reviewerName, String responseNote,
                               boolean canDecide) {}
    public record ParcelView(Long id, Long orderId, String orderCode, String shopOrderCode, Long shopId,
                             String shopName, LocalDateTime createdAt, LocalDateTime updatedAt, ShopOrderStatus status,
                             String receiverName, String receiverPhone, String address, String paymentMethod,
                             String paymentStatus, long quantity, BigDecimal subtotal, BigDecimal shippingFee,
                             BigDecimal shopDiscount, BigDecimal platformDiscount, BigDecimal totalAmount,
                             BigDecimal commissionAmount, BigDecimal sellerRevenue, String note, List<Line> items,
                             List<StatusEvent> history, Delivery shipment, String refundStatus, BigDecimal refundAmount,
                             List<Cancellation> cancellations, boolean canConfirm, boolean canPrepare, boolean canShip,
                             boolean canCollectCod, boolean canUpdateShipment, boolean hasPendingCancellation) {}
    public record Summary(Long id, String orderCode, BigDecimal totalAmount, String aggregateStatus,
                          String paymentStatus, BigDecimal collectedAmount, List<ParcelView> shops) {}
}
