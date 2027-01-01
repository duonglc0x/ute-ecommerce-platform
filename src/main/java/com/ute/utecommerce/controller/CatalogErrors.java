package com.ute.utecommerce.controller;

import java.util.Map;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice(assignableTypes = {ProductController.class, TaxonomyController.class, InventoryController.class,
        CartController.class, WishlistController.class, CheckoutController.class, CustomerAccountController.class,
        PaymentController.class, VoucherController.class, VoucherManagementController.class,
        ReviewController.class, ChatController.class, AuditLogController.class,
        BannerController.class, AdminConsoleController.class, CommissionController.class, DashboardController.class, NotificationController.class,
        ShopController.class, ManagerOperationsController.class, OrderWorkflowController.class})
public class CatalogErrors {
    // Multipart limits may be reached before MVC resolves a controller.
    @RestControllerAdvice
    static class UploadErrors {
        @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
        ResponseEntity<?> tooLarge() {
            return ResponseEntity.status(413).body(Map.of("message", "Tệp tải lên vượt quá giới hạn cho phép."));
        }
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> rejected(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message",
                error.getReason() == null ? "Không thể thực hiện yêu cầu." : error.getReason()));
    }

    @ExceptionHandler({DataIntegrityViolationException.class, ConcurrencyFailureException.class})
    ResponseEntity<?> conflict() {
        return ResponseEntity.status(409).body(Map.of("message",
                "Dữ liệu xung đột. Kiểm tra mã SKU, đường dẫn hoặc tải lại dữ liệu mới nhất."));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HandlerMethodValidationException.class,
            HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            org.springframework.web.bind.MissingRequestHeaderException.class,
            org.springframework.web.multipart.support.MissingServletRequestPartException.class})
    ResponseEntity<?> invalid() {
        return ResponseEntity.badRequest().body(Map.of("message", "Vui lòng kiểm tra định dạng và giá trị đã nhập."));
    }
}
