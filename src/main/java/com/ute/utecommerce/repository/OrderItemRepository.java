package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.OrderItem;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {

    List<OrderItem> findByShopOrder_IdOrderByIdAsc(Long shopOrderId);

    Optional<OrderItem> findByShopOrder_IdAndVariant_Id(Long shopOrderId, Long variantId);
}
