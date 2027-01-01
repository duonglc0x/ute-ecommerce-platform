package com.ute.utecommerce.dto;

import com.ute.utecommerce.constant.DiscountType;
import com.ute.utecommerce.constant.ShopOrderStatus;
import com.ute.utecommerce.constant.UserStatus;
import com.ute.utecommerce.constant.ShopStatus;
import com.ute.utecommerce.service.AuditLogService.Entry;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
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
                         Instant createdAt, List<String> roles, String avatarUrl) {}
    public record UserCounts(long total, long active, long banned, long registeredThisMonth,
                             long customers, long sellers, long managers, long admins) {}
    public record People(List<Person> items, boolean hasNext, UserCounts counts) {}
    public record OrderCounts(long completed, long cancelled, BigDecimal completedAmount) {}
    public record CustomerOrder(Long id, String code, String parcel, ShopOrderStatus status, BigDecimal total) {}
    public record OwnedShop(Long id, String name, ShopStatus status, long products, long orders,
                            BigDecimal sellerRevenue) {}
    public record UserDetail(Person person, long orders, OrderCounts parcels, List<CustomerOrder> recent,
                             OwnedShop shop, List<Entry> history) {}
    public record Ban(@NotBlank @Size(max=2000) String reason) {}
    public record ConversationRow(Long id, String shop, String customer, LocalDateTime updatedAt) {}
    public record ChatMessage(String sender, boolean mine, String content, String type, LocalDateTime createdAt) {}
}
