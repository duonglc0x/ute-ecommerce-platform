package com.ute.utecommerce.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
import org.springframework.web.multipart.MultipartFile;

public final class Banners {
    private Banners() {}
    public record Input(@NotBlank @Size(max=255) String title, @Size(max=500) String targetUrl,
                        @NotNull @Min(0) Integer sortOrder, @NotNull Boolean active,
                        LocalDateTime startAt, LocalDateTime endAt, MultipartFile image) {}
    public record Toggle(@NotNull Boolean active) {}
    public record View(long id, String title, String imageUrl, String targetUrl, int sortOrder, boolean active,
                       LocalDateTime startAt, LocalDateTime endAt) {}
}
