package com.ute.utecommerce.dto;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Casso Webhook V2 contains exactly one bank transaction. */
public record CassoTransfer(String providerId, String bankReference, String accountNo,
                            BigDecimal amount, String paymentCode, boolean incoming) {
    private static final Pattern CODE = Pattern.compile("UTE[A-F0-9]{20}", Pattern.CASE_INSENSITIVE);
    private static final Pattern ID = Pattern.compile("0|[1-9][0-9]{0,63}");

    public static CassoTransfer from(Map<?, ?> data) {
        String id = String.valueOf(data.get("id"));
        String reference = text(data.get("reference"));
        if (reference.length() > 255) reference = reference.substring(0, 255);
        BigDecimal amount = data.get("amount") instanceof Number n ? new BigDecimal(n.toString()) : null;
        // Do not round damaged or out-of-range data into a payable amount.
        if (amount != null && (amount.stripTrailingZeros().scale() > 2
                || (long) amount.precision() - amount.scale() > 20)) amount = null;
        boolean incoming = amount != null && amount.signum() > 0
                && isCredit(data.get("transferType")) && isCredit(data.get("direction"));
        return new CassoTransfer(ID.matcher(id).matches() ? id : null, reference,
                text(data.get("accountNumber")), amount, extractCode(text(data.get("description"))), incoming);
    }

    private static boolean isCredit(Object direction) {
        return direction == null || "IN".equalsIgnoreCase(text(direction)) || "CREDIT".equalsIgnoreCase(text(direction));
    }

    private static String text(Object field) {
        return field instanceof String value ? value.strip() : "";
    }

    private static String extractCode(String description) {
        var match = CODE.matcher(description);
        if (!match.find()) return null;
        if (match.end() < description.length() && Character.isLetterOrDigit(description.charAt(match.end()))) {
            return null;
        }
        String code = match.group().toUpperCase(Locale.ROOT);
        return match.find() ? null : code;
    }
}
