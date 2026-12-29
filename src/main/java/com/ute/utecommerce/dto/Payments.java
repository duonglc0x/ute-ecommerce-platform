package com.ute.utecommerce.dto;

import com.ute.utecommerce.constant.PaymentStatus;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class Payments {
    private Payments() {}

    public record Collection(@NotNull @PositiveOrZero @Digits(integer=13, fraction=2) BigDecimal amount) {}
    public record Receipt(Long shopOrderId, BigDecimal amount, LocalDateTime collectedAt) {}
    public record Transaction(Long orderId, String orderCode, String paymentCode, String method,
                              PaymentStatus status, BigDecimal amount, LocalDateTime paidAt, String providerTransactionId) {}
    public record Page(List<Transaction> items, int page, int totalPages) {}
    public record Event(String providerTransactionId, String paymentCode, String bankReference,
                        String accountSuffix, BigDecimal amount, String outcome, LocalDateTime receivedAt) {}
    public record Events(List<Event> items, int page, int totalPages) {}
    public record View(Long orderId, String orderCode, String paymentCode, String method, PaymentStatus status,
                       BigDecimal amount, BigDecimal collected, LocalDateTime paidAt, LocalDateTime expiresAt,
                       boolean canPay, List<Transaction> transactions, List<Receipt> receipts,
                       String qrUrl, String bankName, String accountNo, String accountName, String description) {}
}
