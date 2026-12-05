package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.VoucherUsage;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VoucherUsageRepository extends JpaRepository<VoucherUsage, Long> {

    List<VoucherUsage> findByOrder_Id(Long orderId);

    long countByVoucher_IdAndStatus(Long voucherId, String status);

    long countByVoucher_IdAndUser_IdAndStatus(Long voucherId, Long userId, String status);
}
