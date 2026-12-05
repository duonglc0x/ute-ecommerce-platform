package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.Banner;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BannerRepository extends JpaRepository<Banner, Long> {

    List<Banner> findByStatusOrderBySortOrderAscIdAsc(String status);
}
