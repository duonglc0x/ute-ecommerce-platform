package com.ute.utecommerce.repository;

import com.ute.utecommerce.constant.ApprovalStatus;
import com.ute.utecommerce.constant.ProductStatus;
import com.ute.utecommerce.entity.Product;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * Product queries exclude soft-deleted rows when named with DeletedAtIsNull.
 * Inherited CRUD and specification queries include all rows unless explicitly filtered.
 */
public interface ProductRepository extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {

    Optional<Product> findByIdAndDeletedAtIsNull(Long id);

    Optional<Product> findBySlugAndDeletedAtIsNull(String slug);

    boolean existsBySlug(String slug);

    Page<Product> findByShop_IdAndDeletedAtIsNull(Long shopId, Pageable pageable);

    Page<Product> findByStatusAndApprovalStatusAndDeletedAtIsNull(ProductStatus status, ApprovalStatus approvalStatus, Pageable pageable);

    Page<Product> findByCategory_IdAndStatusAndApprovalStatusAndDeletedAtIsNull(Long categoryId, ProductStatus status, ApprovalStatus approvalStatus, Pageable pageable);

    Page<Product> findByNameContainingIgnoreCaseAndStatusAndApprovalStatusAndDeletedAtIsNull(String name, ProductStatus status, ApprovalStatus approvalStatus, Pageable pageable);
}
