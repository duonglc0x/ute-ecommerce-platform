package com.ute.utecommerce.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Includes unmatched credits and rejected transfers, even when there is no corresponding payment. */
@Entity
@Table(name = "casso_events")
@Getter
@Setter
@NoArgsConstructor
public class CassoEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "provider_transaction_id", nullable = false, unique = true, length = 64)
    private String providerTransactionId;

    @Column(name = "payment_code", length = 30)
    private String paymentCode;

    @Column(name = "bank_reference")
    private String bankReference;

    @Column(name = "account_suffix", length = 4)
    private String accountSuffix;

    @Column(precision = 22, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 64)
    private String outcome;

    @Column(name = "received_at", nullable = false, columnDefinition = "DATETIME(6)", updatable = false)
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    private LocalDateTime receivedAt;
}
