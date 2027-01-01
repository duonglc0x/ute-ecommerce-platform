package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.ApprovalStatus;
import com.ute.utecommerce.constant.ProductStatus;
import com.ute.utecommerce.constant.ShopStatus;
import com.ute.utecommerce.dto.Products.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import java.time.LocalDateTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
@Transactional
public class ProductService {
    private final OperationNotifications notifications;
    private final ProductRepository products;
    private final ProductImageRepository photos;
    private final ProductSpecificationRepository specs;
    private final ProductVariantRepository variants;
    private final BrandRepository brands;
    private final CategoryRepository categories;
    private final SellerAccess sellers;
    private final TaxonomyService taxonomy;
    private final VariantService options;
    private final ProductQueryService queries;
    private final AuditLogService audit;

    public Detail save(Long actor, Long id, Edit edit) {
        Shop shop = sellers.requireShop(actor);
        Product product = id == null ? new Product() : locked(id, shop);
        if (id != null) checkRevision(product, edit.updatedAt());
        if (edit.status() == ProductStatus.ARCHIVED) {
            throw new ResponseStatusException(BAD_REQUEST, "Dùng thao tác xóa để lưu trữ sản phẩm.");
        }
        checkClassification(edit.categoryId(), edit.brandId());
        product.setShop(shop);
        product.setCategory(categories.getReferenceById(edit.categoryId()));
        product.setBrand(edit.brandId() == null ? null : brands.getReferenceById(edit.brandId()));
        product.setName(edit.name().strip());
        product.setSlug(edit.slug());
        product.setShortDescription(edit.shortDescription());
        product.setDescription(edit.description());
        product.setStatus(edit.status());
        product.setApprovalStatus(ApprovalStatus.PENDING);
        product.setRejectionReason(null);
        // Change the revision even when only the child rows are edited.
        product.setUpdatedAt(LocalDateTime.now());
        products.saveAndFlush(product);
        savePhotos(product, edit.images() == null ? List.of() : edit.images());
        saveSpecs(product, edit.specifications() == null ? List.of() : edit.specifications());
        options.saveAll(product, edit.variants(), actor);
        products.flush();
        if (product.getStatus() == ProductStatus.ACTIVE) notifications.pending(product);
        return queries.detail(product, false);
    }

    public void delete(Long actor, Long id) {
        Product product = locked(id, sellers.requireShop(actor));
        if (variants.findByProduct_IdOrderByIdAsc(id).stream().anyMatch(v -> v.getReservedQuantity() > 0)) {
            throw new ResponseStatusException(CONFLICT, "Sản phẩm đang có hàng được giữ chỗ.");
        }
        product.setStatus(ProductStatus.ARCHIVED);
        product.setDeletedAt(LocalDateTime.now());
    }

    @PreAuthorize("hasAnyRole('MANAGER','ADMIN') and #actor == authentication.principal")
    public Detail review(Long actor, Long id, Decision decision) {
        Product p = lockForModeration(actor, id, decision.updatedAt());
        if (p.getStatus() != ProductStatus.ACTIVE || p.getApprovalStatus() != ApprovalStatus.PENDING) {
            throw new ResponseStatusException(CONFLICT, "Sản phẩm không ở trạng thái chờ duyệt.");
        }
        boolean reject = decision.approvalStatus() == ApprovalStatus.REJECTED;
        if (!reject && decision.approvalStatus() != ApprovalStatus.APPROVED) {
            throw new ResponseStatusException(BAD_REQUEST, "Hãy duyệt hoặc từ chối sản phẩm.");
        }
        if (!reject) checkPublishable(p);
        p.setRejectionReason(reject ? ManagerReason.require(decision.reason()) : null);
        p.setApprovalStatus(decision.approvalStatus());
        products.flush();
        audit.record(actor, reject ? "PRODUCT_REJECTED" : "PRODUCT_APPROVED", "PRODUCT", id,
                "PENDING", p.getApprovalStatus().name(), p.getRejectionReason());
        return queries.detail(p, false);
    }

