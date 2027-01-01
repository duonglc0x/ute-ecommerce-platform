package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.Dashboard;
import com.ute.utecommerce.service.DashboardService;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class DashboardController {
    private final DashboardService dashboards;

    @GetMapping("/api/admin/console/dashboard")
    Dashboard admin(@RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to) {
        return dashboards.admin(from, to);
    }

    @GetMapping("/api/seller/dashboard")
    Dashboard seller(@AuthenticationPrincipal Long actor, @RequestParam(required = false) LocalDate from,
                     @RequestParam(required = false) LocalDate to) {
        return dashboards.seller(actor, from, to);
    }

    @GetMapping("/api/manager/dashboard/statistics")
    Dashboard manager(@RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to) {
        return dashboards.manager(from, to);
    }
}
