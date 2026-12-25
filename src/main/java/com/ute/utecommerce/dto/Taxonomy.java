package com.ute.utecommerce.dto;

import jakarta.validation.constraints.*;
import java.util.List;

public final class Taxonomy {
    private Taxonomy() {}

    public record EntryInput(@NotBlank @Size(max=255) String name,
                             @NotBlank @Size(max=255) @Pattern(regexp="[a-z0-9]++(?:-[a-z0-9]++)*+") String slug,
                             @Size(max=16000) String description,
                             @Size(max=500) String imageUrl,
                             @Positive Long parentId,
                             @Pattern(regexp="ACTIVE|INACTIVE") String status) {}

    public record AttributeInput(@NotBlank @Size(max=255) String name,
                                 @NotBlank @Pattern(regexp="[A-Za-z0-9_-]{1,100}") String code) {}
    public record ValueInput(@NotBlank @Size(max=255) String value) {}

    public record CategoryOption(Long id, String name, String slug, String description,
                                 String imageUrl, Long parentId, String status) {}
    public record BrandOption(Long id, String name, String slug, String description,
                              String imageUrl, String status) {}
    public record ValueOption(Long id, String value) {}
    public record AttributeOption(Long id, String name, String code, List<ValueOption> values) {}
    public record Options(List<CategoryOption> categories, List<BrandOption> brands,
                          List<AttributeOption> attributes) {}
}
