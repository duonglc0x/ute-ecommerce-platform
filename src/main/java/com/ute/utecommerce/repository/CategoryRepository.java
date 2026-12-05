package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.Category;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    Optional<Category> findBySlug(String slug);

    boolean existsBySlug(String slug);

    List<Category> findByParentIsNullAndStatusOrderByNameAsc(String status);

    List<Category> findByParent_IdAndStatusOrderByNameAsc(Long parentId, String status);
}
