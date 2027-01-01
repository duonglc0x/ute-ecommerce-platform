package com.ute.utecommerce.service;

import com.ute.utecommerce.repository.DashboardClock;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

record DashboardRange(LocalDate from, LocalDate to) {
    static final ZoneId ZONE = DashboardClock.VIETNAM;

    static DashboardRange of(LocalDate from, LocalDate to) {
        if (to == null) to = LocalDate.now(ZONE);
        if (from == null) from = to.getYear() < 2000 ? to : to.minusDays(29);
        if (from.getYear() < 2000 || to.getYear() > 9998 || from.isAfter(to)
                || ChronoUnit.DAYS.between(from, to) >= 366) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Chọn khoảng thời gian hợp lệ, tối đa 366 ngày.");
        }
        return new DashboardRange(from, to);
    }

    DashboardRange previous() {
        return new DashboardRange(from.minusDays(ChronoUnit.DAYS.between(from, to) + 1), from.minusDays(1));
    }

    // paid_at and collected_at are UTC even when the other DATETIME columns use a local zone.
    Map<String, Object> parameters(Long shop, DashboardClock clock) {
        var values = new HashMap<String, Object>();
        values.put("start", clock.midnight(from));
        values.put("end", clock.midnight(to.plusDays(1)));
        values.put("startUtc", utc(from));
        values.put("endUtc", utc(to.plusDays(1)));
        if (shop != null) values.put("shop", shop);
        return values;
    }

    private static LocalDateTime utc(LocalDate date) {
        return LocalDateTime.ofInstant(date.atStartOfDay(ZONE).toInstant(), ZoneOffset.UTC);
    }
}
