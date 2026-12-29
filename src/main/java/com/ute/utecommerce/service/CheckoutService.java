package com.ute.utecommerce.service;

import com.ute.utecommerce.dto.Checkout.*;
import com.ute.utecommerce.dto.Vouchers;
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
    private final VoucherService vouchers;
    private final VietQr qr;
    private final BigDecimal fee;

    public CheckoutService(CartService carts, CustomerAccountService accounts, ShopRepository shops, ObjectMapper json,
                           VoucherService vouchers, VietQr qr, @Value("${checkout.standard-fee:30000}") BigDecimal fee) {
        this.carts = carts;
        this.shops = shops;
        this.accounts = accounts;
        this.json = json;
        this.vouchers = vouchers;
        this.qr = qr;
        this.fee = fee.setScale(2);
        if (fee.signum() < 0) throw new IllegalArgumentException("Phí vận chuyển không hợp lệ.");
    }

    static void validateSelection(Request request) {
        if (new HashSet<>(request.cartItemIds()).size() != request.cartItemIds().size()) {
            throw new ResponseStatusException(BAD_REQUEST, "Dòng giỏ hàng bị trùng.");
        }
        if (request.paymentMethod() != null && !Set.of("COD","VIETQR").contains(request.paymentMethod())) {
            throw new ResponseStatusException(BAD_REQUEST, "Phương thức thanh toán không hợp lệ.");
        }
    }

    public Preview preview(Long actor, Request request) {
        return calculate(actor, request, false).preview();
    }

    record Calculation(Preview preview, Map<Long, BigDecimal> lineDiscounts) {}

    Calculation calculate(Long actor, Request request, boolean lock) {
        validateSelection(request);
        String method = Objects.requireNonNullElse(request.paymentMethod(), "COD");
        var codes = new TreeMap<Long,String>();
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
            if (choice != null && choice.shopVoucherCode() != null) codes.put(shop.shopId(), choice.shopVoucherCode());
            var amount = lines.stream().map(Item::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
            groups.add(new Group(shop.shopId(), shop.shopName(), lines, "STANDARD",
                    choice == null || choice.note() == null ? "" : choice.note().strip(),
                    amount, fee, BigDecimal.ZERO, amount.add(fee)));
            subtotal = subtotal.add(amount);
        }
        if (!remaining.isEmpty()) throw missingItems();
        if (!choices.isEmpty()) throw new ResponseStatusException(BAD_REQUEST, "Cửa hàng không thuộc lựa chọn.");
        var shipping = fee.multiply(BigDecimal.valueOf(groups.size()));
        var pricing = vouchers.price(actor, groups, request.platformVoucherCode(), codes, lock);
        var priced = groups.stream().map(g -> apply(g, pricing.applied())).toList();
        var shopDiscount = priced.stream().map(Group::shopDiscount).reduce(BigDecimal.ZERO, BigDecimal::add);
        var platformDiscount = priced.stream().map(Group::platformDiscount).reduce(BigDecimal.ZERO, BigDecimal::add);
        var discount = shopDiscount.add(platformDiscount);
        var total = subtotal.add(shipping).subtract(discount);
        var methods = qr.supports(total) ? List.of("COD", "VIETQR") : List.of("COD");
        if (!methods.contains(method)) {
            throw new ResponseStatusException(BAD_REQUEST, "VietQR chưa được cấu hình hoặc số tiền không hợp lệ.");
        }
        if (subtotal.max(total).compareTo(new BigDecimal("9999999999999.99")) > 0) {
            throw new ResponseStatusException(BAD_REQUEST, "Tổng tiền vượt giới hạn. Vui lòng tách đơn.");
        }
        // Stock is revalidated separately. A sale to another customer need not invalidate a still purchasable quote.
        var prices = groups.stream().flatMap(g -> g.items().stream().map(i ->
                List.of(g.shopId(), i.cartItemId(), i.variantId(), i.quantity(), i.unitPrice().setScale(2)))).toList();
        var terms = new ArrayList<Object>(Arrays.asList(actor, address, prices, fee, "STANDARD", method));
        if (!pricing.applied().isEmpty()) {
            terms.add(pricing.applied());
            terms.add(pricing.lineDiscounts());
            terms.add(discount);
        }
        String quote = address == null ? null : digest(terms);
        var view = new Preview(address, addresses, priced, subtotal, shipping, discount, total,
                methods, address != null, quote, methods, pricing.applied(), shopDiscount, platformDiscount);
        return new Calculation(view, pricing.lineDiscounts());
    }

    private Group apply(Group g, List<Vouchers.Applied> applied) {
        BigDecimal shop = BigDecimal.ZERO, platform = BigDecimal.ZERO;
        for (var v : applied) {
            BigDecimal amount = v.allocations().getOrDefault(g.shopId(), BigDecimal.ZERO);
            if (v.shopId() == null) platform = amount;
            else if (v.shopId().equals(g.shopId())) shop = amount;
        }
        var discount = shop.add(platform);
        return new Group(g.shopId(), g.shopName(), g.items(), g.shippingMethod(), g.note(),
                g.subtotal(), g.shippingFee(), discount, g.totalAmount().subtract(discount), shop, platform);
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
