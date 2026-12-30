package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.ReviewMedia;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ReviewMediaRepository extends JpaRepository<ReviewMedia, Long> {

    List<ReviewMedia> findByReview_IdOrderBySortOrderAscIdAsc(Long reviewId);

    @Query("""
            select m from ReviewMedia m where m.review.id in :ids and m.mediaType = IMAGE
            order by m.review.id, m.sortOrder, m.id
            """)
    List<ReviewMedia> images(List<Long> ids);
}
