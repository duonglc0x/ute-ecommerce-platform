package com.ute.utecommerce.service;

import com.ute.utecommerce.dto.Checkout.*;
import com.ute.utecommerce.dto.CustomerAccount.AddressView;
import com.ute.utecommerce.dto.Shopping.CartItemResponse;
import com.ute.utecommerce.repository.ShopRepository;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import static org.springframework.http.HttpStatus.*;

@Service
@Transactional(readOnly = true)
public class CheckoutService {
    private final CartService carts;
    private final ShopRepository shops;
    private final CustomerAccountService accounts;
    private final ObjectMapper json;
    private final BigDecimal fee;

    public CheckoutService(CartService carts, CustomerAccountService accounts, ShopRepository shops, ObjectMapper json,
                           @Value("${checkout.standard-fee:30000}") BigDecimal fee) {
        this.carts = carts;
        this.shops = shops;
        this.accounts = accounts;
        this.json = json;
        this.fee = fee.setScale(2);
        if (fee.signum() < 0) throw new IllegalArgumentException("Phí vận chuyển không hợp lệ.");
    }

    static void validateSelection(Request request) {
        if (new HashSet<>(request.cartItemIds()).size() != request.cartItemIds().size()) {
            throw new ResponseStatusException(BAD_REQUEST, "Dòng giỏ hàng bị trùng.");
        }
        if (request.paymentMethod() != null && !"COD".equals(request.paymentMethod())) {
            throw new ResponseStatusException(BAD_REQUEST, "Chỉ hỗ trợ thanh toán khi nhận hàng.");
        }
    }

    public Preview preview(Long actor, Request request) {
        validateSelection(request);
        var addresses = accounts.addresses(actor);
        var address = request.addressId() == null
                ? addresses.stream().filter(AddressView::isDefault).findFirst().orElse(null)
                : addresses.stream().filter(a -> a.id().equals(request.addressId())).findFirst()
                        .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Không tìm thấy địa chỉ nhận hàng."));
        var choices = new HashMap<Long, Choice>();
        if (request.shops() != null) {
            for (var choice : request.shops()) {
                if (choices.put(choice.shopId(), choice) != null
                        || choice.shippingMethod() != null && !"STANDARD".equals(choice.shippingMethod())) {
                    throw new ResponseStatusException(BAD_REQUEST, "Cửa hàng bị trùng hoặc cách giao hàng không hợp lệ.");
                }
            }
        }
        var remaining = new HashSet<>(request.cartItemIds());
        var ownShop = shops.findByOwner_Id(actor).map(s -> s.getId()).orElse(null);
        var groups = new ArrayList<Group>();
        BigDecimal subtotal = BigDecimal.ZERO;
        for (var shop : carts.get(actor).shops()) {
            var lines = shop.items().stream().filter(i -> remaining.remove(i.cartItemId())).map(this::item).toList();
            if (lines.isEmpty()) continue;
            if (shop.shopId().equals(ownShop)) {
                throw new ResponseStatusException(CONFLICT, "Bạn không thể mua hàng từ cửa hàng của mình.");
            }
            var choice = choices.remove(shop.shopId());
            var amount = lines.stream().map(Item::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
            groups.add(new Group(shop.shopId(), shop.shopName(), lines, "STANDARD",
                    choice == null || choice.note() == null ? "" : choice.note().strip(),
                    amount, fee, BigDecimal.ZERO, amount.add(fee)));
            subtotal = subtotal.add(amount);
        }
        if (!remaining.isEmpty()) throw missingItems();
        if (!choices.isEmpty()) throw new ResponseStatusException(BAD_REQUEST, "Cửa hàng không thuộc lựa chọn.");
        var shipping = fee.multiply(BigDecimal.valueOf(groups.size()));
        var total = subtotal.add(shipping);
        if (total.compareTo(new BigDecimal("9999999999999.99")) > 0) {
            throw new ResponseStatusException(BAD_REQUEST, "Tổng tiền vượt giới hạn. Vui lòng tách đơn.");
        }
        // Stock is revalidated separately. A sale to another customer need not invalidate a still purchasable quote.
        var prices = groups.stream().flatMap(g -> g.items().stream().map(i ->
                List.of(g.shopId(), i.cartItemId(), i.variantId(), i.quantity(), i.unitPrice().setScale(2)))).toList();
        String quote = address == null ? null : digest(List.of(actor, address, prices, fee, "STANDARD", "COD"));
        return new Preview(address, addresses, groups, subtotal, shipping, BigDecimal.ZERO, total,
                List.of("COD"), address != null, quote);
    }

    private Item item(CartItemResponse row) {
        if (!row.available()) {
            throw new ResponseStatusException(CONFLICT, row.productName() + " · " + row.unavailableReason());
        }
        String name = row.variantName();
        if (name == null || name.isBlank()) name = String.join(" / ", row.attributes());
        if (name.length() > 255) name = row.sku();
        return new Item(row.cartItemId(), row.productId(), row.variantId(), row.productName(),
                name.isBlank() ? row.sku() : name, row.sku(), row.imageUrl(), row.quantity(), row.price(),
                row.lineTotal(), row.availableStock());
    }

    static ResponseStatusException missingItems() {
        return new ResponseStatusException(NOT_FOUND, "Có sản phẩm không còn trong giỏ. Vui lòng chọn lại.");
    }

    String digest(Object value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(value)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
