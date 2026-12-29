package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.CassoEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CassoEventRepository extends JpaRepository<CassoEvent, Long> {
    boolean existsByProviderTransactionId(String providerTransactionId);
}
