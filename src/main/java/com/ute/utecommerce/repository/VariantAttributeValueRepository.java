package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.VariantAttributeValue;
import com.ute.utecommerce.entity.VariantAttributeValueId;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VariantAttributeValueRepository extends JpaRepository<VariantAttributeValue, VariantAttributeValueId> {

    List<VariantAttributeValue> findByVariant_Id(Long variantId);

    Optional<VariantAttributeValue> findByVariant_IdAndAttributeId(Long variantId, Long attributeId);
}
