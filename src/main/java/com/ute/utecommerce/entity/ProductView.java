package com.ute.utecommerce.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "product_views", uniqueConstraints = {
    @UniqueConstraint(columnNames = {"user_id", "product_id"})
})
@Getter
@Setter
@NoArgsConstructor
public class ProductView {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(name = "viewed_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime viewedAt;

    @Column(name = "view_count", nullable = false)
    private Long viewCount = 1L;

    @PrePersist
    private void initializeTimestamps() {
        if (viewedAt == null) viewedAt = LocalDateTime.now(java.time.Clock.systemUTC());
    }

}
