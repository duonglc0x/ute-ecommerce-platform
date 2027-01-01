package com.ute.utecommerce.service;

import com.ute.utecommerce.entity.PaymentSession;
import com.ute.utecommerce.repository.PaymentSessionRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import static org.mockito.Mockito.*;

class PaymentExpiryTests {
    @Test
    void sweepContinuesWithTheNextSessionAfterOneFails() {
        var sessions = mock(PaymentSessionRepository.class);
        var payments = mock(PaymentService.class);
        var first = new PaymentSession();
        first.setId(1L);
        first.setSessionCode("FIRST");
        var second = new PaymentSession();
        second.setSessionCode("SECOND");
        var request = PageRequest.of(0, 100, Sort.by("expiresAt", "id"));
        when(sessions.findByStatusAndExpiresAtLessThanEqual(eq("PENDING"), any(LocalDateTime.class), eq(request)))
                .thenReturn(new PageImpl<>(List.of(first, second), request, 2));
        doThrow(new IllegalStateException()).when(payments).expire("FIRST");

        new PaymentExpiry(sessions, payments).sweep();

        var calls = inOrder(payments);
        calls.verify(payments).expire("FIRST");
        calls.verify(payments).expire("SECOND");
    }
}
