package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.Products.Results;
import com.ute.utecommerce.service.AuditLogService;
import com.ute.utecommerce.service.AuditLogService.Entry;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class AuditLogController {
    private final AuditLogService audit;

    @GetMapping("/api/manager/audit-logs")
    Results<Entry> operations(@RequestParam(required=false) @Pattern(regexp="SHOP|PRODUCT|REVIEW|SHIPMENT|COD|CANCELLATION|REFUND") String entityType,
                              @RequestParam(required=false) @Positive Long entityId,
                              @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page,
                              @RequestParam(defaultValue="15") @Min(1) @Max(100) int size) {
        return audit.operations(entityType, entityId, page, size);
    }

    @GetMapping("/api/admin/audit-logs/{id}")
    Entry detail(@PathVariable @Positive Long id) {
        return audit.detail(id);
    }

    @GetMapping("/api/admin/audit-logs")
    Results<Entry> all(@RequestParam(required=false) @Positive Long actorId,
                       @RequestParam(required=false) @Size(max=100) String action,
                       @RequestParam(defaultValue="") @Size(max=100) String q,
                       @RequestParam(required=false) java.time.LocalDate from,
                       @RequestParam(required=false) java.time.LocalDate to,
                       @RequestParam(required=false) @Size(max=100) String entityType,
                       @RequestParam(required=false) @Positive Long entityId,
                       @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page,
                       @RequestParam(defaultValue="15") @Min(1) @Max(100) int size) {
        return audit.search(entityType, entityId, actorId, action, q, from, to, page, size);
    }
}
