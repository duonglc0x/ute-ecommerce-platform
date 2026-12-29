package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.CodReceipt;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CodReceiptRepository extends JpaRepository<CodReceipt, Long> {
    List<CodReceipt> findByPayment_IdOrderByIdAsc(Long paymentId);
}
