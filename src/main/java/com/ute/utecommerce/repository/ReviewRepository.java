package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.Review;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReviewRepository extends JpaRepository<Review, Long> {

    Optional<Review> findByOrderItem_Id(Long orderItemId);

    boolean existsByOrderItem_Id(Long orderItemId);

    Page<Review> findByOrderItem_Variant_Product_IdAndStatus(Long productId, String status, Pageable pageable);

    Page<Review> findByUser_Id(Long userId, Pageable pageable);

    Page<Review> findByOrderItem_ShopOrder_Shop_Id(Long shopId, Pageable pageable);
}
