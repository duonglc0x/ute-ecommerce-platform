package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.ShopOrderStatus;
import com.ute.utecommerce.repository.ReviewRepository.StarCount;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class ReviewServiceTests {
    private record Counts(int getStars, long getAmount, long getUnanswered) implements StarCount {}

    @Test
    void eligibilityRequiresCompletedParcelAndNoPreviousReview() {
        for (var status : ShopOrderStatus.values()) {
            assertThat(ReviewService.eligibility(status, null).canReview())
                    .isEqualTo(status == ShopOrderStatus.COMPLETED);
            var previous = ReviewService.eligibility(status, 42L);
            assertThat(previous.canReview()).isFalse();
            assertThat(previous.reviewed()).isTrue();
            assertThat(previous.reviewId()).isEqualTo(42);
        }
    }

    @Test
    void weightedStarCountsIncludeEmptyBuckets() {
        var empty = ReviewService.summarize(List.of());
        assertThat(empty.average()).isZero();
        assertThat(empty.stars().values()).hasSize(5).containsOnly(0L);
        var summary = ReviewService.summarize(List.of(new Counts(5, 4, 2), new Counts(4, 1, 0)));
        assertThat(summary.average()).isEqualTo(4.8);
        assertThat(summary.unanswered()).isEqualTo(2);
        assertThat(summary.stars()).containsEntry(4, 1L).containsEntry(5, 4L).containsEntry(1, 0L);
    }

    @Test
    void neverReturnFullAccountNameOrContactData() {
        assertThat(ReviewService.masked("  Đỗ Minh Anh ")).isEqualTo("Đ***");
        assertThat(ReviewService.masked("buyer@example.test")).isEqualTo("b***");
        assertThat(ReviewService.masked("0900000000")).isEqualTo("Khách hàng");
        assertThat(ReviewService.masked(" ")).isEqualTo("Khách hàng");
    }
}
