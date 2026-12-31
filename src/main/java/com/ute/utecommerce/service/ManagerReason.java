package com.ute.utecommerce.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class ManagerReason {
    private ManagerReason() {}

    static String require(String value) {
        if (value == null || value.isBlank() || value.length() > 2000 || value.contains("<") || value.contains(">")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập lý do bằng văn bản, tối đa 2.000 ký tự.");
        }
        return value.strip();
    }
}
