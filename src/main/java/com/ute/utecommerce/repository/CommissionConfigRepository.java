package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.CommissionConfig;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CommissionConfigRepository extends JpaRepository<CommissionConfig, Long> {

    List<CommissionConfig> findByShop_IdOrderByEffectiveFromDesc(Long shopId);

    List<CommissionConfig> findByCategory_IdOrderByEffectiveFromDesc(Long categoryId);

    List<CommissionConfig> findByShopIsNullAndCategoryIsNullOrderByEffectiveFromDesc();
}