    @PreAuthorize("hasAnyRole('MANAGER','ADMIN') and #actor == authentication.principal")
    public Detail setVisibility(Long actor, Long id, LocalDateTime revision, boolean visible, String reason) {
        Product p = lockForModeration(actor, id, revision);
        // Seller edits always reset approval to PENDING. Never restore a seller's paused listing.
        boolean hidden = p.getStatus() == ProductStatus.INACTIVE && p.getRejectionReason() != null;
        if (p.getApprovalStatus() != ApprovalStatus.APPROVED ||
                (visible ? !hidden : p.getStatus() != ProductStatus.ACTIVE)) {
            throw new ResponseStatusException(CONFLICT, "Trạng thái hiện tại không cho phép thao tác này.");
        }
        if (visible) checkPublishable(p);
        p.setRejectionReason(visible ? null : ManagerReason.require(reason));
        p.setStatus(visible ? ProductStatus.ACTIVE : ProductStatus.INACTIVE);
        products.flush();
        audit.record(actor, visible ? "PRODUCT_RESTORED" : "PRODUCT_HIDDEN", "PRODUCT", id,
                visible ? "HIDDEN" : "APPROVED", visible ? "APPROVED" : "HIDDEN", p.getRejectionReason());
        return queries.detail(p, false);
    }

    private Product lockForModeration(Long actor, Long id, LocalDateTime revision) {
        Product p = products.lockForEdit(id).orElseThrow(ProductQueryService::missing);
        if (p.getShop().getOwner().getId().equals(actor)) {
            throw new ResponseStatusException(FORBIDDEN, "Bạn không thể tự duyệt sản phẩm của mình.");
        }
        checkRevision(p, revision);
        return p;
    }

    private void checkPublishable(Product p) {
        if (p.getShop().getStatus() != ShopStatus.ACTIVE) {
            throw new ResponseStatusException(CONFLICT, "Cửa hàng chưa hoạt động hoặc đang tạm ngưng.");
        }
        checkClassification(p.getCategory().getId(), p.getBrand() == null ? null : p.getBrand().getId());
        if (variants.findByProduct_IdAndStatusOrderByIdAsc(p.getId(), "ACTIVE").isEmpty()) {
            throw new ResponseStatusException(CONFLICT, "Sản phẩm cần có ít nhất một biến thể đang hoạt động.");
        }
    }

    private void checkClassification(Long categoryId, Long brandId) {
        if (taxonomy.activeCategoryIds(categoryId).isEmpty()) {
            throw new ResponseStatusException(BAD_REQUEST, "Danh mục không tồn tại hoặc đang bị ẩn.");
        }
        if (brandId != null && brands.findById(brandId).filter(b -> "ACTIVE".equals(b.getStatus())).isEmpty()) {
            throw new ResponseStatusException(BAD_REQUEST, "Thương hiệu không tồn tại hoặc đang bị ẩn.");
        }
    }

    private Product locked(Long id, Shop shop) {
        return products.lockForEdit(id).filter(p -> shop.getId().equals(p.getShop().getId()))
                .orElseThrow(ProductQueryService::missing);
    }

    private static void checkRevision(Product p, LocalDateTime revision) {
        if (!p.getUpdatedAt().equals(revision)) {
            throw new ResponseStatusException(CONFLICT, "Sản phẩm đã thay đổi. Hãy mở lại trước khi lưu.");
        }
    }

    private void savePhotos(Product p, List<Photo> input) {
        var previous = photos.findByProduct_IdOrderBySortOrderAscIdAsc(p.getId());
        Map<String, String> publicIds = new HashMap<>();
        previous.forEach(i -> publicIds.put(i.getImageUrl(), i.getPublicId()));
        photos.deleteAll(previous);
        photos.flush(); // Release the unique primary image before inserting its replacement.
        Set<String> seen = new HashSet<>();
        for (Photo photo : input) {
            String url = TaxonomyService.imageUrl(photo.imageUrl());
            if (!seen.add(url)) throw new ResponseStatusException(BAD_REQUEST, "Đường dẫn ảnh bị lặp.");
            var row = new ProductImage();
            row.setProduct(p);
            row.setImageUrl(url);
            // External HTTPS images do not have a managed Cloudinary asset ID.
            row.setPublicId(publicIds.getOrDefault(url, "external:" + UUID.randomUUID()));
            row.setSortOrder(seen.size() - 1);
            row.setIsPrimary(seen.size() == 1);
            photos.save(row);
        }
    }

    private void saveSpecs(Product p, List<Spec> input) {
        specs.deleteAll(specs.findByProduct_IdOrderBySortOrderAscIdAsc(p.getId()));
        specs.flush();
        Set<String> names = new HashSet<>();
        for (Spec spec : input) {
            if (!names.add(spec.name().strip().toLowerCase(Locale.ROOT))) {
                throw new ResponseStatusException(BAD_REQUEST, "Tên thông số bị lặp.");
            }
            var row = new ProductSpecification();
            row.setProduct(p);
            row.setName(spec.name().strip());
            row.setValue(spec.value().strip());
            row.setSortOrder(names.size() - 1);
            specs.save(row);
        }
    }
}
