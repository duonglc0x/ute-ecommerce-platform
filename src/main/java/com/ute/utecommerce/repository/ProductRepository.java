package com.ute.utecommerce.repository;

import com.ute.utecommerce.constant.ApprovalStatus;
import com.ute.utecommerce.constant.ProductStatus;
import com.ute.utecommerce.entity.Product;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

/**
 * Product queries exclude soft-deleted rows when named with DeletedAtIsNull.
 * Inherited CRUD and specification queries include all rows unless explicitly filtered.
 */
public interface ProductRepository extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p where p.id = :id and p.deletedAt is null")
    Optional<Product> lockForEdit(Long id);

    @EntityGraph(attributePaths = "shop")
    List<Product> findByIdIn(Collection<Long> ids);

    @EntityGraph(attributePaths = "shop")
    @Query("""
            select p from Product p where p.deletedAt is null
              and (:shopId is null or p.shop.id = :shopId)
              and (:status is null or p.status = :status)
              and (:approval is null or p.approvalStatus = :approval)
              and (locate(lower(:q), lower(p.name)) > 0 or exists (
                    select v.id from ProductVariant v where v.product = p and locate(lower(:q),lower(v.sku)) > 0))
            order by p.updatedAt desc, p.id desc
            """)
    Page<Product> manage(Long shopId, ProductStatus status, ApprovalStatus approval, String q, Pageable page);

    Optional<Product> findByIdAndDeletedAtIsNull(Long id);

    Optional<Product> findBySlugAndDeletedAtIsNull(String slug);

    boolean existsBySlug(String slug);

    Page<Product> findByShop_IdAndDeletedAtIsNull(Long shopId, Pageable pageable);

    Page<Product> findByStatusAndApprovalStatusAndDeletedAtIsNull(ProductStatus status, ApprovalStatus approvalStatus, Pageable pageable);

    Page<Product> findByCategory_IdAndStatusAndApprovalStatusAndDeletedAtIsNull(Long categoryId, ProductStatus status, ApprovalStatus approvalStatus, Pageable pageable);

    Page<Product> findByNameContainingIgnoreCaseAndStatusAndApprovalStatusAndDeletedAtIsNull(String name, ProductStatus status, ApprovalStatus approvalStatus, Pageable pageable);
}
