package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.MediaType;
import com.ute.utecommerce.constant.ShopOrderStatus;
import com.ute.utecommerce.dto.Reviews.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReviewService {
    private final OperationNotifications notifications;
    private final ReviewRepository reviews;
    private final ReviewMediaRepository photos;
    private final OrderItemRepository items;
    private final MediaService media;
    private final SellerAccess sellers;
    private final CatalogSearchRepository catalog;
    private final TaxonomyService taxonomy;
    private final AuditLogService audit;

    static Eligibility eligibility(ShopOrderStatus status, Long reviewId) {
        return new Eligibility(status == ShopOrderStatus.COMPLETED && reviewId == null, reviewId != null, reviewId);
    }

    public Eligibility eligibility(Long actor, Long itemId) {
        var item = items.findByIdAndShopOrder_Order_User_Id(itemId, actor).orElseThrow(ReviewService::missingItem);
        var reviewId = reviews.findByOrderItem_Id(itemId).map(Review::getId).orElse(null);
        return eligibility(item.getShopOrder().getStatus(), reviewId);
    }

    @Transactional
    public View create(Long actor, Submission input) {
        // Lock the customer's actual line and parcel before checking status and the unique review key.
        var item = items.lockForReview(input.orderItemId(), actor).orElseThrow(ReviewService::missingItem);
        if (item.getShopOrder().getStatus() != ShopOrderStatus.COMPLETED) {
            throw new ResponseStatusException(CONFLICT, "Chỉ có thể đánh giá đơn của cửa hàng đã hoàn thành.");
        }
        if (reviews.existsByOrderItem_Id(item.getId())) {
            throw new ResponseStatusException(CONFLICT, "Bạn đã đánh giá sản phẩm trong đơn này.");
        }
        var row = new Review();
        row.setOrderItem(item);
        row.setUser(item.getShopOrder().getOrder().getUser());
        row.setRating(input.rating().byteValue());
        String comment = input.comment() == null ? "" : input.comment().strip();
        row.setComment(comment.isEmpty() ? null : comment);
        reviews.saveAndFlush(row);

        var images = new ArrayList<String>();
        if (input.images() != null && !input.images().isEmpty()) {
            for (var asset : media.reviews(input.images())) {
                var photo = new ReviewMedia();
                photo.setReview(row);
                photo.setMediaType(MediaType.IMAGE);
                photo.setMediaUrl(asset.url());
                photo.setCloudinaryPublicId(asset.publicId());
                photo.setSortOrder(images.size());
                photos.save(photo);
                images.add(asset.url());
            }
        }
        notifications.review(row, false);
        return view(row, images);
    }

    public View mine(Long actor, Long id) {
        return one(reviews.findByIdAndUser_Id(id, actor).orElseThrow(ReviewService::missingReview));
    }

    public Results mine(Long actor, int page) {
        return results(reviews.findByUser_Id(actor, newest(page)));
    }

    public Results visible(Long productId, byte rating, boolean hasImages, boolean hasComment, int page) {
        requirePublished(productId);
        return results(reviews.visible(productId, rating, hasComment, hasImages, newest(page)));
    }

    public Summary productSummary(Long productId) {
        requirePublished(productId);
        return summarize(reviews.visibleCounts(productId));
    }

    private void requirePublished(Long productId) {
        var categories = taxonomy.activeCategoryIds(null);
        if (categories.isEmpty() || catalog.visibleVariantCount(productId, categories) == 0) {
            throw ProductQueryService.missing();
        }
    }

    public Results shop(Long actor, byte rating, String q, Boolean replied, int page) {
        var shop = sellers.requireShop(actor);
        return results(reviews.forShop(shop.getId(), rating, q.strip(), replied, newest(page)));
    }

    public Summary shopSummary(Long actor) {
        return summarize(reviews.shopCounts(sellers.requireShop(actor).getId()));
    }

    @Transactional
    public View reply(Long actor, Long id, Reply input) {
        Long shopId = sellers.requireShop(actor).getId();
        var row = reviews.lockForReply(id, shopId).orElseThrow(ReviewService::missingReview);
        String text = input.reply().strip();
        if (text.equals(row.getSellerReply())) return one(row);
        row.setSellerReply(text);
        row.setRepliedAt(LocalDateTime.now());
        notifications.review(row, true);
        return one(row);
    }

    @Transactional
    public void setVisibility(Long reviewId, boolean visible, String reason) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof Long actor) ||
                auth.getAuthorities().stream().noneMatch(a -> "ROLE_ADMIN".equals(a.getAuthority())
                        || "ROLE_MANAGER".equals(a.getAuthority()))) {
            throw new ResponseStatusException(FORBIDDEN, "Bạn không có quyền kiểm duyệt đánh giá.");
        }
        var row = reviews.lockById(reviewId).orElseThrow(ReviewService::missingReview);
        if (actor.equals(row.getOrderItem().getShopOrder().getShop().getOwner().getId())
                || actor.equals(row.getUser().getId())) {
            throw new ResponseStatusException(FORBIDDEN, "Bạn không thể tự kiểm duyệt đánh giá liên quan đến mình.");
        }
        String before = row.getStatus();
        if (!(visible ? "HIDDEN" : "VISIBLE").equals(before)) {
            throw new ResponseStatusException(CONFLICT, "Trạng thái đánh giá đã thay đổi.");
        }
        String explanation = visible ? null : ManagerReason.require(reason);
        row.setStatus(visible ? "VISIBLE" : "HIDDEN");
        audit.record(actor, visible ? "REVIEW_RESTORED" : "REVIEW_HIDDEN", "REVIEW", reviewId,
                before, row.getStatus(), explanation);
    }

    private static PageRequest newest(int page) {
        return PageRequest.of(page, 10, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
    }

    Map<Long,List<String>> images(List<Long> ids) {
        return ids.isEmpty() ? Map.of() : photos.images(ids).stream()
                .collect(Collectors.groupingBy(m -> m.getReview().getId(),
                        Collectors.mapping(ReviewMedia::getMediaUrl, Collectors.toList())));
    }

    private Results results(Page<Review> page) {
        var images = images(page.stream().map(Review::getId).toList());
        var views = page.stream().map(r -> view(r, images.getOrDefault(r.getId(), List.of()))).toList();
        return new Results(views, page.getNumber(), page.getTotalPages(), page.getTotalElements());
    }

    private View one(Review row) {
        var images = photos.images(List.of(row.getId())).stream().map(ReviewMedia::getMediaUrl).toList();
        return view(row, images);
    }

    private static View view(Review row, List<String> images) {
        var item = row.getOrderItem();
        var user = row.getUser();
        return new View(row.getId(), row.getRating(), row.getComment(), row.getCreatedAt(),
                item.getProductName(), item.getVariantName(), item.getSku(), user.getAvatarUrl(),
                masked(user.getFullName()), images, row.getSellerReply(), row.getRepliedAt(), row.getStatus());
    }

    static String masked(String name) {
        var trimmed = name.strip();
        if (trimmed.isEmpty() || !Character.isLetter(trimmed.codePointAt(0))) return "Khách hàng";
        return trimmed.substring(0, trimmed.offsetByCodePoints(0, 1)) + "***";
    }

    static Summary summarize(List<ReviewRepository.StarCount> counts) {
        long total = 0, sum = 0, unanswered = 0;
        var stars = new LinkedHashMap<Integer, Long>();
        for (int i = 5; i >= 1; i--) stars.put(i, 0L);
        for (var count : counts) {
            total += count.getAmount();
            sum += count.getStars() * count.getAmount();
            unanswered += count.getUnanswered();
            stars.put(count.getStars(), count.getAmount());
        }
        return new Summary(total, total == 0 ? 0 : (double) sum / total, unanswered, stars);
    }

    private static ResponseStatusException missingItem() {
        return new ResponseStatusException(NOT_FOUND, "Không tìm thấy sản phẩm trong đơn hàng.");
    }

    private static ResponseStatusException missingReview() {
        return new ResponseStatusException(NOT_FOUND, "Không tìm thấy đánh giá.");
    }
}
