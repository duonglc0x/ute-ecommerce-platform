package com.ute.utecommerce.service;

import com.ute.utecommerce.dto.Shopping.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.UserRepository;
import com.ute.utecommerce.repository.WishlistRepository;
import jakarta.persistence.EntityManager;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.UNAUTHORIZED;

@Service
@RequiredArgsConstructor
@Transactional
public class WishlistService {
    private final UserRepository users;
    private final WishlistRepository wishlist;
    private final ShoppingCatalog catalog;
    private final EntityManager em;

    @Transactional(readOnly = true)
    public List<Long> ids(Long actor) {
        return wishlist.productIds(actor);
    }

    @Transactional(readOnly = true)
    public WishlistResponse get(Long actor) {
        return response(actor, List.of());
    }

    private User lock(Long actor) {
        return users.findLockedById(actor).orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED));
    }

    public WishlistResponse add(Long actor, Long productId) {
        var result = merge(actor, List.of(productId));
        if (!result.rejected().isEmpty()) throw ProductQueryService.missing();
        return result;
    }

    public WishlistResponse merge(Long actor, List<Long> productIds) {
        var owner = lock(actor);
        var existing = new HashSet<>(ids(actor));
        var requested = productIds.stream().distinct().toList();
        var options = catalog.options(requested);
        var rejected = new ArrayList<Rejected>();
        // Browser snapshots are newest first. Persist oldest first to retain that order.
        for (Long id : requested.reversed()) {
            if (existing.contains(id)) continue;
            if (!options.containsKey(id)) {
                rejected.add(new Rejected(id, "Sản phẩm không còn hiển thị."));
                continue;
            }
            var entry = new Wishlist();
            entry.setUser(owner);
            entry.setProduct(options.get(id).getFirst().getProduct());
            // These composite keys are known to be new. Avoid a SELECT per key on merge.
            em.persist(entry);
        }
        return response(actor, rejected);
    }

    public WishlistResponse remove(Long actor, Long productId) {
        lock(actor);
        wishlist.findById(new WishlistId(actor, productId)).ifPresent(wishlist::delete);
        return response(actor, List.of());
    }

    private WishlistResponse response(Long actor, List<Rejected> rejected) {
        var rows = wishlist.findByUser_IdOrderByCreatedAtDescIdProductIdDesc(actor);
        var ids = rows.stream().map(w -> w.getId().getProductId()).toList();
        var options = catalog.options(ids);
        var photos = catalog.photos(ids);
        var result = rows.stream().map(row -> {
            var p = row.getProduct();
            var variants = options.getOrDefault(p.getId(), List.of());
            var first = variants.isEmpty() ? null : variants.getFirst();
            return new WishlistItemResponse(p.getId(), p.getName(),
                    photos.getOrDefault(p.getId(), first == null ? null : first.getImageUrl()),
                    p.getBrand() == null ? null : p.getBrand().getName(), p.getShop().getName(),
                    first == null ? null : first.getPrice(), first == null ? null : first.getOriginalPrice(),
                    variants.size(), variants.size() == 1 ? first.getId() : null,
                    variants.stream().mapToLong(ShoppingCatalog::stock).sum(), first != null);
        }).toList();
        return new WishlistResponse(result, rejected);
    }
}
