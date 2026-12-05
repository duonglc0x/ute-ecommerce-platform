package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.Voucher;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VoucherRepository extends JpaRepository<Voucher, Long> {

    Optional<Voucher> findByCode(String code);

    boolean existsByCode(String code);

    Page<Voucher> findByShop_IdAndStatus(Long shopId, String status, Pageable pageable);

    Page<Voucher> findByShopIsNullAndStatus(String status, Pageable pageable);
}
