package com.ute.utecommerce.dto;

import com.ute.utecommerce.constant.DiscountType;
import com.ute.utecommerce.constant.ShopOrderStatus;
import com.ute.utecommerce.constant.UserStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class AdminConsole {
    private AdminConsole() {}

    public record Slice<T>(List<T> items, boolean hasNext) {}
    public record Monthly(int month, long orders, BigDecimal total) {}
    public record Ranking(String name, long units, BigDecimal total) {}
    public record Summary(int year, List<Monthly> months, List<Ranking> products, List<Ranking> categories,
                          long accounts, long productsApproved, long pending, long shops) {}

    public record Purchase(Long id, String code, String name, String phone, LocalDateTime createdAt,
                           BigDecimal total, String method, String payment) {}
    public record Fulfillment(String code, String shop, ShopOrderStatus status, String carrier, String tracking) {}
    public record Line(String code, String name, String variant, String sku, String image,
                       BigDecimal price, int quantity, BigDecimal total) {}
    public record Event(String code, String status, String note, LocalDateTime createdAt) {}
    public record OrderDetail(Purchase order, String address, BigDecimal subtotal, BigDecimal shipping,
                              BigDecimal discount, List<Fulfillment> shipments, List<Line> lines, List<Event> history) {}
    public record Discount(String code, String name, String shop, DiscountType type, BigDecimal amount,
                           BigDecimal minimum, BigDecimal maximum, LocalDateTime start, LocalDateTime end,
                           long uses, Integer limit, String status) {}
    public record Feedback(String product, String customer, byte rating, String comment, String reply,
                           LocalDateTime createdAt, String status) {}
    public record Rating(byte rating, long count) {}
    public record Reviews(List<Rating> distribution, Slice<Feedback> results) {}
    public record Person(Long id, String name, String email, String phone, UserStatus status, boolean verified,
                         LocalDateTime createdAt, List<String> roles) {}
    public record ConversationRow(Long id, String shop, String customer, LocalDateTime updatedAt) {}
    public record ChatMessage(String sender, boolean mine, String content, String type, LocalDateTime createdAt) {}
}
