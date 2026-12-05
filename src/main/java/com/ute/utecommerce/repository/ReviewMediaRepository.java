package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.ReviewMedia;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReviewMediaRepository extends JpaRepository<ReviewMedia, Long> {

    List<ReviewMedia> findByReview_IdOrderBySortOrderAscIdAsc(Long reviewId);
}
