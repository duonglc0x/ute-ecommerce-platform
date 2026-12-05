package com.ute.utecommerce.repository;

import com.ute.utecommerce.constant.OrderCancelRequestStatus;
import com.ute.utecommerce.entity.OrderCancelRequest;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderCancelRequestRepository extends JpaRepository<OrderCancelRequest, Long> {

    List<OrderCancelRequest> findByShopOrder_IdOrderByCreatedAtDescIdDesc(Long shopOrderId);

    Page<OrderCancelRequest> findByShopOrder_Shop_IdAndStatus(Long shopId, OrderCancelRequestStatus status, Pageable pageable);

    boolean existsByShopOrder_IdAndStatus(Long shopOrderId, OrderCancelRequestStatus status);
}
