package com.ute.utecommerce.service;

import com.ute.utecommerce.controller.CassoWebhookController;
import com.ute.utecommerce.dto.CassoTransfer;
import com.ute.utecommerce.entity.CassoEvent;
import com.ute.utecommerce.repository.CassoEventRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockHttpServletRequest;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.Map;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class CassoWebhookTests {
    private static final String CODE = "UTE0123456789ABCDEF0123";
    // Created independently in Node using compact, lexicographically sorted JSON.
    private static final String SIGNATURE = "t=1748592200050,v1="
            + "538b517d9ce97d22382cbd3793e0695796dc65a0117e8fa33e08bcb50d64547d"
            + "da52bebad0f06ea973dee74867b96c409722a0cd719886928b0c736eb3ae4cf3";
    private static final String BODY = """
            {"error": 0, "data": {"id":52, "amount":735000,
                "description":"Thanh toán / UTE0123456789ABCDEF0123","accountNumber":"001"}}
            """;

    private final CassoSignatureVerifier verifier = new CassoSignatureVerifier("test-key");
    private final CassoEventRepository events = mock(CassoEventRepository.class);
    private final PaymentService payments = mock(PaymentService.class);
    private final CassoWebhookService service = new CassoWebhookService(events, payments);
    private final CassoWebhookController endpoint = new CassoWebhookController(verifier, service);

    private static MockHttpServletRequest request(String body) {
        var request = new MockHttpServletRequest();
        request.setContent(body.getBytes(UTF_8));
        return request;
    }

    @Test
    void acceptsV2SignatureAndUsesOnlyVerifiedData() throws IOException {
        when(payments.settle(CODE, "52", new BigDecimal("735000"), "001")).thenReturn("SUCCESS");
        assertThat(endpoint.receive(SIGNATURE, request(BODY)).getBody()).containsEntry("success", true);
        var record = ArgumentCaptor.forClass(CassoEvent.class);
        var calls = inOrder(events, payments);
        calls.verify(events).saveAndFlush(record.capture());
        calls.verify(payments).settle(CODE, "52", new BigDecimal("735000"), "001");
        assertThat(record.getValue().getOutcome()).isEqualTo("SUCCESS");
    }

    @Test
    void failsClosedOnMissingKeyInvalidMacDuplicateFieldsOrTrailingPayload() throws IOException {
        assertThat(new CassoSignatureVerifier(" ").verify(SIGNATURE, BODY.getBytes(UTF_8))).isEmpty();
        assertThat(endpoint.receive(null, request(BODY)).getStatusCode().value()).isEqualTo(401);
        assertThat(endpoint.receive(SIGNATURE + ",v1=invalid", request(BODY)).getStatusCode().value()).isEqualTo(401);
        assertThat(endpoint.receive(SIGNATURE, request(BODY.replace("735000", "745000")))
                .getStatusCode().value()).isEqualTo(401);
        assertThat(endpoint.receive(SIGNATURE, request(BODY.replace("\"id\":52", "\"id\":1,\"id\":52")))
                .getStatusCode().value()).isEqualTo(401);
        assertThat(endpoint.receive(SIGNATURE, request(BODY + "{}")).getStatusCode().value()).isEqualTo(401);
        assertThat(endpoint.receive(SIGNATURE, request(" ".repeat(65537))).getStatusCode().value()).isEqualTo(413);
        verifyNoInteractions(events, payments);
    }

    @Test
    void acknowledgesOnlyConfirmedDuplicatesAfterRollback() throws IOException {
        when(events.existsByProviderTransactionId("52")).thenReturn(false, true, true);
        when(events.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate"));
        assertThat(endpoint.receive(SIGNATURE, request(BODY)).getStatusCode().value()).isEqualTo(200);
        assertThat(endpoint.receive(SIGNATURE, request(BODY)).getStatusCode().value()).isEqualTo(200);
        verify(events, times(1)).saveAndFlush(any());
        verifyNoInteractions(payments);
    }

    @Test
    void unrelatedDatabaseFailureRetainsRetrySemantics() {
        when(events.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("write failure"));
        assertThatThrownBy(() -> endpoint.receive(SIGNATURE, request(BODY)))
                .isInstanceOf(DataIntegrityViolationException.class);
        verifyNoInteractions(payments);
    }

    @Test
    void recordsAnomaliesWithoutSettling() {
        service.process(CassoTransfer.from(Map.of("id", 1, "amount", -100, "accountNumber", "123456", "description", CODE)));
        service.process(CassoTransfer.from(Map.of("id", 2, "amount", 100, "accountNumber", "123456", "description", CODE + " " + CODE)));
        service.process(CassoTransfer.from(Map.of("id", 3, "amount", new BigDecimal("1.01"), "accountNumber", "123456", "description", CODE)));
        service.process(CassoTransfer.from(Map.of("id", 4, "amount", 100, "description", CODE)));
        service.process(CassoTransfer.from(Map.of("id", 5, "amount", 100, "transferType", "out", "accountNumber", "123456", "description", CODE)));
        var saved = ArgumentCaptor.forClass(CassoEvent.class);
        verify(events, times(5)).saveAndFlush(saved.capture());
        assertThat(saved.getAllValues()).extracting(CassoEvent::getOutcome)
                .containsExactly("NOT_CREDIT", "INVALID_DESCRIPTION", "INVALID_AMOUNT", "MISSING_ACCOUNT", "NOT_CREDIT");
        assertThat(saved.getAllValues().getFirst().getAccountSuffix()).isEqualTo("3456");
        verifyNoInteractions(payments);
    }
}
