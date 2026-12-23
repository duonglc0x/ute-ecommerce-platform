package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.Brand;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface BrandRepository extends JpaRepository<Brand, Long> {

    @Query("select exists (select p.id from Product p where p.brand.id = :id)")
    boolean isInUse(Long id);

    Optional<Brand> findBySlug(String slug);

    boolean existsBySlug(String slug);

    Page<Brand> findByStatus(String status, Pageable pageable);
}
