package com.ute.utecommerce.service;

import com.ute.utecommerce.dto.Commissions.*;
import com.ute.utecommerce.dto.Products.Results;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.RoleRepository;
import jakarta.persistence.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Transactional(readOnly=true)
public class CommissionService {
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int SIZE = 15;
    private final EntityManager em;
    private final AuditLogService audit;
    private final RoleRepository roles;

    private LocalDateTime utc(LocalDateTime value) {
        if (value == null) return null;
        if (value.getYear() < 2000 || value.getYear() > 9998)
            throw new ResponseStatusException(BAD_REQUEST, "Năm áp dụng không hợp lệ.");
        return value.atZone(VN).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime().truncatedTo(ChronoUnit.MICROS);
    }

    private LocalDateTime local(LocalDateTime value) {
        return value == null ? null : value.atOffset(ZoneOffset.UTC).atZoneSameInstant(VN).toLocalDateTime();
    }

    private State state(CommissionConfig row, LocalDateTime now) {
        if (row.getEffectiveFrom().isAfter(now)) return State.UPCOMING;
        return row.getEffectiveTo() != null && !row.getEffectiveTo().isAfter(now) ? State.EXPIRED : State.ACTIVE;
    }

    private View view(CommissionConfig row, LocalDateTime now) {
        var shop = row.getShop();
        var category = row.getCategory();
        return new View(row.getId(), shop == null ? null : shop.getId(), shop == null ? null : shop.getName(),
                category == null ? null : category.getId(), category == null ? null : category.getName(),
                row.getRate(), local(row.getEffectiveFrom()), local(row.getEffectiveTo()), state(row, now));
    }

    public Results<View> list(State filter, int page) {
        var now = TokenService.now();
        String where = switch (filter) {
            case null -> "";
            case UPCOMING -> " where c.effectiveFrom > :now";
            case ACTIVE -> " where c.effectiveFrom <= :now and (c.effectiveTo is null or c.effectiveTo > :now)";
            case EXPIRED -> " where c.effectiveTo <= :now";
        };
        var rows = em.createQuery("from CommissionConfig c left join fetch c.shop left join fetch c.category"
                + where + " order by c.effectiveFrom desc, c.id desc", CommissionConfig.class);
        var count = em.createQuery("select count(c) from CommissionConfig c" + where, Long.class);
        if (filter != null) {
            rows.setParameter("now", now);
            count.setParameter("now", now);
        }
        long total = count.getSingleResult();
        return new Results<>(rows.setFirstResult(page * SIZE).setMaxResults(SIZE).getResultList().stream()
                .map(row -> view(row, now)).toList(), (int) Math.ceilDiv(total, SIZE), total);
    }

    public View get(Long id) {
        return view(require(CommissionConfig.class, id), TokenService.now());
    }

    private <T> T require(Class<T> type, Long id) {
        T row = em.find(type, id);
        if (row == null) throw new ResponseStatusException(NOT_FOUND, "Không tìm thấy " +
                (type == Shop.class ? "cửa hàng." : type == Category.class ? "danh mục." : "cấu hình."));
        return row;
    }

    // Serialize even the first insert into an empty scope using a stable, pre-seeded row.
    private LocalDateTime lockSchedule() {
        roles.findLockedByName("ADMIN").orElseThrow(() -> new ResponseStatusException(FORBIDDEN));
        return TokenService.now().truncatedTo(ChronoUnit.MICROS);
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public View save(Long actor, Long id, Input input) {
        var now = lockSchedule();
        var start = input.effectiveFrom() == null ? now : utc(input.effectiveFrom());
        var end = utc(input.effectiveTo());
        if (start.isBefore(now) || end != null && !end.isAfter(start))
            throw new ResponseStatusException(BAD_REQUEST, "Ngày bắt đầu phải từ hiện tại và trước ngày kết thúc.");
        var shop = input.shopId() == null ? null : require(Shop.class, input.shopId());
        var category = input.categoryId() == null ? null : require(Category.class, input.categoryId());
        var row = new CommissionConfig();
        String before = null;
        if (id != null) {
            var old = require(CommissionConfig.class, id);
            var current = view(old, now);
            if (!Objects.equals(current.shopId(), input.shopId()) || !Objects.equals(current.categoryId(), input.categoryId())
                    || current.state() == State.EXPIRED)
                throw new ResponseStatusException(CONFLICT, "Chỉ thay thế trong cùng phạm vi còn hiệu lực hoặc sắp áp dụng.");
            before = snapshot(old);
            if (current.state() == State.UPCOMING) {
                row = old;
            } else {
                if (old.getEffectiveTo() != null && start.isAfter(old.getEffectiveTo()) || !start.isAfter(old.getEffectiveFrom()))
                    throw new ResponseStatusException(CONFLICT, "Thời điểm thay thế nằm ngoài kỳ hiện hành.");
                old.setEffectiveTo(start);
                audit.record(actor, "COMMISSION_UPDATED", "COMMISSION", id, before, snapshot(old), null);
                before = null;
            }
        }
        long overlaps = em.createQuery("""
                select count(c) from CommissionConfig c
                where ((:shop is null and c.shop is null) or c.shop.id = :shop)
                  and ((:category is null and c.category is null) or c.category.id = :category)
                  and (:id is null or c.id <> :id)
                  and (c.effectiveTo is null or c.effectiveTo > :start)
                  and (:end is null or c.effectiveFrom < :end)
                """, Long.class).setParameter("shop", input.shopId()).setParameter("category", input.categoryId())
                .setParameter("id", id).setParameter("start", start).setParameter("end", end).getSingleResult();
        if (overlaps != 0) throw new ResponseStatusException(CONFLICT, "Đã có cấu hình trùng thời gian trong phạm vi này.");
        row.setShop(shop);
        row.setCategory(category);
        row.setRate(input.rate());
        row.setEffectiveFrom(start);
        row.setEffectiveTo(end);
        if (row.getId() == null) em.persist(row);
        audit.record(actor, before == null ? "COMMISSION_CREATED" : "COMMISSION_UPDATED",
                "COMMISSION", row.getId(), before, snapshot(row), null);
        return view(row, now);
    }

    private String snapshot(CommissionConfig row) {
        return row.getRate().toPlainString() + "% · " + local(row.getEffectiveFrom())
                + " → " + (row.getEffectiveTo() == null ? "Không giới hạn" : local(row.getEffectiveTo()));
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public View expire(Long actor, Long id) {
        var now = lockSchedule();
        var row = require(CommissionConfig.class, id);
        if (state(row, now) != State.ACTIVE || !now.isAfter(row.getEffectiveFrom()))
            throw new ResponseStatusException(CONFLICT, "Cấu hình không trong thời gian áp dụng.");
        String before = snapshot(row);
        row.setEffectiveTo(now);
        audit.record(actor, "COMMISSION_EXPIRED", "COMMISSION", id, before, snapshot(row), null);
        return view(row, now);
    }
}
