package com.ute.utecommerce.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import static com.ute.utecommerce.service.MediaService.ShopImage.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ShopMediaTests {
    @Test
    void vietnameseSlugHasNoAccentsOrBoundaryDashes() {
        assertThat(ShopService.slug("  Điện Máy Dưỡng Store! ")).isEqualTo("dien-may-duong-store");
        assertThat(ShopService.slug("đồ   chơi -- Đà Nẵng")).isEqualTo("do-choi-da-nang");
        assertThatThrownBy(() -> ShopService.slug("---")).isInstanceOf(ResponseStatusException.class);
    }

    @ParameterizedTest
    @ValueSource(booleans={true, false})
    void removesOnlyTheOldImageOnCommitOrOnlyTheNewImageOnRollback(boolean committed) throws Exception {
        var uploader = mock(Uploader.class);
        when(uploader.upload(any(), anyMap())).thenAnswer(call -> {
            Map<?,?> options = call.getArgument(1);
            var id = (String) options.get("public_id");
            return Map.of("public_id", id, "secure_url", "https://example.test/" + id);
        });
        String old = "utecommerce/shops/logos/10/" + UUID.randomUUID();
        var photo = new MockMultipartFile("logo", Base64.getDecoder().decode(
                "UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA"));
        try (var provider = mockConstruction(Cloudinary.class,
                (instance, context) -> when(instance.uploader()).thenReturn(uploader))) {
            var media = new MediaService("mock", "test", "test");
            TransactionSynchronizationManager.initSynchronization();
            try {
                media.shopImage(11L, LOGO, null, old);
                media.shopImage(10L, BANNER, null, old);
                media.shopImage(10L, LOGO, null, "utecommerce/shops/logos/10/../11/" + UUID.randomUUID());
                assertThat(TransactionSynchronizationManager.getSynchronizations()).isEmpty();
                var saved = media.shopImage(10L, LOGO, photo, old);
                assertThat(saved.publicId()).startsWith("utecommerce/shops/logos/10/");
                assertThat(saved.url()).startsWith("https://").endsWith(saved.publicId());
                verify(uploader, never()).destroy(anyString(), anyMap());
                int status = committed ? TransactionSynchronization.STATUS_COMMITTED : TransactionSynchronization.STATUS_ROLLED_BACK;
                TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.afterCompletion(status));
                verify(uploader).destroy(committed ? old : saved.publicId(), Map.of("resource_type","image","type","upload"));
                verify(uploader, times(1)).destroy(anyString(), anyMap());
            } finally {
                TransactionSynchronizationManager.clearSynchronization();
            }
        }
    }
}
