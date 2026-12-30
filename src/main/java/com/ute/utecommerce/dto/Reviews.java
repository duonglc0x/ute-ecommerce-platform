package com.ute.utecommerce.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.web.multipart.MultipartFile;

public final class Reviews {
    private Reviews() {}

    public record Submission(@NotNull @Positive Long orderItemId,
                             @NotNull @Min(1) @Max(5) Integer rating,
                             @Size(max=2000) String comment,
                             @Size(max=5) List<MultipartFile> images) {}

    public record Reply(@NotBlank @Size(max=2000) String reply) {}

    public record Eligibility(boolean canReview, boolean reviewed, Long reviewId) {}

    public record View(Long id, int rating, String comment, LocalDateTime createdAt,
                       String productName, String variantName, String sku, String avatarUrl,
                       String reviewerName, List<String> images, String sellerReply,
                       LocalDateTime repliedAt, String status) {}

    public record Results(List<View> items, int page, int totalPages, long totalElements) {}

    public record Summary(long total, double average, long unanswered, Map<Integer,Long> stars) {}
}
