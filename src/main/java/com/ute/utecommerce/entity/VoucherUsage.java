package com.ute.utecommerce.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

@Entity
@Table(name = "voucher_usages", uniqueConstraints = {
    @UniqueConstraint(columnNames = {"voucher_id", "order_id", "scope_id"})
})
@Getter
@Setter
@NoArgsConstructor
public class VoucherUsage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "voucher_id", nullable = false)
    private Voucher voucher;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "shop_order_id", nullable = true)
    private ShopOrder shopOrder;

    @Column(name = "discount_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal discountAmount;

    @Column(name = "status", nullable = false, length = 30)
    private String status = "APPLIED";

    @Column(name = "used_at", nullable = false, columnDefinition = "DATETIME(6)")
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    private LocalDateTime usedAt;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "scope_id", insertable = false, updatable = false)
    private Long scopeId;

    @PrePersist
    private void initializeTimestamps() {
        if (usedAt == null) usedAt = LocalDateTime.now(java.time.Clock.systemUTC());
    }

}
