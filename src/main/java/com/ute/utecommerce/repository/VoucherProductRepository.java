package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.VoucherProduct;
import com.ute.utecommerce.entity.VoucherProductId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VoucherProductRepository extends JpaRepository<VoucherProduct, VoucherProductId> {

    List<VoucherProduct> findByVoucher_Id(Long voucherId);

    boolean existsByVoucher_IdAndProduct_Id(Long voucherId, Long productId);
}
