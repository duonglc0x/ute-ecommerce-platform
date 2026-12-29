package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.Voucher;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface VoucherRepository extends JpaRepository<Voucher, Long> {

    Optional<Voucher> findByCode(String code);

    boolean existsByCode(String code);

    Page<Voucher> findByShop_IdAndStatus(Long shopId, String status, Pageable pageable);

    Page<Voucher> findByShopIsNullAndStatus(String status, Pageable pageable);

    @Query("""
            select v from Voucher v
            where ((:shopId is null and v.shop is null) or v.shop.id = :shopId)
              and (:status = '' or v.status = :status) and locate(:q, v.code) > 0
            order by v.id desc
            """)
    Page<Voucher> search(Long shopId, String q, String status, Pageable page);

    @Query("""
            select v from Voucher v
            where ((:shopId is null and v.shop is null) or v.shop.id = :shopId)
              and v.status = 'ACTIVE' and v.startAt <= :now and v.endAt > :now
              and (v.usageLimit is null or v.usageLimit > (
                  select count(u) from VoucherUsage u where u.voucher=v and u.status='APPLIED'))
              and v.perUserLimit > (select count(u) from VoucherUsage u
                  where u.voucher=v and u.user.id=:actor and u.status='APPLIED')
            order by v.endAt, v.id
            """)
    List<Voucher> available(Long actor, Long shopId, LocalDateTime now);

    @Query("select v.id from Voucher v where v.code in :codes order by v.id")
    List<Long> idsForCodes(Collection<String> codes);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from Voucher v where v.id in :ids order by v.id")
    List<Voucher> lockByIds(Collection<Long> ids);
}
