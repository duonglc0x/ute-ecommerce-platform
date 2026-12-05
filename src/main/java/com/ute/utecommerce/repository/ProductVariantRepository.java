package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.ProductVariant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductVariantRepository extends JpaRepository<ProductVariant, Long> {

    Optional<ProductVariant> findBySku(String sku);

    boolean existsBySku(String sku);

    List<ProductVariant> findByProduct_IdOrderByIdAsc(Long productId);

    List<ProductVariant> findByProduct_IdAndStatusOrderByIdAsc(Long productId, String status);
}
