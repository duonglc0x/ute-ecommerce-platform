package com.ute.utecommerce.service;

import com.ute.utecommerce.dto.Banners.*;
import com.ute.utecommerce.dto.Products.Results;
import com.ute.utecommerce.entity.Banner;
import com.ute.utecommerce.repository.BannerRepository;
import java.time.*;
import java.util.List;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly=true)
public class BannerService {
    private static final Pattern TARGET = Pattern.compile(
            "/(?:products(?:/[0-9]+)?|shops/[a-z0-9-]+|promotions|about|contact)(?:[?][a-zA-Z0-9_=&%+.-]+)?");
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private final BannerRepository banners;
    private final MediaService media;
    private final AuditLogService audit;

    private LocalDateTime convert(LocalDateTime value, ZoneId from, ZoneId to) {
        return value == null ? null : value.atZone(from).withZoneSameInstant(to).toLocalDateTime();
    }

    private View view(Banner row) {
        String url = row.getTargetUrl();
        return new View(row.getId(), row.getTitle(), row.getImageUrl(),
                url != null && TARGET.matcher(url).matches() ? url : null, row.getSortOrder(),
                "ACTIVE".equals(row.getStatus()), convert(row.getStartAt(), ZoneId.systemDefault(), VN),
                convert(row.getEndAt(), ZoneId.systemDefault(), VN));
    }

    public List<View> visible() {
        return banners.visible(LocalDateTime.now(), PageRequest.of(0,10)).stream().map(this::view).toList();
    }

    @PreAuthorize("hasRole('ADMIN')")
    public Results<View> list(int page) {
        var rows = banners.findAll(PageRequest.of(page, 12, Sort.by("sortOrder", "id")));
        return new Results<>(rows.stream().map(this::view).toList(), rows.getTotalPages(), rows.getTotalElements());
    }

    private Banner lock(Long id) {
        return banners.findLockedById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
    }

    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public View save(Long actor, Long id, Input input) {
        String url = input.targetUrl() == null ? "" : input.targetUrl().strip();
        if (!url.isEmpty() && !TARGET.matcher(url).matches())
            throw new ResponseStatusException(BAD_REQUEST, "Chọn đường dẫn nội bộ hợp lệ, ví dụ /promotions.");
        if (input.startAt() != null && input.endAt() != null && !input.endAt().isAfter(input.startAt()))
            throw new ResponseStatusException(BAD_REQUEST, "Ngày kết thúc phải sau ngày bắt đầu.");
        var row = id == null ? new Banner() : lock(id);
        String before = id == null ? null : row.getStatus();
        if (id == null || input.image() != null && !input.image().isEmpty()) {
            var asset = media.banner(input.image(), row.getImagePublicId());
            row.setImageUrl(asset.url());
            row.setImagePublicId(asset.publicId());
        }
        row.setTitle(input.title().strip());
        row.setTargetUrl(url.isEmpty() ? null : url);
        row.setSortOrder(input.sortOrder());
        row.setStatus(input.active() ? "ACTIVE" : "INACTIVE");
        row.setStartAt(convert(input.startAt(), VN, ZoneId.systemDefault()));
        row.setEndAt(convert(input.endAt(), VN, ZoneId.systemDefault()));
        banners.save(row);
        audit.record(actor, id == null ? "BANNER_CREATED" : "BANNER_UPDATED", "BANNER", row.getId(),
                before, row.getStatus(), null);
        return view(row);
    }

    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public View toggle(Long actor, Long id, boolean active) {
        var row = lock(id);
        var before = row.getStatus();
        row.setStatus(active ? "ACTIVE" : "INACTIVE");
        if (!before.equals(row.getStatus()))
            audit.record(actor, "BANNER_UPDATED", "BANNER", id, before, row.getStatus(), null);
        return view(row);
    }
}
