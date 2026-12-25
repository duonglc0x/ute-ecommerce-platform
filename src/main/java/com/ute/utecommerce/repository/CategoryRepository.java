package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.Category;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    interface Branch {
        Long getId();
        Long getParentId();
    }

    @Query("select c.id as id, c.parent.id as parentId from Category c where c.status = 'ACTIVE'")
    List<Branch> activeBranches();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Category> findLockedById(Long id);

    @Query("""
            select exists (select c.id from Category c where c.parent.id = :id)
                or exists (select p.id from Product p where p.category.id = :id)
                or exists (select f.id from CommissionConfig f where f.category.id = :id)
            """)
    boolean isInUse(Long id);

    Optional<Category> findBySlug(String slug);

    boolean existsBySlug(String slug);

    List<Category> findByParentIsNullAndStatusOrderByNameAsc(String status);

    List<Category> findByParent_IdAndStatusOrderByNameAsc(Long parentId, String status);
}
