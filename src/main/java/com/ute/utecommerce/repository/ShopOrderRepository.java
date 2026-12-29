package com.ute.utecommerce.repository;

import com.ute.utecommerce.constant.ShopOrderStatus;
import com.ute.utecommerce.entity.ShopOrder;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShopOrderRepository extends JpaRepository<ShopOrder, Long> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    List<ShopOrder> findLockedByOrder_IdOrderByIdAsc(Long orderId);

    Optional<ShopOrder> findByShopOrderCode(String shopOrderCode);

    Optional<ShopOrder> findByOrder_IdAndShop_Id(Long orderId, Long shopId);

    List<ShopOrder> findByOrder_IdOrderByIdAsc(Long orderId);

    Page<ShopOrder> findByShop_IdOrderByCreatedAtDescIdDesc(Long shopId, Pageable pageable);

    Page<ShopOrder> findByShop_IdAndStatus(Long shopId, ShopOrderStatus status, Pageable pageable);
}
