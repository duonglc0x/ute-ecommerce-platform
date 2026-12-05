package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.VerificationToken;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VerificationTokenRepository extends JpaRepository<VerificationToken, Long> {

    Optional<VerificationToken> findFirstByUser_IdAndPurposeAndUsedAtIsNullOrderByCreatedAtDescIdDesc(Long userId, String purpose);
}
