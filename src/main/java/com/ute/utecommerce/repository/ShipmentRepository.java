package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.Shipment;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShipmentRepository extends JpaRepository<Shipment, Long> {

    Optional<Shipment> findByShopOrder_Id(Long shopOrderId);

    Optional<Shipment> findByProvider_IdAndTrackingNumber(Long providerId, String trackingNumber);

    Page<Shipment> findByShopOrder_Shop_IdAndStatus(Long shopId, String status, Pageable pageable);
}
