package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.OrderItem;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {

    List<OrderItem> findByShopOrder_IdOrderByIdAsc(Long shopOrderId);

    Optional<OrderItem> findByShopOrder_IdAndVariant_Id(Long shopOrderId, Long variantId);

    Optional<OrderItem> findByIdAndShopOrder_Order_User_Id(Long id, Long actor);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select i from OrderItem i join fetch i.shopOrder s join fetch s.order o
            where i.id = :id and o.user.id = :actor
            """)
    Optional<OrderItem> lockForReview(Long id, Long actor);
}
