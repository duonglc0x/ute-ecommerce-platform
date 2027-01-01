package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.Notification;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    Page<Notification> findByUser_IdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);

    @Query("""
        select n from Notification n where n.user.id = :actor and (:readFlag is null or n.isRead = :readFlag)
          and (:kind is null or n.type = :kind) order by n.createdAt desc, n.id desc
        """)
    Page<Notification> inbox(Long actor, Boolean readFlag, String kind, Pageable pageable);

    Optional<Notification> findByIdAndUser_Id(Long id, Long userId);

    long countByUser_IdAndIsReadFalse(Long userId);
}
