package com.ute.utecommerce.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class MediaServiceTests {
    private MockMultipartFile image(String format) throws Exception {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(3, 3, BufferedImage.TYPE_INT_RGB), format, bytes);
        return new MockMultipartFile("image", "not-trusted.bin", "application/octet-stream", bytes.toByteArray());
    }

    @Test
    void checksTheBytesRegardlessOfMimeAndFilename() throws Exception {
        for (String format : List.of("png", "jpeg")) {
            var real = image(format);
            assertThat(MediaService.validate(real)).isEqualTo(real.getBytes());
        }
        byte[] webp = Base64.getDecoder().decode("UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA");
        assertThat(MediaService.validate(new MockMultipartFile("image", webp))).isEqualTo(webp);
        for (var bytes : List.of(new byte[0], new byte[5*1024*1024+1], "MZ".getBytes(),
                Arrays.copyOf(image("png").getBytes(), 25))) {
            var fake = new MockMultipartFile("image", "photo.png", "image/png", bytes);
            assertThatThrownBy(() -> MediaService.validate(fake)).isInstanceOf(ResponseStatusException.class)
                    .hasMessageContaining("400");
        }
    }

    @Test
    void validatesWholeBatchBeforeCloudAndAllowsTextWhenUnconfigured() throws Exception {
        var media = new MediaService("", "", "");
        var png = image("png");
        assertThat(media.reviews(List.of())).isEmpty();
        assertThatThrownBy(() -> media.reviews(List.of(png, new MockMultipartFile("image", new byte[]{1}))))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("400");
        assertThatThrownBy(() -> media.chat(png)).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("503").hasMessageContaining("Cloudinary");
    }

    @Test
    void rollbackCleansOnlyNewUploadsWithTheirOwnDeliveryType() throws Exception {
        var uploader = mock(Uploader.class);
        when(uploader.upload(any(), anyMap())).thenAnswer(call -> {
            Map<?,?> options = call.getArgument(1);
            String id = (String) options.get("public_id");
            return Map.of("public_id", id, "secure_url", "https://example.test/" + id);
        });
        try (var provider = mockConstruction(Cloudinary.class,
                (instance, context) -> when(instance.uploader()).thenReturn(uploader))) {
            var media = new MediaService("mock","test","test");
            TransactionSynchronizationManager.initSynchronization();
            try {
                var review = media.reviews(List.of(image("png"))).getFirst();
                var chat = media.chat(image("jpeg"));
                assertThat(review.publicId()).startsWith("utecommerce/reviews/");
                assertThat(chat.publicId()).startsWith("utecommerce/chat/");
                verify(uploader, never()).destroy(anyString(), anyMap());
                var callbacks = TransactionSynchronizationManager.getSynchronizations();
                callbacks.forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
                verify(uploader).destroy(review.publicId(), Map.of("resource_type","image","type","upload"));
                verify(uploader).destroy(chat.publicId(), Map.of("resource_type","image","type","authenticated"));
                verify(uploader, times(2)).destroy(anyString(), anyMap());
            } finally {
                TransactionSynchronizationManager.clearSynchronization();
            }
        }
    }
}
