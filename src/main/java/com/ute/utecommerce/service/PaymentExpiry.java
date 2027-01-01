package com.ute.utecommerce.service;

import com.ute.utecommerce.repository.PaymentSessionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@RequiredArgsConstructor
@Slf4j
class PaymentExpiry {
    private final PaymentSessionRepository sessions;
    private final PaymentService payments;

    @Scheduled(fixedDelayString = "${payment.expiry-delay-ms:15000}", initialDelay = 15000)
    public void sweep() {
        var overdue = sessions.findByStatusAndExpiresAtLessThanEqual("PENDING", TokenService.now(),
                PageRequest.of(0, 100, Sort.by("expiresAt", "id")));
        for (var session : overdue.getContent()) {
            try {
                payments.expire(session.getSessionCode());
            } catch (RuntimeException error) {
                log.error("Không thể xử lý phiên {}. Sẽ thử lại. {}", session.getId(), error.getClass().getSimpleName());
            }
        }
    }
}
