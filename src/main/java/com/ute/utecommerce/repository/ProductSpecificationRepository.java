package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.ProductSpecification;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductSpecificationRepository extends JpaRepository<ProductSpecification, Long> {

    List<ProductSpecification> findByProduct_IdOrderBySortOrderAscIdAsc(Long productId);

    Optional<ProductSpecification> findByProduct_IdAndName(Long productId, String name);
}
