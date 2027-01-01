package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.ProductVariant;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface CatalogSearchRepository extends Repository<ProductVariant, Long> {
    String VISIBLE = """
            from ProductVariant v join v.product p join p.shop s left join p.brand b
            where p.deletedAt is null and p.status = ACTIVE and p.approvalStatus = APPROVED
              and s.status = ACTIVE and s.owner.status <> BANNED and (b.id is null or b.status = 'ACTIVE')
              and p.category.id in :categoryIds and v.status = 'ACTIVE'
            """;
    String FILTERS = """
              and (:shopId is null or s.id = :shopId)
              and (:brandId is null or b.id = :brandId)
              and (:minPrice is null or v.price >= :minPrice)
              and (:maxPrice is null or v.price <= :maxPrice)
              and (:inStock = false or v.stockQuantity > v.reservedQuantity)
              and (:discounted = false or v.originalPrice > v.price)
              and (locate(lower(:q), lower(p.name)) > 0 or locate(lower(:q), lower(b.name)) > 0
                   or locate(lower(:q), lower(s.name)) > 0
                   or locate(lower(:q), lower(v.sku)) > 0)
            """;

    @Query(value = "select p.id " + VISIBLE + FILTERS + """
            group by p.id
            order by case when :sort = 'priceAsc' then min(v.price) end asc,
                     case when :sort = 'priceDesc' then min(v.price) end desc, p.id desc
            """, countQuery = "select count(distinct p.id) " + VISIBLE + FILTERS)
    Page<Long> search(String q, Set<Long> categoryIds, Long brandId, BigDecimal minPrice,
                      BigDecimal maxPrice, boolean inStock, boolean discounted, Long shopId, String sort, Pageable page);

    @Query("select v " + VISIBLE + FILTERS + " and p.id in :ids order by v.price, v.id")
    List<ProductVariant> matchingVariants(List<Long> ids, String q, Set<Long> categoryIds,
                                          Long brandId, BigDecimal minPrice, BigDecimal maxPrice, boolean inStock,
                                          boolean discounted, Long shopId);

    @Query("select count(distinct p.id) " + VISIBLE + " and s.id = :shopId")
    long visibleProducts(Long shopId, Set<Long> categoryIds);

    @Query("select count(v) " + VISIBLE + " and p.id = :id")
    long visibleVariantCount(Long id, Set<Long> categoryIds);

    @Query("select v " + VISIBLE + " and v.id in :ids")
    List<ProductVariant> visibleSkus(Set<Long> ids, Set<Long> categoryIds);

    @Query("select v " + VISIBLE + " and p.id in :ids order by v.price, v.id")
    List<ProductVariant> visibleOptions(List<Long> ids, Set<Long> categoryIds);

    List<ProductVariant> findByProduct_IdInOrderByPriceAscIdAsc(List<Long> ids);
}
