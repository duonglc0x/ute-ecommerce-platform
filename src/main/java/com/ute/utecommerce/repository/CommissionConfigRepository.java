package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.CommissionConfig;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CommissionConfigRepository extends JpaRepository<CommissionConfig, Long> {

    @org.springframework.data.jpa.repository.Query("""
            select c from CommissionConfig c where c.effectiveFrom <= :now
              and (c.effectiveTo is null or c.effectiveTo > :now)
              and (c.shop is null or c.shop.id in :shops)
            order by case when c.shop is null then 1 else 0 end,
                     case when c.category is null then 1 else 0 end, c.effectiveFrom desc, c.id desc
            """)
    List<CommissionConfig> active(List<Long> shops, java.time.LocalDateTime now);

    List<CommissionConfig> findByShop_IdOrderByEffectiveFromDesc(Long shopId);

    List<CommissionConfig> findByCategory_IdOrderByEffectiveFromDesc(Long categoryId);

    List<CommissionConfig> findByShopIsNullAndCategoryIsNullOrderByEffectiveFromDesc();
}
