package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.ProductView;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductViewRepository extends JpaRepository<ProductView, Long> {

    Optional<ProductView> findByUser_IdAndProduct_Id(Long userId, Long productId);

    Page<ProductView> findByUser_IdOrderByViewedAtDescIdDesc(Long userId, Pageable pageable);
}
