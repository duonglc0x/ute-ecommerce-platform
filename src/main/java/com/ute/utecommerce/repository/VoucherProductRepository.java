package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.VoucherProduct;
import com.ute.utecommerce.entity.VoucherProductId;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface VoucherProductRepository extends JpaRepository<VoucherProduct, VoucherProductId> {

    List<VoucherProduct> findByVoucher_Id(Long voucherId);

    boolean existsByVoucher_IdAndProduct_Id(Long voucherId, Long productId);

    @Query("select p.id from VoucherProduct p where p.voucher.id in :ids order by p.product.id")
    List<VoucherProductId> productKeys(List<Long> ids);

    default Map<Long,List<Long>> productIds(List<Long> ids) {
        return productKeys(ids).stream().collect(Collectors.groupingBy(VoucherProductId::getVoucherId,
                Collectors.mapping(VoucherProductId::getProductId, Collectors.toList())));
    }
}
