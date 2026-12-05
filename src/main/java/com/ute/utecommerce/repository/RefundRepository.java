package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.Refund;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RefundRepository extends JpaRepository<Refund, Long> {

    Optional<Refund> findByRefundCode(String refundCode);

    List<Refund> findByPayment_IdOrderByCreatedAtDescIdDesc(Long paymentId);

    List<Refund> findByShopOrder_IdOrderByCreatedAtDescIdDesc(Long shopOrderId);
}
