package com.ute.utecommerce.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "shipments", uniqueConstraints = {
    @UniqueConstraint(columnNames = {"provider_id", "tracking_number"})
})
@Getter
@Setter
@NoArgsConstructor
public class Shipment extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shop_order_id", nullable = false, unique = true)
    private ShopOrder shopOrder;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "provider_id", nullable = false)
    private ShippingProvider provider;

    @Column(name = "tracking_number", length = 100)
    private String trackingNumber;

    @Column(name = "status", nullable = false, length = 30)
    private String status = "PENDING";

    @Column(name = "shipping_fee", nullable = false, precision = 15, scale = 2)
    private BigDecimal shippingFee = new BigDecimal("0");

    @Column(name = "shipped_at", columnDefinition = "DATETIME(6)")
    private LocalDateTime shippedAt;

    @Column(name = "delivered_at", columnDefinition = "DATETIME(6)")
    private LocalDateTime deliveredAt;

}
