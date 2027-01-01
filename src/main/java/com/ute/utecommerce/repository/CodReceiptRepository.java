package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.CodReceipt;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CodReceiptRepository extends JpaRepository<CodReceipt, Long> {
    Optional<CodReceipt> findByShopOrder_Id(Long shopOrderId);
    List<CodReceipt> findByPayment_IdOrderByIdAsc(Long paymentId);
}
