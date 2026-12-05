package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.RefreshToken;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    Optional<RefreshToken> findByTokenHashAndRevokedAtIsNullAndExpiresAtGreaterThan(String tokenHash, LocalDateTime now);

    List<RefreshToken> findByUser_IdAndRevokedAtIsNull(Long userId);
}
