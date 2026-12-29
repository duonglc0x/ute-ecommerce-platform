package com.ute.utecommerce.service;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.assertThat;

class VietQrTests {
    @Test
    void missingConfigInvalidDurationAndFractionalVndDisableTransfers() {
        var qr = new VietQr();
        ReflectionTestUtils.setField(qr, "bin", "970415");
        ReflectionTestUtils.setField(qr, "number", "000000000000");
        ReflectionTestUtils.setField(qr, "holder", "LOCAL TEST");
        ReflectionTestUtils.setField(qr, "key", "");
        ReflectionTestUtils.setField(qr, "duration", "5");
        assertThat(qr.supports(BigDecimal.TEN)).isFalse();
        ReflectionTestUtils.setField(qr, "key", "local-test");
        assertThat(qr.supports(new BigDecimal("123.00"))).isTrue();
        assertThat(qr.supports(new BigDecimal("123.01"))).isFalse();
        assertThat(qr.supports(new BigDecimal("10000000000000"))).isFalse();
        assertThat(qr.supports(BigDecimal.ZERO)).isFalse();
        ReflectionTestUtils.setField(qr, "duration", "");
        assertThat(qr.supports(BigDecimal.TEN)).isFalse();
    }
}
