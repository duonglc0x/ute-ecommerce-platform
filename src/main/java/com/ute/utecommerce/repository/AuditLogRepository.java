package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "user")
    @org.springframework.data.jpa.repository.Query("""
            select a from AuditLog a
            where (:type is null or a.entityType = :type) and (:id is null or a.entityId = :id)
              and (:admin = true or (a.entityType in ('SHOP','PRODUCT','REVIEW','COD','SHIPMENT','CANCELLATION','REFUND') and a.action in :actions))
            order by a.createdAt desc, a.id desc
            """)
    Page<AuditLog> history(String type, Long id, boolean admin, java.util.Set<String> actions, Pageable page);

    Page<AuditLog> findByUser_Id(Long userId, Pageable pageable);

    Page<AuditLog> findByEntityTypeAndEntityId(String entityType, Long entityId, Pageable pageable);
}
