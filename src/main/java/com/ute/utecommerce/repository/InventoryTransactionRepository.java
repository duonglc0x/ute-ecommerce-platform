package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.InventoryTransaction;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InventoryTransactionRepository extends JpaRepository<InventoryTransaction, Long> {

    Page<InventoryTransaction> findByVariant_Id(Long variantId, Pageable pageable);

    List<InventoryTransaction> findByOrderItem_IdOrderByCreatedAtAscIdAsc(Long orderItemId);
}
