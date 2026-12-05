package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.ShippingProvider;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShippingProviderRepository extends JpaRepository<ShippingProvider, Long> {

    Optional<ShippingProvider> findByCode(String code);

    List<ShippingProvider> findByStatusOrderByNameAsc(String status);
}
