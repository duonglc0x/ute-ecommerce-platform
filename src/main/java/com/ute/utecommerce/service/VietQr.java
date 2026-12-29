package com.ute.utecommerce.service;

import java.math.BigDecimal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

@Component
class VietQr {
    @Value("${payment.bank-bin:}") private String bin;
    @Value("${payment.bank-name:}") private String name;
    @Value("${payment.bank-account-no:}") private String number;
    @Value("${payment.bank-account-name:}") private String holder;
    @Value("${payment.casso-checksum-key:}") private String key;
    @Value("${payment.session-minutes:5}") private String duration;

    int minutes() {
        try { return Integer.parseInt(duration); }
        catch (NumberFormatException ignored) { return 0; }
    }

    boolean supports(BigDecimal amount) {
        return bin.matches("[0-9]{6}") && number.matches("[a-zA-Z0-9]{1,19}")
                && !holder.isBlank() && !key.isBlank() && minutes() > 0 && minutes() <= 1440
                && amount.signum() > 0 && amount.stripTrailingZeros().scale() <= 0 && amount.precision() - amount.scale() <= 13;
    }

    String link(String code, BigDecimal amount) {
        return UriComponentsBuilder.fromUriString("https://img.vietqr.io/image/" + bin + "-" + number + "-compact2.svg")
                .queryParam("amount", amount.toBigIntegerExact()).queryParam("addInfo", code)
                .queryParam("accountName", "{holder}").encode().buildAndExpand(holder).toUriString();
    }

    String accountNo() { return number; }
    String accountName() { return holder; }
    String bankName() { return name.isBlank() ? "Ngân hàng BIN " + bin : name; }
}
