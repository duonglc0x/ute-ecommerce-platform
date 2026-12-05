package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.SellerPayout;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SellerPayoutRepository extends JpaRepository<SellerPayout, Long> {

    Optional<SellerPayout> findByPayoutCode(String payoutCode);

    Optional<SellerPayout> findByShopOrder_Id(Long shopOrderId);

    Page<SellerPayout> findByShopOrder_Shop_Id(Long shopId, Pageable pageable);

    Page<SellerPayout> findByStatus(String status, Pageable pageable);
}
