package com.ute.utecommerce.repository;

import java.time.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Converts DATETIME fields written through Hibernate to the reporting calendar. */
@Component
public class DashboardClock {
    public static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    private final ZoneId stored;

    public DashboardClock(@Value("${spring.jpa.properties.hibernate.jdbc.time_zone:}") String jdbcZone) {
        stored = jdbcZone.isBlank() ? ZoneId.systemDefault() : ZoneId.of(jdbcZone);
    }

    public LocalDateTime midnight(LocalDate day) {
        return day.atStartOfDay(VIETNAM).withZoneSameInstant(stored).toLocalDateTime();
    }

    LocalDateTime local(LocalDateTime timestamp) {
        return timestamp.atZone(stored).withZoneSameInstant(VIETNAM).toLocalDateTime();
    }

    // The configured UTC and Vietnamese time zones have no DST in the supported reporting years.
    String day(String column) {
        var now = Instant.now();
        int shift = VIETNAM.getRules().getOffset(now).getTotalSeconds() - stored.getRules().getOffset(now).getTotalSeconds();
        return "cast(timestampadd(second," + shift + "," + column + ") as date)";
    }
}
