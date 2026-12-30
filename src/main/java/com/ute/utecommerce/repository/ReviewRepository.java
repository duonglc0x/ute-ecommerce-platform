package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.Review;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ReviewRepository extends JpaRepository<Review, Long> {

    Optional<Review> findByOrderItem_Id(Long orderItemId);

    boolean existsByOrderItem_Id(Long orderItemId);

    Page<Review> findByOrderItem_Variant_Product_IdAndStatus(Long productId, String status, Pageable pageable);

    @EntityGraph(attributePaths = {"orderItem", "user"})
    Page<Review> findByUser_Id(Long userId, Pageable pageable);

    Page<Review> findByOrderItem_ShopOrder_Shop_Id(Long shopId, Pageable pageable);

    Optional<Review> findByIdAndUser_Id(Long id, Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Review r where r.id = :id")
    Optional<Review> lockById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Review r where r.id = :id and r.orderItem.shopOrder.shop.id = :shopId")
    Optional<Review> lockForReply(Long id, Long shopId);

    interface Link {
        Long getItemId();
        Long getReviewId();
    }

    @Query("select r.orderItem.id as itemId, r.id as reviewId from Review r where r.orderItem.shopOrder.id in :ids")
    List<Link> linksForParcels(List<Long> ids);

    @EntityGraph(attributePaths = {"orderItem", "user"})
    @Query("""
            select r from Review r
            where r.orderItem.variant.product.id = :productId and r.status = 'VISIBLE'
              and (:rating = 0 or r.rating = :rating)
              and (:hasComment = false or length(trim(r.comment)) > 0)
              and (:hasImages = false or exists (select m.id from ReviewMedia m
                    where m.review = r and m.mediaType = IMAGE))
            """)
    Page<Review> visible(Long productId, byte rating, boolean hasComment, boolean hasImages, Pageable page);

    @EntityGraph(attributePaths = {"orderItem", "user"})
    @Query("""
            select r from Review r where r.orderItem.shopOrder.shop.id = :shopId
              and (:rating = 0 or r.rating = :rating)
              and (:q = '' or locate(lower(:q), lower(r.orderItem.productName)) > 0)
              and (:replied is null or (:replied = true and r.sellerReply is not null)
                   or (:replied = false and r.sellerReply is null))
            """)
    Page<Review> forShop(Long shopId, byte rating, String q, Boolean replied, Pageable page);

    interface StarCount {
        int getStars();
        long getAmount();
        long getUnanswered();
    }

    String COUNTS = """
            select r.rating as stars, count(r) as amount, count(r) - count(r.sellerReply) as unanswered
            from Review r
            """;

    @Query(COUNTS + "where r.orderItem.variant.product.id = :productId and r.status = 'VISIBLE' group by r.rating")
    List<StarCount> visibleCounts(Long productId);

    @Query(COUNTS + "where r.orderItem.shopOrder.shop.id = :shopId group by r.rating")
    List<StarCount> shopCounts(Long shopId);
}
