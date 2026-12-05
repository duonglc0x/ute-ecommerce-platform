package com.ute.utecommerce.entity;

import com.ute.utecommerce.constant.ShopOrderStatus;
import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "shop_orders", uniqueConstraints = {
    @UniqueConstraint(columnNames = {"order_id", "shop_id"})
})
@Getter
@Setter
@NoArgsConstructor
public class ShopOrder extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @Column(name = "shop_order_code", nullable = false, unique = true, length = 50)
    private String shopOrderCode;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shop_id", nullable = false)
    private Shop shop;

    @Column(name = "subtotal", nullable = false, precision = 15, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "shipping_fee", nullable = false, precision = 15, scale = 2)
    private BigDecimal shippingFee = new BigDecimal("0");

    @Column(name = "shop_discount", nullable = false, precision = 15, scale = 2)
    private BigDecimal shopDiscount = new BigDecimal("0");

    @Column(name = "platform_discount", nullable = false, precision = 15, scale = 2)
    private BigDecimal platformDiscount = new BigDecimal("0");

    @Column(name = "commission_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal commissionAmount = new BigDecimal("0");

    @Column(name = "total_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "seller_revenue", nullable = false, precision = 15, scale = 2)
    private BigDecimal sellerRevenue = new BigDecimal("0");

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 30)
    private ShopOrderStatus status = ShopOrderStatus.PENDING;

    @Column(name = "note", columnDefinition = "TEXT")
    private String note;

}
