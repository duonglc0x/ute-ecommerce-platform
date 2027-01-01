package com.ute.utecommerce.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public record Dashboard(LocalDate from, LocalDate to, Map<String, Number> current,
                        Map<String, Number> period, Map<String, Number> previous,
                        List<Point> series, Map<String, Long> statuses, Map<String, Long> shipments,
                        List<Ranking> topShops, List<Ranking> topProducts, Map<String, List<Row>> tables) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Point(LocalDate date, long orders, BigDecimal sales, BigDecimal sellerRevenue,
                        Long registrations, Long shops, Long approvals) {}

    public record Ranking(long id, String name, long units, BigDecimal total) {}

    public record Row(long id, String name, String detail, String status, LocalDateTime createdAt) {}
}
