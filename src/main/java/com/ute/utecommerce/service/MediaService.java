package com.ute.utecommerce.service;

import com.cloudinary.Cloudinary;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@Slf4j
public class MediaService {
    private static final int MAX_BYTES = 5 * 1024 * 1024;
    private final Cloudinary cloud;

    public record Asset(String url, String publicId) {}

    public MediaService(@Value("${cloudinary.cloud-name:}") String name,
                        @Value("${cloudinary.api-key:}") String key,
                        @Value("${cloudinary.api-secret:}") String secret) {
        cloud = name.isBlank() || key.isBlank() || secret.isBlank() ? null :
                new Cloudinary(Map.of("cloud_name", name, "api_key", key, "api_secret", secret, "secure", true));
    }

    public List<Asset> reviews(List<MultipartFile> files) {
        if (files == null || files.isEmpty()) return List.of();
        if (files.size() > 5) throw new ResponseStatusException(BAD_REQUEST, "Chỉ được gửi tối đa 5 ảnh.");
        var checked = files.stream().map(MediaService::validate).toList();
        return checked.stream().map(bytes -> upload(bytes, "utecommerce/reviews/", "upload")).toList();
    }

    public Asset chat(MultipartFile file) {
        return upload(validate(file), "utecommerce/chat/", "authenticated");
    }

    public enum ShopImage { LOGO, BANNER }

    Asset shopImage(Long shopId, ShopImage kind, MultipartFile file, String previousId) {
        String folder = "utecommerce/shops/" + (kind == ShopImage.LOGO ? "logos/" : "banners/") + shopId + "/";
        return replacePublicImage(file, previousId, folder);
    }

    public Asset banner(MultipartFile file, String previousId) {
        if (file == null) throw new ResponseStatusException(BAD_REQUEST, "Vui lòng chọn ảnh banner.");
        return replacePublicImage(file, previousId, "utecommerce/banners/");
    }

    private Asset replacePublicImage(MultipartFile file, String previousId, String folder) {
        Asset saved = file == null ? null : upload(validate(file), folder, "upload");
        // A legacy/shared URL or an ID outside this namespace is never destroyed.
        if (previousId != null && previousId.startsWith(folder)
                && previousId.substring(folder.length()).matches("[0-9a-f-]{36}")) {
            requireCloud();
            destroyOnCompletion(previousId, "upload", TransactionSynchronization.STATUS_COMMITTED);
        }
        return saved;
    }

    public String chatUrl(String publicId) {
        if (cloud == null || publicId == null || !publicId.startsWith("utecommerce/chat/")) return null;
        return cloud.url().resourceType("image").type("authenticated").secure(true).signed(true).generate(publicId);
    }

    static byte[] validate(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() > MAX_BYTES) {
            throw new ResponseStatusException(BAD_REQUEST, "Chọn ảnh không rỗng, tối đa 5 MB.");
        }
        // Decode the actual stream. Check dimensions before allocating a pixel buffer.
        try {
            byte[] bytes = file.getBytes();
            try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                var readers = ImageIO.getImageReaders(stream);
                if (!readers.hasNext()) throw new IOException();
                var reader = readers.next();
                try {
                    reader.setInput(stream);
                    if (!Set.of("jpeg", "png", "webp").contains(reader.getFormatName().toLowerCase(Locale.ROOT))
                            || (long) reader.getWidth(0) * reader.getHeight(0) > 20_000_000
                            || reader.read(0) == null) throw new IOException();
                    return bytes;
                } finally {
                    reader.dispose();
                }
            }
        } catch (IOException | RuntimeException ex) {
            throw new ResponseStatusException(BAD_REQUEST, "Ảnh phải là JPEG, PNG hoặc WEBP hợp lệ, tối đa 20 megapixel.");
        }
    }

    private void requireCloud() {
        if (cloud == null) throw new ResponseStatusException(SERVICE_UNAVAILABLE,
                "Cần cấu hình tên tài khoản, API Key và API Secret của Cloudinary trên máy chủ. "
                + "Bạn vẫn có thể gửi thông tin mà không thay đổi ảnh.");
    }

    private void destroyOnCompletion(String id, String type, int expectedStatus) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != expectedStatus) return;
                try {
                    cloud.uploader().destroy(id, Map.of("resource_type", "image", "type", type));
                } catch (Exception ignored) {
                    log.warn("Could not remove Cloudinary upload {}", id);
                }
            }
        });
    }

    private Asset upload(byte[] bytes, String folder, String type) {
        requireCloud();
        String id = folder + UUID.randomUUID();
        destroyOnCompletion(id, type, TransactionSynchronization.STATUS_ROLLED_BACK);
        try {
            var result = cloud.uploader().upload(bytes, Map.of("resource_type", "image", "type", type,
                    "public_id", id, "overwrite", false, "allowed_formats", List.of("jpg", "jpeg", "png", "webp")));
            if (id.equals(result.get("public_id")) && result.get("secure_url") instanceof String url
                    && url.startsWith("https://")) return new Asset(url, id);
        } catch (Exception ignored) {
            // Provider errors can include request metadata and credentials.
        }
        throw new ResponseStatusException(BAD_GATEWAY, "Không thể tải ảnh lên Cloudinary. Vui lòng thử lại.");
    }
}
