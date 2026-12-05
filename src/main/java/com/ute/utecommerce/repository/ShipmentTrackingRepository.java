package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.ShipmentTracking;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShipmentTrackingRepository extends JpaRepository<ShipmentTracking, Long> {

    List<ShipmentTracking> findByShipment_IdOrderByEventAtAscIdAsc(Long shipmentId);
}
