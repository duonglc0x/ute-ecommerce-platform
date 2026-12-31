package com.ute.utecommerce.service;

import com.ute.utecommerce.dto.Checkout.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
public class OrderService {
    private final UserRepository users;
    private final CartRepository carts;
    private final CartItemRepository cartItems;
    private final ProductVariantRepository variants;
    private final OrderRepository orders;
    private final ShopOrderRepository shopOrders;
    private final OrderItemRepository lines;
    private final OrderStatusHistoryRepository history;
    private final PaymentService payments;
    private final VoucherService vouchers;
    private final CommissionConfigRepository commissions;
    private final InventoryService inventory;
    private final CheckoutService checkout;
    private final ShopRepository shops;

    // Match CartService and address writes: lock the buyer first. READ_COMMITTED prevents a
    // pre-lock snapshot of the catalog being used after waiting for a concurrent stock change.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result createOrder(Long actor, Request request, String key) {
        var buyer = users.findLockedById(actor).orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED));
        String hash = checkout.digest(request);
        var previous = orders.findByUser_IdAndRequestKey(actor, key);
        if (previous.isPresent()) {
            var saved = previous.get();
            if (!hash.equals(saved.getRequestHash())) {
                throw new ResponseStatusException(CONFLICT, "Mã yêu cầu đã được dùng cho nội dung khác.");
            }
            return result(saved, true);
        }
        CheckoutService.validateSelection(request);
        if (request.addressId() == null || request.paymentMethod() == null || request.quote() == null) {
            throw new ResponseStatusException(BAD_REQUEST, "Vui lòng chọn địa chỉ, COD và xác nhận báo giá.");
        }
        var cart = carts.findLockedByUser_Id(actor).orElseThrow(CheckoutService::missingItems);
        var ids = request.cartItemIds();
        // Read only scalar IDs until the ordered FOR UPDATE has loaded current variant versions.
        var skuIds = cartItems.selectedVariantIds(cart.getId(), ids);
        if (skuIds.size() != ids.size()) throw CheckoutService.missingItems();
        // Lock shops before SKUs so suspension cannot commit between repricing and placing this order.
        if (shops.lockForCheckout(skuIds).stream()
                .anyMatch(s -> s.getStatus() != com.ute.utecommerce.constant.ShopStatus.ACTIVE)) {
            throw new ResponseStatusException(CONFLICT, "Cửa hàng đã ngừng hoạt động.");
        }
        var locked = variants.lockForCheckout(skuIds).stream()
                .collect(Collectors.toMap(ProductVariant::getId, v -> v));
        if (locked.size() != skuIds.size()) throw CheckoutService.missingItems();
        var calculation = checkout.calculate(actor, request, true);
        var preview = calculation.preview();
        if (!request.quote().equals(preview.quote())) {
            throw new ResponseStatusException(CONFLICT, "Giá, mã giảm, phương thức thanh toán, số lượng hoặc địa chỉ đã thay đổi. Vui lòng xem lại và xác nhận.");
        }

        var rates = commissions.active(preview.shops().stream().map(Group::shopId).toList(), TokenService.now());
        var order = saveOrder(buyer, preview, key, hash, request.paymentMethod());
        var parcels = new ArrayList<ShopOrder>();
        for (var group : preview.shops()) {
            var shop = locked.get(group.items().getFirst().variantId()).getProduct().getShop();
            var parcel = new ShopOrder();
            parcel.setOrder(order);
            parcel.setShop(shop);
            parcel.setShopOrderCode(code("SHP"));
            parcel.setNote(group.note());
            parcel.setSubtotal(group.subtotal());
            parcel.setShippingFee(group.shippingFee());
            parcel.setShopDiscount(group.shopDiscount());
            parcel.setPlatformDiscount(group.platformDiscount());
            parcel.setTotalAmount(group.totalAmount());
            parcel.setSellerRevenue(group.subtotal().subtract(group.shopDiscount()));
            parcels.add(shopOrders.save(parcel));
            BigDecimal commission = BigDecimal.ZERO;
            for (var item : group.items()) {
                var sku = locked.get(item.variantId());
                var rate = rateFor(rates, group.shopId(), sku.getProduct().getCategory().getId());
                var line = saveItem(parcel, sku, item, rate,
                        calculation.lineDiscounts().getOrDefault(item.cartItemId(), BigDecimal.ZERO));
                inventory.sale(line, actor);
                commission = commission.add(line.getCommissionAmount());
            }
            parcel.setCommissionAmount(commission);
            parcel.setSellerRevenue(group.subtotal().subtract(group.shopDiscount()).subtract(commission));
            var event = new OrderStatusHistory();
            event.setShopOrder(parcel);
            event.setChangedBy(buyer);
            event.setNewStatus(parcel.getStatus().name());
            event.setNote("Khách hàng đặt hàng thành công");
            history.save(event);
        }
        vouchers.recordUsages(order, parcels, preview.appliedVouchers());
        payments.open(order);
        if (cartItems.deleteSelected(cart.getId(), ids) != ids.size()) throw CheckoutService.missingItems();
        cart.setUpdatedAt(TokenService.now());
        return result(order, false);
    }

    private Order saveOrder(User buyer, Preview preview, String key, String hash, String method) {
        var address = preview.address();
        var order = new Order();
        order.setUser(buyer);
        order.setRequestKey(key);
        order.setRequestHash(hash);
        order.setOrderCode(code("UTE"));
        order.setReceiverName(address.receiverName());
        order.setReceiverPhone(address.receiverPhone());
        order.setProvince(address.province());
        order.setDistrict(address.district());
        order.setWard(address.ward());
        order.setAddressDetail(address.addressDetail());
        order.setSubtotal(preview.subtotal());
        order.setShippingFee(preview.shippingFee());
        order.setTotalAmount(preview.totalAmount());
        order.setPaymentMethod(method);
        order.setDiscountAmount(preview.discountAmount());
        return orders.save(order);
    }

    private OrderItem saveItem(ShopOrder parcel, ProductVariant sku, Item item, BigDecimal rate, BigDecimal discount) {
        var line = new OrderItem();
        line.setShopOrder(parcel);
        line.setVariant(sku);
        line.setProductName(item.productName());
        line.setVariantName(item.variantName());
        line.setSku(item.sku());
        line.setImageUrl(item.imageUrl());
        line.setQuantity(item.quantity());
        line.setUnitPrice(item.unitPrice());
        line.setTotalPrice(item.lineTotal());
        line.setCommissionRate(rate);
        line.setCommissionAmount(item.lineTotal().subtract(discount).multiply(rate).movePointLeft(2).setScale(2, RoundingMode.HALF_UP));
        return lines.save(line);
    }

    static BigDecimal rateFor(List<CommissionConfig> rates, Long shop, Long category) {
        return rates.stream().filter(c -> c.getShop() == null || c.getShop().getId().equals(shop))
                .filter(c -> c.getCategory() == null || c.getCategory().getId().equals(category))
                .map(CommissionConfig::getRate).findFirst().orElse(BigDecimal.ZERO);
    }

    private static String code(String prefix) {
        return prefix + "-" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + "-"
                + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT);
    }

    private Result result(Order order, boolean replayed) {
        return new Result(order.getId(), order.getOrderCode(), order.getTotalAmount(), replayed,
                payments.code(order.getId()), order.getPaymentMethod());
    }
}
