package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.VoucherUsage;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface VoucherUsageRepository extends JpaRepository<VoucherUsage, Long> {

    List<VoucherUsage> findByOrder_Id(Long orderId);

    long countByVoucher_IdAndStatus(Long voucherId, String status);

    long countByVoucher_IdAndUser_IdAndStatus(Long voucherId, Long userId, String status);

    @EntityGraph(attributePaths={"order","shopOrder"})
    Page<VoucherUsage> findByVoucher_IdOrderByUsedAtDescIdDesc(Long voucherId, Pageable pageable);

    interface Totals {
        Long getVoucherId();
        long getUsed();
        long getByActor();
    }

    @Query("""
            select u.voucher.id as voucherId, count(u) as used,
                   sum(case when u.user.id=:actor then 1 else 0 end) as byActor
            from VoucherUsage u where u.voucher.id in :ids and u.status='APPLIED'
            group by u.voucher.id
            """)
    List<Totals> totals(List<Long> ids, Long actor);
}
