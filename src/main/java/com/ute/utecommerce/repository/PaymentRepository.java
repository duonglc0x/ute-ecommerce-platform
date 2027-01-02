package com.ute.utecommerce.repository;

import com.ute.utecommerce.constant.PaymentStatus;
import com.ute.utecommerce.entity.Payment;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    @Override
    @EntityGraph(attributePaths = "order")
    Page<Payment> findAll(Pageable pageable);

    @org.springframework.data.jpa.repository.Query("select p.order.id from Payment p where p.transactionCode = :code")
    Optional<Long> orderIdForCode(String code);

    Optional<Payment> findByTransactionCode(String transactionCode);

    Optional<Payment> findByProviderAndProviderTransactionId(String provider, String providerTransactionId);

    List<Payment> findByOrder_IdOrderByCreatedAtDescIdDesc(Long orderId);

    List<Payment> findByOrder_IdAndStatus(Long orderId, PaymentStatus status);
}
