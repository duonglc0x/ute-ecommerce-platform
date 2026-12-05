package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.PaymentSession;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentSessionRepository extends JpaRepository<PaymentSession, Long> {

    Optional<PaymentSession> findBySessionCode(String sessionCode);

    List<PaymentSession> findByPayment_IdOrderByCreatedAtDescIdDesc(Long paymentId);

    Page<PaymentSession> findByStatusAndExpiresAtLessThanEqual(String status, LocalDateTime now, Pageable pageable);
}
