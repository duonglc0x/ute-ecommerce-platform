package com.ute.utecommerce.repository;

import com.ute.utecommerce.constant.StockReservationStatus;
import com.ute.utecommerce.entity.StockReservation;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockReservationRepository extends JpaRepository<StockReservation, Long> {

    Optional<StockReservation> findByOrderItem_Id(Long orderItemId);

    List<StockReservation> findByOrderItem_ShopOrder_IdAndStatus(Long shopOrderId, StockReservationStatus status);

    Page<StockReservation> findByStatusAndExpiresAtLessThanEqual(StockReservationStatus status, LocalDateTime now, Pageable pageable);
}
