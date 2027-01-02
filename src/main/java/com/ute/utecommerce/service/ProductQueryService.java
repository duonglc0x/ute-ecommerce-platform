package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.ApprovalStatus;
import com.ute.utecommerce.constant.ProductStatus;
import com.ute.utecommerce.dto.Products.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductQueryService {
    private final ProductRepository products;
    private final CatalogSearchRepository search;
    private final ProductImageRepository images;
    private final ProductSpecificationRepository specifications;
    private final ProductVariantRepository variants;
    private final VariantAttributeValueRepository links;
    private final TaxonomyService taxonomy;
    private final SellerAccess sellers;
    private final ShopRepository shops;

    private Shop activeShop(String slug) {
        return shops.findBySlug(slug)
                .filter(s -> s.getStatus() == com.ute.utecommerce.constant.ShopStatus.ACTIVE)
                .filter(s -> s.getOwner().getStatus() != com.ute.utecommerce.constant.UserStatus.BANNED)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Cửa hàng không hoạt động."));
    }

    public Storefront storefront(String slug) {
        var shop = activeShop(slug);
        var categories = taxonomy.activeCategoryIds(null);
        var reviews = shops.visibleReviews(shop.getId());
        long count = categories.isEmpty() ? 0 : search.visibleProducts(shop.getId(), categories);
        return new Storefront(shop.getId(), shop.getName(), shop.getSlug(), shop.getDescription(),
                shop.getLogoUrl(), shop.getBannerUrl(), shop.getCreatedAt(), count, reviews.getTotal(), reviews.getAverage());
    }

    public Results<Item> catalog(String slug, String q, Long categoryId, Long brandId, BigDecimal min, BigDecimal max,
                                 boolean inStock, boolean discounted, String sort, int page) {
        Long shopId = slug == null ? null : activeShop(slug).getId();
        if (min != null && max != null && min.compareTo(max) > 0) {
            throw new ResponseStatusException(BAD_REQUEST, "Khoảng giá không hợp lệ.");
        }
        var categories = taxonomy.activeCategoryIds(categoryId);
        if (categories.isEmpty()) return new Results<>(List.of(), 0, 0);
        var ids = search.search(q.strip(), categories, brandId, min, max, inStock, discounted, shopId, sort, PageRequest.of(page, 12));
        if (ids.isEmpty()) return new Results<>(List.of(), ids.getTotalPages(), ids.getTotalElements());
        var byId = products.findByIdIn(ids.getContent()).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
        var ordered = ids.stream().map(byId::get).filter(Objects::nonNull).toList();
        var matches = search.matchingVariants(ids.getContent(), q.strip(), categories, brandId, min, max, inStock, discounted, shopId);
        return new Results<>(items(ordered, matches, true), ids.getTotalPages(), ids.getTotalElements());
    }

    public Results<Item> seller(Long actor, String q, ProductStatus status, int page) {
        return manage(sellers.requireShop(actor).getId(), status, null, q, page);
    }

    public Results<Item> reviewList(String q, ApprovalStatus approval, int page) {
        return manage(null, ProductStatus.ACTIVE, approval, q, page);
    }

    private Results<Item> manage(Long shopId, ProductStatus status, ApprovalStatus approval, String q, int page) {
        var result = products.manage(shopId, status, approval, q.strip(), PageRequest.of(page, 12));
        var skus = search.findByProduct_IdInOrderByPriceAscIdAsc(result.stream().map(Product::getId).toList());
        return new Results<>(items(result.getContent(), skus, false),
                result.getTotalPages(), result.getTotalElements());
    }

    // Load all cards in batches, including products without an image.
    private List<Item> items(List<Product> rows, List<ProductVariant> skus, boolean published) {
        if (rows.isEmpty()) return List.of();
        var ids = rows.stream().map(Product::getId).toList();
        var photos = new HashMap<Long, String>();
        images.findByProduct_IdInOrderByIsPrimaryDescSortOrderAscIdAsc(ids)
                .forEach(i -> photos.putIfAbsent(i.getProduct().getId(), i.getImageUrl()));
        var grouped = skus.stream()
                .collect(Collectors.groupingBy(v -> v.getProduct().getId()));
        return rows.stream().filter(p -> !published || grouped.containsKey(p.getId())).map(p -> {
            var options = grouped.getOrDefault(p.getId(), List.of());
            var first = options.isEmpty() ? null : options.getFirst();
            return new Item(p.getId(), p.getName(), p.getCategory().getId(), brandId(p), p.getShop().getName(), p.getShop().getSlug(),
                    photos.getOrDefault(p.getId(), first == null ? null : first.getImageUrl()),
                    first == null ? null : first.getPrice(), first == null ? null : first.getOriginalPrice(),
                    options.stream().mapToLong(ProductQueryService::available).sum(),
                    p.getStatus(), p.getApprovalStatus(), options.size(), first == null ? null : first.getId());
        }).toList();
    }

    public Detail visible(Long id) {
        var categories = taxonomy.activeCategoryIds(null);
        if (categories.isEmpty() || search.visibleVariantCount(id, categories) == 0) throw missing();
        return detail(products.findByIdAndDeletedAtIsNull(id).orElseThrow(ProductQueryService::missing), true);
    }

    public Detail owned(Long actor, Long id) {
        Long shopId = sellers.requireShop(actor).getId();
        return detail(products.findByIdAndDeletedAtIsNull(id)
                .filter(p -> p.getShop().getId().equals(shopId)).orElseThrow(ProductQueryService::missing), false);
    }

    public Detail forReview(Long id) {
        return detail(products.findByIdAndDeletedAtIsNull(id)
                .filter(p -> p.getStatus() == ProductStatus.ACTIVE).orElseThrow(ProductQueryService::missing), false);
    }

    Detail detail(Product p, boolean published) {
        Long id = p.getId();
        var photos = images.findByProduct_IdInOrderByIsPrimaryDescSortOrderAscIdAsc(List.of(id)).stream()
                .map(i -> new Photo(i.getImageUrl())).toList();
        var specs = specifications.findByProduct_IdOrderBySortOrderAscIdAsc(id).stream()
                .map(s -> new Spec(s.getName(), s.getValue())).toList();
        var attributes = links.findByVariant_Product_IdOrderByAttributeIdAsc(id).stream()
                .collect(Collectors.groupingBy(l -> l.getVariant().getId(),
                        Collectors.mapping(l -> l.getAttributeValue().getId(), Collectors.toList())));
        var skus = variants.findByProduct_IdOrderByIdAsc(id).stream()
                .filter(v -> !published || v.getStatus().equals("ACTIVE"))
                .map(v -> new Variant(v.getId(), v.getSku(), v.getName(), v.getPrice(), v.getOriginalPrice(),
                        available(v), v.getWeightGram(), v.getImageUrl(), v.getStatus(),
                        attributes.getOrDefault(v.getId(), List.of()))).toList();
        return new Detail(id, p.getName(), p.getSlug(), p.getShop().getId(), p.getShop().getName(), p.getShop().getSlug(), p.getCategory().getId(), brandId(p),
                p.getShortDescription(), p.getDescription(), p.getStatus(), p.getApprovalStatus(),
                published ? null : p.getRejectionReason(), p.getUpdatedAt(), photos, specs, skus);
    }

    static ResponseStatusException missing() {
        return new ResponseStatusException(NOT_FOUND, "Không tìm thấy sản phẩm.");
    }

    private static Long brandId(Product p) {
        return p.getBrand() == null ? null : p.getBrand().getId();
    }

    private static int available(ProductVariant v) {
        return v.getStockQuantity() - v.getReservedQuantity();
    }
}
