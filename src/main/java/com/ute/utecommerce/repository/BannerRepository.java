package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.Banner;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BannerRepository extends JpaRepository<Banner, Long> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    java.util.Optional<Banner> findLockedById(Long id);

    @org.springframework.data.jpa.repository.Query("""
            from Banner b where b.status='ACTIVE' and (b.startAt is null or b.startAt <= :now)
              and (b.endAt is null or b.endAt > :now) and b.imageUrl like 'https://%'
            order by b.sortOrder, b.id
            """)
    List<Banner> visible(java.time.LocalDateTime now, org.springframework.data.domain.Pageable page);

    List<Banner> findByStatusOrderBySortOrderAscIdAsc(String status);
}
