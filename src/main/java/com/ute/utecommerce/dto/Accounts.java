package com.ute.utecommerce.dto;

import com.ute.utecommerce.constant.UserStatus;
import jakarta.validation.constraints.*;
import java.util.Set;

public final class Accounts {
    private Accounts() {}

    public enum Authority { CUSTOMER, SELLER, MANAGER, ADMIN }

    public record Register(@NotBlank @Email @Size(max=255) String email,
                           @NotBlank @Size(max=255) String fullName,
                           @NotBlank @Size(min=10,max=72) String password) {}
    public record Login(@NotBlank @Email @Size(max=255) String email,
                        @NotBlank @Size(max=72) String password) {}
    public record EmailRequest(@NotBlank @Email @Size(max=255) String email) {}
    public record Code(@NotBlank @Email @Size(max=255) String email,
                       @NotBlank @Pattern(regexp="[0-9]{6}") String otp) {}
    public record Reset(@NotBlank @Email @Size(max=255) String email,
                        @NotBlank @Pattern(regexp="[0-9]{6}") String otp,
                        @NotBlank @Size(min=10,max=72) String newPassword) {}
    public record Change(@NotBlank @Size(max=72) String currentPassword,
                         @NotBlank @Size(min=10,max=72) String newPassword) {}
    public record Profile(@NotBlank @Size(max=255) String fullName,
                          @Pattern(regexp="[+]?[0-9]{8,19}") String phone) {}
    public record Permissions(@NotEmpty Set<@NotNull Authority> roles) {}
    public record Status(@NotNull UserStatus status) {}
    public record Refresh(@NotBlank @Size(max=80) String refreshToken) {}
    public record Tokens(String accessToken, String refreshToken, long expiresIn, Set<String> roles) {}
    public record Account(Long id, String email, String fullName, String phone,
                          UserStatus status, boolean emailVerified, Set<String> roles) {}
}
