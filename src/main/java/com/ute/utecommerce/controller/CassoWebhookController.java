package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.CassoTransfer;
import com.ute.utecommerce.service.CassoSignatureVerifier;
import com.ute.utecommerce.service.CassoWebhookService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class CassoWebhookController {
    private static final int MAX_BODY = 64 * 1024;
    private final CassoSignatureVerifier verifier;
    private final CassoWebhookService webhook;

    @PostMapping(value = "/api/payment/casso/webhook", consumes = "application/json")
    public ResponseEntity<Map<String, Boolean>> receive(
            @RequestHeader(value = "X-Casso-Signature", required = false) String signature,
            HttpServletRequest request) throws IOException {
        byte[] body = request.getInputStream().readNBytes(MAX_BODY + 1);
        if (body.length > MAX_BODY) return ResponseEntity.status(413).body(Map.of("success", false));
        var payload = verifier.verify(signature, body).orElse(null);
        if (payload == null) return ResponseEntity.status(401).body(Map.of("success", false));

        var accepted = ResponseEntity.ok(Map.of("success", true));
        if (!"0".equals(String.valueOf(payload.get("error"))) || !(payload.get("data") instanceof Map<?, ?> data)) {
            return ResponseEntity.badRequest().body(Map.of("success", false));
        }
        var transfer = CassoTransfer.from(data);
        if (transfer.providerId() == null) return ResponseEntity.badRequest().body(Map.of("success", false));
        // Casso uses ID 0 for its test probe. Acknowledging delivery never proves payment.
        if ("0".equals(transfer.providerId()) || webhook.recorded(transfer.providerId())) return accepted;
        try {
            webhook.process(transfer);
        } catch (DataIntegrityViolationException ex) {
            // Check after Spring has rolled back the losing transaction. Propagate unrelated errors.
            if (!webhook.recorded(transfer.providerId())) throw ex;
        }
        return accepted;
    }
}
