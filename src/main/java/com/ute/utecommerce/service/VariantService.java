package com.ute.utecommerce.service;

import com.ute.utecommerce.dto.Products.Sku;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
class VariantService {
    private final ProductVariantRepository variants;
    private final VariantAttributeValueRepository links;
    private final AttributeValueRepository attributes;
    private final InventoryService inventory;

    // The product lock serializes changes to the set of SKUs and combinations.
    void saveAll(Product product, List<Sku> input, Long actor) {
        var existing = variants.findByProduct_IdOrderByIdAsc(product.getId()).stream()
                .collect(Collectors.toMap(ProductVariant::getId, Function.identity()));
        var ids = input.stream().flatMap(s -> values(s).stream()).collect(Collectors.toSet());
        var available = attributes.findAllById(ids).stream()
                .collect(Collectors.toMap(AttributeValue::getId, Function.identity()));
        Set<Set<Long>> combinations = new HashSet<>();
        Set<String> codes = new HashSet<>();
        if (input.stream().allMatch(s -> "INACTIVE".equals(s.status()))) {
            throw invalid("Cần ít nhất một biến thể đang hoạt động.");
        }
        var oldLinks = links.findByVariant_Product_IdOrderByAttributeIdAsc(product.getId());
        links.deleteAll(oldLinks);
        links.flush();
        for (Sku s : input) {
            var v = s.id() == null ? new ProductVariant() : existing.remove(s.id());
            if (v == null) throw invalid("Biến thể không thuộc sản phẩm hoặc bị lặp.");
            if (s.originalPrice() != null && s.originalPrice().compareTo(s.price()) < 0) {
                throw invalid("Giá gốc phải lớn hơn hoặc bằng giá bán.");
            }
            if (s.id() != null && s.initialStock() != null) {
                throw invalid("Chỉ nhập tồn đầu kỳ khi tạo biến thể. Vui lòng điều chỉnh tại Tồn kho.");
            }
            if ("INACTIVE".equals(s.status()) && v.getReservedQuantity() > 0) {
                throw new ResponseStatusException(CONFLICT, "Không thể tắt biến thể đang giữ hàng.");
            }
            String code = s.sku().strip();
            if (!codes.add(code.toUpperCase(Locale.ROOT))) throw invalid("Mã SKU bị lặp.");
            if (!combinations.add(Set.copyOf(values(s)))) throw invalid("Tổ hợp thuộc tính bị trùng.");
            v.setProduct(product);
            v.setSku(code);
            v.setName(s.name());
            v.setPrice(s.price());
            v.setOriginalPrice(s.originalPrice());
            v.setWeightGram(s.weightGram());
            String url = TaxonomyService.imageUrl(s.imageUrl());
            if (!Objects.equals(v.getImageUrl(), url)) v.setImagePublicId(null);
            v.setImageUrl(url);
            v.setStatus(s.status() == null ? "ACTIVE" : s.status());
            if (s.id() == null) {
                variants.save(v);
                inventory.openingStock(v, s.initialStock() == null ? 0 : s.initialStock().intValueExact(), actor);
            }
            var used = new HashSet<Long>();
            for (Long valueId : values(s)) {
                AttributeValue value = available.get(valueId);
                if (value == null) throw invalid("Giá trị thuộc tính không tồn tại.");
                Long attributeId = value.getAttribute().getId();
                if (!used.add(attributeId)) throw invalid("Chỉ chọn một giá trị cho mỗi thuộc tính.");
                var link = new VariantAttributeValue();
                link.setVariant(v);
                link.setAttributeId(attributeId);
                link.setAttribute(value.getAttribute());
                link.setAttributeValue(value);
                links.save(link);
            }
        }
        if (!existing.isEmpty()) throw invalid("Hãy chuyển biến thể cũ sang ngừng bán để giữ lịch sử kho.");
    }

    private static List<Long> values(Sku s) {
        return s.attributeValueIds() == null ? List.of() : s.attributeValueIds();
    }

    private static ResponseStatusException invalid(String reason) {
        return new ResponseStatusException(BAD_REQUEST, reason);
    }
}
