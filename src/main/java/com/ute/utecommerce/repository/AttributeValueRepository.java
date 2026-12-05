package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.AttributeValue;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttributeValueRepository extends JpaRepository<AttributeValue, Long> {

    List<AttributeValue> findByAttribute_IdOrderByIdAsc(Long attributeId);

    Optional<AttributeValue> findByAttribute_IdAndValue(Long attributeId, String value);
}
