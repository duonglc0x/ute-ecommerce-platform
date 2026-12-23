package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.ProductImage;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductImageRepository extends JpaRepository<ProductImage, Long> {
    List<ProductImage> findByProduct_IdInOrderByIsPrimaryDescSortOrderAscIdAsc(List<Long> ids);

    List<ProductImage> findByProduct_IdOrderBySortOrderAscIdAsc(Long productId);

    Optional<ProductImage> findByProduct_IdAndIsPrimaryTrue(Long productId);
}
