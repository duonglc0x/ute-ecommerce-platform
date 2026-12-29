package com.ute.utecommerce.service;

import com.ute.utecommerce.dto.CassoTransfer;
import com.ute.utecommerce.entity.CassoEvent;
import com.ute.utecommerce.repository.CassoEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CassoWebhookService {
    private final CassoEventRepository events;
    private final PaymentService payments;

    public boolean recorded(String providerId) {
        return events.existsByProviderTransactionId(providerId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void process(CassoTransfer transfer) {
        var event = new CassoEvent();
        event.setProviderTransactionId(transfer.providerId());
        event.setPaymentCode(transfer.paymentCode());
        event.setBankReference(transfer.bankReference());
        String account = transfer.accountNo();
        event.setAccountSuffix(account.substring(Math.max(0, account.length() - 4)));
        event.setAmount(transfer.amount());
        event.setReceivedAt(TokenService.now());
        event.setOutcome("RECEIVED");
        // The unique provider ID is claimed before touching the order. A rollback frees it for retry.
        events.saveAndFlush(event);
        event.setOutcome(reconcile(transfer));
    }

    private String reconcile(CassoTransfer transfer) {
        if (transfer.amount() == null || transfer.amount().stripTrailingZeros().scale() > 0) return "INVALID_AMOUNT";
        if (!transfer.incoming()) return "NOT_CREDIT";
        if (transfer.accountNo().isEmpty()) return "MISSING_ACCOUNT";
        if (transfer.paymentCode() == null) return "INVALID_DESCRIPTION";
        return payments.settle(transfer.paymentCode(), transfer.providerId(), transfer.amount(), transfer.accountNo());
    }
}
