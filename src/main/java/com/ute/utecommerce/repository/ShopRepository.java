package com.ute.utecommerce.repository;

import com.ute.utecommerce.constant.ShopStatus;
import com.ute.utecommerce.entity.Shop;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ShopRepository extends JpaRepository<Shop, Long> {

    Optional<Shop> findByOwner_Id(Long ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Shop s where s.id = :id")
    Optional<Shop> lockById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Shop s where s.owner.id = :ownerId")
    Optional<Shop> lockByOwnerId(Long ownerId);

    @Query("select count(p) from Product p where p.shop.id = :shopId and p.deletedAt is null")
    long productCount(Long shopId);

    interface ReviewStats {
        long getTotal();
        Double getAverage();
    }

    @Query("""
            select count(r) as total, avg(r.rating) as average from Review r
            where r.orderItem.shopOrder.shop.id = :shopId and r.status = 'VISIBLE'
            """)
    ReviewStats visibleReviews(Long shopId);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("""
            select s from Shop s where s.id in
            (select v.product.shop.id from ProductVariant v where v.id in :ids) order by s.id
            """)
    java.util.List<Shop> lockForCheckout(java.util.List<Long> ids);

    Optional<Shop> findBySlug(String slug);

    boolean existsByOwner_Id(Long ownerId);

    boolean existsBySlug(String slug);

    Page<Shop> findByStatus(ShopStatus status, Pageable pageable);
}
