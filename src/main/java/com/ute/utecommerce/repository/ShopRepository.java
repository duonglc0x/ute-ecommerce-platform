package com.ute.utecommerce.repository;

import com.ute.utecommerce.constant.ShopStatus;
import com.ute.utecommerce.entity.Shop;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShopRepository extends JpaRepository<Shop, Long> {

    Optional<Shop> findByOwner_Id(Long ownerId);

    Optional<Shop> findBySlug(String slug);

    boolean existsByOwner_Id(Long ownerId);

    boolean existsBySlug(String slug);

    Page<Shop> findByStatus(ShopStatus status, Pageable pageable);
}
