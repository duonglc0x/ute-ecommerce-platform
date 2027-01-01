package com.ute.utecommerce.service;

import com.ute.utecommerce.dto.Products.Results;
import com.ute.utecommerce.entity.AuditLog;
import com.ute.utecommerce.repository.AuditLogRepository;
import com.ute.utecommerce.repository.UserRepository;
import java.time.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuditLogService {
    private final AuditLogRepository logs;
    private final UserRepository users;
    private final OperationNotifications notifications;
    private final ApplicationEventPublisher events;

    public record Entry(Long id, Long actorId, String actorName, String action, String entityType,
                        Long entityId, String before, String after, String reason, LocalDateTime createdAt) {}
    public record OperationCommitted(Long auditId, Long actorId, String action, String entityType, Long entityId) {}

    private static final Set<String> OPERATIONS = Set.of(
            "SHOP_REGISTERED", "SHOP_RESUBMITTED", "SHOP_UPDATED", "SHOP_APPROVED",
            "SHOP_REJECTED", "SHOP_SUSPENDED", "SHOP_REACTIVATED", "PRODUCT_APPROVED",
            "PRODUCT_REJECTED", "PRODUCT_HIDDEN", "PRODUCT_RESTORED", "REVIEW_HIDDEN", "REVIEW_RESTORED",
            "SHIPMENT_TRACKING", "SHIPMENT_OUT_FOR_DELIVERY", "SHIPMENT_FAILED", "SHIPMENT_RETRY",
            "SHIPMENT_DELIVERED", "COD_COLLECTED", "CANCELLATION_APPROVED", "CANCELLATION_REJECTED",
            "REFUND_REQUESTED");

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Long actorId, String action, String entityType, Long entityId,
                       String before, String after, String reason) {
        boolean valid = switch (entityType) {
            case "USER" -> Set.of("USER_BANNED", "USER_UNBANNED", "MANAGER_GRANTED", "MANAGER_REVOKED").contains(action);
            case "BANNER" -> Set.of("BANNER_CREATED", "BANNER_UPDATED").contains(action);
            case "COMMISSION" -> Set.of("COMMISSION_CREATED", "COMMISSION_UPDATED", "COMMISSION_EXPIRED").contains(action);
            default -> OPERATIONS.contains(action) && action.startsWith(entityType + "_");
        };
        if (!valid) {
            throw new IllegalArgumentException("Loại thao tác không hợp lệ.");
        }
        var log = new AuditLog();
        log.setUser(users.getReferenceById(actorId));
        log.setAction(action);
        log.setEntityType(entityType);
        log.setEntityId(entityId);
        if (before != null) log.setOldData(Map.of("status", before));
        var data = new HashMap<String,Object>();
        if (after != null) data.put("status", after);
        if (reason != null && !reason.isBlank()) data.put("reason", reason.strip());
        log.setNewData(data);
        logs.save(log);
        var event = new OperationCommitted(log.getId(), actorId, action, entityType, entityId);
        notifications.saveFor(event);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                events.publishEvent(event);
            }
        });
    }

    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public List<Entry> recent() {
        return operations(null, null, 0, 6).items();
    }

    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public List<Entry> shopHistory(Long id) {
        return operations("SHOP", id, 0, 10).items();
    }

    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public Results<Entry> operations(String type, Long id, int page, int size) {
        return query(type, id, page, size, false);
    }

    @PreAuthorize("hasRole('ADMIN')")
    public Results<Entry> all(String type, Long id, int page, int size) {
        return query(type, id, page, size, true);
    }

    private Results<Entry> query(String type, Long id, int page, int size, boolean admin) {
        var rows = logs.history(type, id, admin, OPERATIONS, PageRequest.of(page, size));
        return entries(rows);
    }

    @PreAuthorize("hasRole('ADMIN')")
    public Results<Entry> search(String type, Long id, Long actorId, String action, String q,
                                 LocalDate from, LocalDate to, int page, int size) {
        if ((from != null && to != null && from.isAfter(to)) || LocalDate.MAX.equals(to)) {
            throw new ResponseStatusException(BAD_REQUEST, "Khoảng ngày không hợp lệ.");
        }
        return entries(logs.search(type, id, actorId, action, q.strip(),
                midnight(from), to == null ? null : midnight(to.plusDays(1)),
                PageRequest.of(page, size)));
    }

    private LocalDateTime midnight(LocalDate day) {
        return day == null ? null : day.atStartOfDay(ZoneId.of("Asia/Ho_Chi_Minh"))
                .withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
    }

    @PreAuthorize("hasRole('ADMIN')")
    public Entry detail(Long id) {
        return entry(logs.findById(id).orElseThrow(() -> new ResponseStatusException(
                NOT_FOUND, "Không tìm thấy nhật ký.")));
    }

    private Results<Entry> entries(org.springframework.data.domain.Page<AuditLog> rows) {
        return new Results<>(rows.stream().map(this::entry).toList(), rows.getTotalPages(), rows.getTotalElements());
    }

    private Entry entry(AuditLog row) {
        var actor = row.getUser();
        return new Entry(row.getId(), actor == null ? null : actor.getId(),
                actor == null ? "Hệ thống" : actor.getFullName(), row.getAction(),
                row.getEntityType(), row.getEntityId(), state(row.getOldData()), state(row.getNewData()),
                row.getNewData() == null ? null : Objects.toString(row.getNewData().get("reason"), null),
                row.getCreatedAt());
    }

    private static String state(Map<String,Object> data) {
        if (data == null) return null;
        var status = Objects.toString(data.get("status"), "");
        return data.containsKey("roles") ? status + " " + data.get("roles") : status;
    }
}
