package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.Wishlist;
import com.ute.utecommerce.entity.WishlistId;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WishlistRepository extends JpaRepository<Wishlist, WishlistId> {

    Page<Wishlist> findByUser_IdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    boolean existsByUser_IdAndProduct_Id(Long userId, Long productId);

    @EntityGraph(attributePaths = {"product.shop", "product.brand"})
    List<Wishlist> findByUser_IdOrderByCreatedAtDescIdProductIdDesc(Long userId);

    @Query("select w.id.productId from Wishlist w where w.id.userId = :userId order by w.createdAt desc, w.id.productId desc")
    List<Long> productIds(Long userId);
}
