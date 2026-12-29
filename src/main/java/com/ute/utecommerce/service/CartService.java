package com.ute.utecommerce.service;

import com.ute.utecommerce.dto.Shopping.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static com.ute.utecommerce.service.ShoppingCatalog.stock;
import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
@Transactional
public class CartService {
    private final UserRepository users;
    private final CartRepository carts;
    private final CartItemRepository items;
    private final VariantAttributeValueRepository links;
    private final ShoppingCatalog catalog;

    @Transactional(readOnly = true)
    public CartResponse get(Long actor) {
        return response(carts.findByUser_Id(actor).orElse(null), List.of());
    }

    // Lock an existing row before the first cart lookup, even on concurrent first adds.
    private User lock(Long actor) {
        return users.findLockedById(actor).orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED));
    }

    private Cart create(User owner) {
        var cart = new Cart();
        cart.setUser(owner);
        return carts.save(cart);
    }

    public CartResponse add(Long actor, AddCartItemRequest input) {
        var owner = lock(actor);
        var sku = catalog.visibleSkus(Set.of(input.variantId())).get(input.variantId());
        if (sku == null) throw ProductQueryService.missing();
        var cart = carts.findByUser_Id(actor).orElseGet(() -> create(owner));
        var line = items.findByCart_IdAndVariant_Id(cart.getId(), sku.getId()).orElse(null);
        long quantity = input.quantity().longValueExact() + (line == null ? 0 : line.getQuantity());
        setQuantity(cart, line, sku, quantity);
        return response(cart, List.of());
    }

    public CartResponse update(Long actor, Long itemId, UpdateCartItemRequest input) {
        var line = owned(actor, itemId);
        var id = line.getVariant().getId();
        var sku = catalog.visibleSkus(Set.of(id)).get(id);
        if (sku == null) throw new ResponseStatusException(CONFLICT, "Biến thể đã ngừng bán.");
        setQuantity(line.getCart(), line, sku, input.quantity().longValueExact());
        return response(line.getCart(), List.of());
    }

    private void setQuantity(Cart cart, CartItem line, ProductVariant sku, long quantity) {
        if (quantity < 1) throw new ResponseStatusException(BAD_REQUEST, "Số lượng phải lớn hơn 0.");
        if (quantity > stock(sku)) throw new ResponseStatusException(CONFLICT, "Chỉ còn " + stock(sku) + " sản phẩm.");
        if (line == null) {
            line = new CartItem();
            line.setCart(cart);
            line.setVariant(sku);
            line.setQuantity((int) quantity);
            items.save(line);
        } else {
            line.setQuantity((int) quantity);
        }
        cart.setUpdatedAt(LocalDateTime.now());
    }

    private CartItem owned(Long actor, Long itemId) {
        lock(actor);
        return items.findByIdAndCart_User_Id(itemId, actor)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Không tìm thấy sản phẩm trong giỏ."));
    }

    public CartResponse remove(Long actor, Long itemId) {
        var line = owned(actor, itemId);
        var cart = line.getCart();
        items.delete(line);
        cart.setUpdatedAt(LocalDateTime.now());
        return response(cart, List.of());
    }

    public CartResponse clear(Long actor) {
        lock(actor);
        var cart = carts.findByUser_Id(actor).orElse(null);
        if (cart != null) {
            items.clear(cart.getId());
            cart.setUpdatedAt(LocalDateTime.now());
        }
        return response(cart, List.of());
    }

    public CartResponse merge(Long actor, MergeCartRequest input) {
        var owner = lock(actor);
        var requested = new LinkedHashMap<Long, Integer>();
        input.items().forEach(i -> requested.merge(i.variantId(), i.quantity().intValueExact(), Math::max));
        var skus = catalog.visibleSkus(requested.keySet());
        var cart = carts.findByUser_Id(actor).orElse(null);
        var existing = new HashMap<Long, CartItem>();
        if (cart != null) {
            items.findByCart_IdOrderByIdAsc(cart.getId()).forEach(i -> existing.put(i.getVariant().getId(), i));
        }
        var rejected = new ArrayList<Rejected>();
        for (var entry : requested.entrySet()) {
            Long id = entry.getKey();
            var sku = skus.get(id);
            var line = existing.get(id);
            // A retry after a lost response must never increment an already merged quantity.
            int current = line == null ? 0 : line.getQuantity();
            int target = Math.max(current, entry.getValue());
            String reason = unavailable(sku, target);
            if (reason != null) {
                rejected.add(new Rejected(id, reason));
            } else if (target > current) {
                if (cart == null) cart = create(owner);
                setQuantity(cart, line, sku, target);
            }
        }
        return response(cart, rejected);
    }

    static String unavailable(ProductVariant sku, int quantity) {
        if (sku == null) return "Biến thể không còn được bán.";
        int available = stock(sku);
        if (available == 0) return "Hết hàng.";
        return quantity > available ? "Chỉ còn " + available + " sản phẩm." : null;
    }

    private CartResponse response(Cart cart, List<Rejected> rejected) {
        if (cart == null) return new CartResponse(null, 0, BigDecimal.ZERO, List.of(), rejected);
        var lines = items.findByCart_IdOrderByIdAsc(cart.getId());
        if (lines.isEmpty()) return new CartResponse(cart.getId(), 0, BigDecimal.ZERO, List.of(), rejected);
        var ids = lines.stream().map(i -> i.getVariant().getId()).toList();
        var visible = catalog.visibleSkus(new HashSet<>(ids));
        var photos = catalog.photos(lines.stream().map(i -> i.getVariant().getProduct().getId()).distinct().toList());
        var attributes = links.findByVariant_IdInOrderByAttributeIdAsc(ids).stream()
                .collect(Collectors.groupingBy(l -> l.getVariant().getId(),
                        Collectors.mapping(l -> l.getAttribute().getName() + " " + l.getAttributeValue().getValue(),
                                Collectors.toList())));
        var groups = new LinkedHashMap<Long, CartShopResponse>();
        BigDecimal subtotal = BigDecimal.ZERO;
        long total = 0;
        for (var line : lines) {
            var sku = line.getVariant();
            var product = sku.getProduct();
            var shop = product.getShop();
            int quantity = line.getQuantity();
            var reason = unavailable(visible.get(sku.getId()), quantity);
            var amount = sku.getPrice().multiply(BigDecimal.valueOf(quantity));
            if (reason == null) subtotal = subtotal.add(amount);
            total += quantity;
            var group = groups.computeIfAbsent(shop.getId(), id -> new CartShopResponse(id, shop.getName(), new ArrayList<>()));
            group.items().add(new CartItemResponse(line.getId(), product.getId(), sku.getId(), product.getName(),
                    sku.getSku(), sku.getName(), attributes.getOrDefault(sku.getId(), List.of()),
                    sku.getImageUrl() != null ? sku.getImageUrl() : photos.get(product.getId()),
                    sku.getPrice(), sku.getOriginalPrice(), quantity, stock(sku), amount, reason == null, reason));
        }
        return new CartResponse(cart.getId(), total, subtotal, List.copyOf(groups.values()), rejected);
    }
}
