package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.ShopStatus;
import com.ute.utecommerce.entity.Shop;
import com.ute.utecommerce.repository.ShopRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.FORBIDDEN;

@Service
@RequiredArgsConstructor
public class SellerAccess {
    private final ShopRepository shops;

    public Shop requireShop(Long userId) {
        var shopForActor = org.springframework.transaction.support.TransactionSynchronizationManager
                .isCurrentTransactionReadOnly() ? shops.findByOwner_Id(userId) : shops.lockByOwnerId(userId);
        return shopForActor
                .filter(shop -> shop.getStatus() == ShopStatus.ACTIVE)
                .orElseThrow(() -> new ResponseStatusException(FORBIDDEN, "Tài khoản cần có cửa hàng đang hoạt động."));
    }
}
