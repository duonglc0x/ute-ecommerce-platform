package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.Wishlist;
import com.ute.utecommerce.entity.WishlistId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WishlistRepository extends JpaRepository<Wishlist, WishlistId> {

    Page<Wishlist> findByUser_IdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    boolean existsByUser_IdAndProduct_Id(Long userId, Long productId);
}
