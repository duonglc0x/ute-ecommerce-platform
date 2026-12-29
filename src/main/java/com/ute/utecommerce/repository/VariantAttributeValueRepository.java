package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.VariantAttributeValue;
import com.ute.utecommerce.entity.VariantAttributeValueId;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;

public interface VariantAttributeValueRepository extends JpaRepository<VariantAttributeValue, VariantAttributeValueId> {
    @EntityGraph(attributePaths = {"attributeValue", "attribute"})
    List<VariantAttributeValue> findByVariant_Product_IdOrderByAttributeIdAsc(Long productId);

    List<VariantAttributeValue> findByVariant_Id(Long variantId);

    @EntityGraph(attributePaths = {"attributeValue", "attribute"})
    List<VariantAttributeValue> findByVariant_IdInOrderByAttributeIdAsc(List<Long> variantIds);

    Optional<VariantAttributeValue> findByVariant_IdAndAttributeId(Long variantId, Long attributeId);
}
