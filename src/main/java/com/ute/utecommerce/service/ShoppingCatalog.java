package com.ute.utecommerce.service;

import com.ute.utecommerce.entity.ProductVariant;
import com.ute.utecommerce.repository.CatalogSearchRepository;
import com.ute.utecommerce.repository.ProductImageRepository;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class ShoppingCatalog {
    private final CatalogSearchRepository catalog;
    private final TaxonomyService taxonomy;
    private final ProductImageRepository images;

    Map<Long, ProductVariant> visibleSkus(Set<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        var categories = taxonomy.activeCategoryIds(null);
        if (categories.isEmpty()) return Map.of();
        return catalog.visibleSkus(ids, categories).stream()
                .collect(Collectors.toMap(ProductVariant::getId, Function.identity()));
    }

    Map<Long, List<ProductVariant>> options(List<Long> productIds) {
        if (productIds.isEmpty()) return Map.of();
        var categories = taxonomy.activeCategoryIds(null);
        if (categories.isEmpty()) return Map.of();
        return catalog.visibleOptions(productIds, categories).stream()
                .collect(Collectors.groupingBy(v -> v.getProduct().getId()));
    }

    Map<Long, String> photos(List<Long> productIds) {
        var result = new HashMap<Long, String>();
        if (!productIds.isEmpty()) {
            images.findByProduct_IdInOrderByIsPrimaryDescSortOrderAscIdAsc(productIds)
                    .forEach(i -> result.putIfAbsent(i.getProduct().getId(), i.getImageUrl()));
        }
        return result;
    }

    static int stock(ProductVariant variant) {
        return variant.getStockQuantity() - variant.getReservedQuantity();
    }
}
