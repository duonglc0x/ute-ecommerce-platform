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

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "user")
    @org.springframework.data.jpa.repository.Query("""
            select a from AuditLog a left join a.user u
            where (:type is null or a.entityType = :type) and (:id is null or a.entityId = :id)
              and (:actor is null or u.id = :actor) and (:action is null or a.action = :action)
              and (:start is null or a.createdAt >= :start) and (:end is null or a.createdAt < :end)
              and (:q = '' or locate(lower(:q),lower(u.fullName)) > 0
                or locate(lower(:q),lower(a.action)) > 0 or locate(lower(:q),lower(a.entityType)) > 0)
            order by a.createdAt desc, a.id desc
            """)
    Page<AuditLog> search(String type, Long id, Long actor, String action, String q,
                          java.time.LocalDateTime start, java.time.LocalDateTime end, Pageable page);

    java.util.Optional<AuditLog> findFirstByEntityTypeAndEntityIdAndActionInOrderByIdDesc(
            String entityType, Long entityId, java.util.Collection<String> actions);

    Page<AuditLog> findByUser_Id(Long userId, Pageable pageable);

    Page<AuditLog> findByEntityTypeAndEntityId(String entityType, Long entityId, Pageable pageable);
}
