package com.ute.utecommerce.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadConstraints;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.core.json.JsonWriteFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import static java.nio.charset.StandardCharsets.UTF_8;

@Component
public class CassoSignatureVerifier {
    private static final Pattern HEADER = Pattern.compile("t=([0-9]{1,19}), *v1=([a-fA-F0-9]{128})");
    // Casso V2 signs timestamp + "." + compact JSON with object keys ordered recursively.
    // Keep this independent of the application's MVC date, locale and naming settings.
    private static final JsonMapper JSON = JsonMapper.builder(JsonFactory.builder()
                    .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(16).build()).build())
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .disable(JsonWriteFeature.ESCAPE_FORWARD_SLASHES)
            .build();

    private final String key;

    public CassoSignatureVerifier(@Value("${payment.casso-checksum-key:}") String key) {
        this.key = key;
    }

    /** Return the very object authenticated by the MAC so it is never reparsed by a different mapper. */
    public Optional<Map<?, ?>> verify(String signature, byte[] body) {
        if (key == null || key.isBlank() || signature == null || body == null) return Optional.empty();
        var header = HEADER.matcher(signature.strip());
        if (!header.matches()) return Optional.empty();
        try {
            if (!(JSON.readValue(body, Object.class) instanceof Map<?, ?> event)) return Optional.empty();
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(key.getBytes(UTF_8), mac.getAlgorithm()));
            mac.update((header.group(1) + ".").getBytes(UTF_8));
            byte[] expected = mac.doFinal(JSON.writeValueAsBytes(event));
            byte[] actual = HexFormat.of().parseHex(header.group(2));
            return MessageDigest.isEqual(expected, actual) ? Optional.of(event) : Optional.empty();
        } catch (JacksonException ex) {
            return Optional.empty();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HMAC-SHA512 unavailable", ex);
        }
    }
}
