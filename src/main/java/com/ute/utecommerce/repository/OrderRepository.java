package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.Order;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRepository extends JpaRepository<Order, Long> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    Optional<Order> findLockedById(Long id);

    Optional<Order> findByOrderCode(String orderCode);

    Optional<Order> findByUser_IdAndRequestKey(Long userId, String requestKey);

    Optional<Order> findByIdAndUser_Id(Long id, Long userId);

    Page<Order> findByUser_IdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);

    Page<Order> findByUser_IdAndPaymentStatus(Long userId, String paymentStatus, Pageable pageable);
}
