package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.CartItem;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CartItemRepository extends JpaRepository<CartItem, Long> {

    @EntityGraph(attributePaths = "variant.product.shop")
    List<CartItem> findByCart_IdOrderByIdAsc(Long cartId);

    Optional<CartItem> findByCart_IdAndVariant_Id(Long cartId, Long variantId);

    Optional<CartItem> findByIdAndCart_User_Id(Long id, Long userId);

    @Query("select i.variant.id from CartItem i where i.cart.id = :cartId and i.id in :ids order by i.variant.id")
    List<Long> selectedVariantIds(Long cartId, List<Long> ids);

    @Modifying
    @Query("delete from CartItem i where i.cart.id = :cartId and i.id in :ids")
    int deleteSelected(Long cartId, List<Long> ids);

    @Modifying
    @Query("delete from CartItem i where i.cart.id = :cartId")
    void clear(Long cartId);
}
