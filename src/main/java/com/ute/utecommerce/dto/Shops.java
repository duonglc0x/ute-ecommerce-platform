package com.ute.utecommerce.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.ute.utecommerce.constant.ShopStatus;
import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
import org.springframework.web.multipart.MultipartFile;

public final class Shops {
    private Shops() {}

    // Files bind only from multipart, never from arbitrary JSON or remote URLs.
    public record Edit(@NotBlank @Size(max=255) String name, @Size(max=5000) String description,
                       @NotBlank @Pattern(regexp="(?:0|[+]84)[1-9][0-9]{8}") String phone,
                       @NotBlank @Size(min=5, max=500) String address, Boolean termsAccepted,
                       @Size(max=150) String bankName, @Pattern(regexp="(?:[0-9]{6,30})?") String accountNumber,
                       @Size(max=255) String accountHolder, Boolean removeLogo, Boolean removeBanner,
                       @JsonIgnore MultipartFile logo, @JsonIgnore MultipartFile banner) {
        public Edit {
            logo = selected(logo);
            banner = selected(banner);
        }

        // Browsers may send a blank part for an unselected file input.
        private static MultipartFile selected(MultipartFile file) {
            return file != null && file.isEmpty() && "".equals(file.getOriginalFilename()) ? null : file;
        }
    }

    public record Decision(@Size(max=2000) String reason) {}

    public record Outcome(Long id, ShopStatus status, String rejectionReason, LocalDateTime updatedAt) {}

    // Private owner view only. Moderators and public pages have separate projections.
    public record Profile(Long id, String name, String slug, String description, String phone, String address,
                          String logoUrl, String bannerUrl, ShopStatus status, String rejectionReason,
                          LocalDateTime createdAt, LocalDateTime updatedAt, long productCount, long reviewCount,
                          double averageRating, String bankName, String accountNumber, String accountHolder) {}
}
