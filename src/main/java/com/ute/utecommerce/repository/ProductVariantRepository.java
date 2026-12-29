package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.ProductVariant;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ProductVariantRepository extends JpaRepository<ProductVariant, Long> {

    Optional<ProductVariant> findBySku(String sku);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from ProductVariant v where v.id in :ids order by v.id")
    List<ProductVariant> lockForCheckout(List<Long> ids);

    boolean existsBySku(String sku);

    List<ProductVariant> findByProduct_IdOrderByIdAsc(Long productId);

    List<ProductVariant> findByProduct_IdAndStatusOrderByIdAsc(Long productId, String status);

    @EntityGraph(attributePaths = "product")
    @Query("""
            select v from ProductVariant v join v.product p
            where p.shop.id = :shopId and p.deletedAt is null
              and (:q = '' or locate(lower(:q), lower(v.sku)) > 0
                   or locate(lower(:q), lower(p.name)) > 0 or locate(lower(:q), lower(v.name)) > 0)
            order by p.id desc, v.id
            """)
    Page<ProductVariant> searchInventory(Long shopId, String q, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select v from ProductVariant v join fetch v.product p
            where v.id = :id and p.shop.id = :shopId and p.deletedAt is null
            """)
    Optional<ProductVariant> lockInventory(Long shopId, Long id);

    boolean existsByIdAndProduct_Shop_IdAndProduct_DeletedAtIsNull(Long id, Long shopId);
}
