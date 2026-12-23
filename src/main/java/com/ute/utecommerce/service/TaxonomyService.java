package com.ute.utecommerce.service;

import com.ute.utecommerce.dto.Taxonomy.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import java.net.URI;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
@Transactional
public class TaxonomyService {
    private static final Sort BY_NAME = Sort.by("name", "id");

    private final CategoryRepository categories;
    private final BrandRepository brands;
    private final AttributeRepository attributes;
    private final AttributeValueRepository values;

    @Transactional(readOnly=true)
    public Options options(boolean admin) {
        Set<Long> visible = admin ? Set.of() : activeCategoryIds(null);
        var categoryList = categories.findAll(BY_NAME).stream()
                .filter(c -> admin || visible.contains(c.getId()))
                .map(this::categoryOption).toList();
        var brandList = brands.findAll(BY_NAME).stream()
                .filter(b -> admin || "ACTIVE".equals(b.getStatus()))
                .map(this::brandOption).toList();
        Map<Long, List<ValueOption>> grouped = new HashMap<>();
        for (AttributeValue value : values.findAll(Sort.by("id"))) {
            grouped.computeIfAbsent(value.getAttribute().getId(), key -> new ArrayList<>())
                    .add(new ValueOption(value.getId(), value.getValue()));
        }
        var attributeList = attributes.findAll(BY_NAME).stream()
                .map(a -> new AttributeOption(a.getId(), a.getName(), a.getCode(),
                        grouped.getOrDefault(a.getId(), List.of()))).toList();
        return new Options(categoryList, brandList, attributeList);
    }

    // Walking from the top also excludes active children of hidden or missing parents.
    @Transactional(readOnly=true)
    public Set<Long> activeCategoryIds(Long rootId) {
        Map<Long, List<Long>> children = new HashMap<>();
        for (var node : categories.activeBranches()) {
            children.computeIfAbsent(node.getParentId(), key -> new ArrayList<>()).add(node.getId());
        }
        Set<Long> visible = descendants(children, children.getOrDefault(null, List.of()));
        if (rootId == null) return visible;
        return visible.contains(rootId) ? descendants(children, List.of(rootId)) : Set.of();
    }

    private Set<Long> descendants(Map<Long, List<Long>> children, List<Long> roots) {
        var queue = new ArrayDeque<>(roots);
        Set<Long> result = new HashSet<>();
        while (!queue.isEmpty()) {
            Long id = queue.remove();
            if (result.add(id)) queue.addAll(children.getOrDefault(id, List.of()));
        }
        return result;
    }

    public CategoryOption saveCategory(Long id, EntryInput input) {
        Category category = id == null ? new Category() : lockCategory(id);
        Category parent = checkedParent(id, input.parentId());
        if (categories.findBySlug(input.slug()).filter(c -> !c.getId().equals(id)).isPresent()) {
            throw new ResponseStatusException(CONFLICT, "Đường dẫn danh mục đã tồn tại.");
        }
        String url = imageUrl(input.imageUrl());
        if (!Objects.equals(category.getImageUrl(), url)) category.setImagePublicId(null);
        category.setParent(parent);
        category.setName(input.name().strip());
        category.setSlug(input.slug());
        category.setDescription(input.description());
        category.setImageUrl(url);
        if (input.status() != null) category.setStatus(input.status());
        return categoryOption(categories.save(category));
    }

    private Category lockCategory(Long id) {
        return categories.findLockedById(id)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Không tìm thấy danh mục."));
    }

    private Category checkedParent(Long id, Long parentId) {
        // Keep the full ancestor chain stable until this move commits.
        Set<Long> visited = new HashSet<>();
        visited.add(id);
        Category parent = null;
        while (parentId != null) {
            if (!visited.add(parentId)) {
                throw new ResponseStatusException(BAD_REQUEST, "Danh mục cha tạo vòng lặp.");
            }
            Category node = lockCategory(parentId);
            if (parent == null) parent = node;
            parentId = node.getParent() == null ? null : node.getParent().getId();
        }
        return parent;
    }

    private CategoryOption categoryOption(Category category) {
        return new CategoryOption(category.getId(), category.getName(), category.getSlug(),
                category.getDescription(), category.getImageUrl(),
                category.getParent() == null ? null : category.getParent().getId(), category.getStatus());
    }

    public void deleteCategory(Long id) {
        Category category = lockCategory(id);
        if (categories.isInUse(id)) {
            throw new ResponseStatusException(CONFLICT, "Danh mục đang được sử dụng. Có thể tạm ẩn danh mục.");
        }
        categories.delete(category);
    }

    public BrandOption saveBrand(Long id, EntryInput input) {
        if (input.parentId() != null) {
            throw new ResponseStatusException(BAD_REQUEST, "Thương hiệu không có danh mục cha.");
        }
        Brand brand = id == null ? new Brand() : brand(id);
        if (brands.findBySlug(input.slug()).filter(b -> !b.getId().equals(id)).isPresent()) {
            throw new ResponseStatusException(CONFLICT, "Đường dẫn thương hiệu đã tồn tại.");
        }
        String url = imageUrl(input.imageUrl());
        if (!Objects.equals(brand.getLogoUrl(), url)) brand.setLogoPublicId(null);
        brand.setName(input.name().strip());
        brand.setSlug(input.slug());
        brand.setDescription(input.description());
        brand.setLogoUrl(url);
        if (input.status() != null) brand.setStatus(input.status());
        return brandOption(brands.save(brand));
    }

    private Brand brand(Long id) {
        return brands.findById(id)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Không tìm thấy thương hiệu."));
    }

    private BrandOption brandOption(Brand brand) {
        return new BrandOption(brand.getId(), brand.getName(), brand.getSlug(),
                brand.getDescription(), brand.getLogoUrl(), brand.getStatus());
    }

    public void deleteBrand(Long id) {
        Brand brand = brand(id);
        if (brands.isInUse(id)) {
            throw new ResponseStatusException(CONFLICT, "Thương hiệu đang được sử dụng. Có thể tạm ẩn thương hiệu.");
        }
        brands.delete(brand);
    }

    static String imageUrl(String input) {
        if (input == null || input.isBlank()) return null;
        try {
            URI uri = URI.create(input.strip());
            if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                    && uri.getUserInfo() == null && uri.getPort() <= 65535) {
                return uri.toString();
            }
        } catch (IllegalArgumentException ignored) {
            // Return the same validation error for malformed and unsupported URLs.
        }
        throw new ResponseStatusException(BAD_REQUEST, "Đường dẫn ảnh phải là URL HTTPS hợp lệ.");
    }

    public AttributeOption createAttribute(AttributeInput input) {
        String code = input.code().toUpperCase(Locale.ROOT);
        if (attributes.existsByCode(code)) {
            throw new ResponseStatusException(CONFLICT, "Mã thuộc tính đã tồn tại.");
        }
        Attribute attribute = new Attribute();
        attribute.setName(input.name().strip());
        attribute.setCode(code);
        attributes.save(attribute);
        return new AttributeOption(attribute.getId(), attribute.getName(), code, List.of());
    }

    public ValueOption createValue(Long id, ValueInput input) {
        Attribute attribute = attributes.findById(id)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Không tìm thấy thuộc tính."));
        String text = input.value().strip();
        if (values.findByAttribute_IdAndValue(id, text).isPresent()) {
            throw new ResponseStatusException(CONFLICT, "Giá trị này đã tồn tại trong thuộc tính.");
        }
        AttributeValue value = new AttributeValue();
        value.setAttribute(attribute);
        value.setValue(text);
        values.save(value);
        return new ValueOption(value.getId(), text);
    }
}
