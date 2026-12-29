package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.OrderStatusHistory;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderStatusHistoryRepository extends JpaRepository<OrderStatusHistory, Long> {

    List<OrderStatusHistory> findByShopOrder_IdOrderByCreatedAtAscIdAsc(Long shopOrderId);

    List<OrderStatusHistory> findByShopOrder_IdInOrderByCreatedAtAscIdAsc(List<Long> ids);
}
