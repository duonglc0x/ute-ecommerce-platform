package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.ShopStatus;
import com.ute.utecommerce.dto.Shops.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import static com.ute.utecommerce.constant.ShopStatus.*;
import static com.ute.utecommerce.service.MediaService.ShopImage.*;
import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
public class ShopService {
    private final ShopRepository shops;
    private final ShopBankAccountRepository accounts;
    private final UserRepository users;
    private final RoleRepository roles;
    private final UserRoleRepository grants;
    private final AuditLogService audit;
    private final MediaService media;
    private final TransactionTemplate transactions;

    private static final Pattern UNSAFE = Pattern.compile("[<>\\x00]|javascript\\s*:", Pattern.CASE_INSENSITIVE);
    private static final String CUSTOMER = "hasRole('CUSTOMER') and #actor == principal";
    private static final String SELLER = "hasRole('SELLER') and #actor == principal";

    @PreAuthorize(CUSTOMER)
    @Transactional(readOnly=true)
    public Optional<Profile> application(Long actor) {
        return shops.findByOwner_Id(actor).map(this::profile);
    }

    @PreAuthorize(SELLER)
    @Transactional(readOnly=true)
    public Profile sellerProfile(Long actor) {
        return shops.findByOwner_Id(actor).map(this::profile).orElseThrow(ShopService::missing);
    }

    @PreAuthorize(CUSTOMER)
    public Profile register(Long actor, Edit input) {
        requireTerms(input);
        String base = slug(input.name());
        // Owners are serialized on their user row. Two different users may still choose the
        // same slug. Retry only that insert in a fresh transaction, before any uploads.
        for (int attempt = 0; ; attempt++) {
            try {
                return transactions.execute(status -> create(actor, input, base));
            } catch (SlugConflict ex) {
                if (attempt == 2 || !shops.existsBySlug(ex.slug)) throw ex.cause;
            }
        }
    }

    private Profile create(Long actor, Edit input, String base) {
        User owner = activeOwner(actor);
        if (shops.existsByOwner_Id(actor)) {
            throw new ResponseStatusException(CONFLICT, "Tài khoản đã có hồ sơ cửa hàng.");
        }
        var shop = new Shop();
        shop.setOwner(owner);
        shop.setSlug(availableSlug(base));
        shop.setStatus(PENDING);
        fill(shop, input);
        try {
            shops.saveAndFlush(shop);
        } catch (DataIntegrityViolationException ex) {
            throw new SlugConflict(shop.getSlug(), ex);
        }
        return saveProfile(actor, shop, input, "SHOP_REGISTERED", null);
    }

    private static final class SlugConflict extends RuntimeException {
        final String slug;
        final DataIntegrityViolationException cause;

        SlugConflict(String slug, DataIntegrityViolationException cause) {
            super(cause);
            this.slug = slug;
            this.cause = cause;
        }
    }

    @PreAuthorize(CUSTOMER)
    @Transactional
    public Profile editRejected(Long actor, Edit input, boolean resubmit) {
        var shop = shops.lockByOwnerId(actor).orElseThrow(ShopService::missing);
        requireState(shop, REJECTED);
        if (resubmit) {
            requireTerms(input);
            shop.setStatus(PENDING);
            shop.setRejectionReason(null);
        }
        fill(shop, input);
        return saveProfile(actor, shop, input, resubmit ? "SHOP_RESUBMITTED" : "SHOP_UPDATED", REJECTED);
    }

    @PreAuthorize(SELLER)
    @Transactional
    public Profile update(Long actor, Edit input) {
        var shop = shops.lockByOwnerId(actor).orElseThrow(ShopService::missing);
        if (shop.getStatus() != ACTIVE) {
            throw new ResponseStatusException(FORBIDDEN, "Chỉ được cập nhật cửa hàng đang hoạt động.");
        }
        fill(shop, input);
        return saveProfile(actor, shop, input, "SHOP_UPDATED", ACTIVE);
    }

    private static void fill(Shop shop, Edit input) {
        String name = plain(input.name());
        String address = plain(input.address());
        if (name == null || address == null || address.length() < 5) {
            throw new ResponseStatusException(BAD_REQUEST, "Vui lòng nhập tên và địa chỉ cửa hàng đầy đủ.");
        }
        shop.setName(name);
        shop.setAddress(address);
        shop.setDescription(plain(input.description()));
        shop.setPhone(input.phone());
    }

    private Profile saveProfile(Long actor, Shop shop, Edit input, String action, ShopStatus before) {
        updateBank(shop, input);
        if (input.logo() != null || Boolean.TRUE.equals(input.removeLogo())) {
            var logo = media.shopImage(shop.getId(), LOGO, input.logo(), shop.getLogoPublicId());
            shop.setLogoUrl(logo == null ? null : logo.url());
            shop.setLogoPublicId(logo == null ? null : logo.publicId());
        }
        if (input.banner() != null || Boolean.TRUE.equals(input.removeBanner())) {
            var banner = media.shopImage(shop.getId(), BANNER, input.banner(), shop.getBannerPublicId());
            shop.setBannerUrl(banner == null ? null : banner.url());
            shop.setBannerPublicId(banner == null ? null : banner.publicId());
        }
        shops.flush();
        audit.record(actor, action, "SHOP", shop.getId(), before == null ? null : before.name(),
                shop.getStatus().name(), null);
        return profile(shop);
    }

    private void updateBank(Shop shop, Edit input) {
        String bank = plain(input.bankName());
        String number = plain(input.accountNumber());
        String holder = plain(input.accountHolder());
        if (bank == null && number == null && holder == null) return;
        if (bank == null || number == null || holder == null) {
            throw new ResponseStatusException(BAD_REQUEST, "Vui lòng nhập đủ tên ngân hàng, số tài khoản và chủ tài khoản.");
        }
        // Preserve historical bank records referenced by payouts. Only the new default changes.
        var selected = accounts.findByShop_IdAndBankNameAndAccountNumber(shop.getId(), bank, number)
                .orElseGet(ShopBankAccount::new);
        accounts.findByShop_IdAndIsDefaultTrue(shop.getId()).forEach(a -> a.setIsDefault(false));
        selected.setShop(shop);
        selected.setBankName(bank);
        selected.setAccountNumber(number);
        selected.setAccountHolder(holder);
        selected.setIsDefault(true);
        accounts.save(selected);
    }

    private Profile profile(Shop shop) {
        var bank = accounts.findFirstByShop_IdOrderByIsDefaultDescIdAsc(shop.getId()).orElse(null);
        var stats = shops.visibleReviews(shop.getId());
        return new Profile(shop.getId(), shop.getName(), shop.getSlug(), shop.getDescription(), shop.getPhone(),
                shop.getAddress(), shop.getLogoUrl(), shop.getBannerUrl(), shop.getStatus(), shop.getRejectionReason(),
                shop.getCreatedAt(), shop.getUpdatedAt(), shops.productCount(shop.getId()), stats.getTotal(),
                stats.getAverage() == null ? 0 : stats.getAverage(), bank == null ? null : bank.getBankName(),
                bank == null ? null : bank.getAccountNumber(), bank == null ? null : bank.getAccountHolder());
    }

    public enum Operation {
        APPROVE(PENDING, ACTIVE, "SHOP_APPROVED"),
        REJECT(PENDING, REJECTED, "SHOP_REJECTED"),
        SUSPEND(ACTIVE, SUSPENDED, "SHOP_SUSPENDED"),
        REACTIVATE(SUSPENDED, ACTIVE, "SHOP_REACTIVATED");

        private final ShopStatus before;
        private final ShopStatus after;
        private final String action;

        Operation(ShopStatus before, ShopStatus after, String action) {
            this.before = before;
            this.after = after;
            this.action = action;
        }
    }

    @PreAuthorize("hasAnyRole('MANAGER','ADMIN') and #actor == principal")
    @Transactional
    public Outcome decide(Long actor, Long id, Operation operation, Decision decision) {
        var shop = shops.lockById(id).orElseThrow(ShopService::missing);
        if (actor.equals(shop.getOwner().getId())) {
            throw new ResponseStatusException(FORBIDDEN, "Bạn không được xét duyệt cửa hàng của chính mình.");
        }
        requireState(shop, operation.before);
        String reason = null;
        if (operation.after == ACTIVE) {
            var owner = activeOwner(shop.getOwner().getId());
            // Reactivation must not reinstate a role removed separately by an administrator.
            if (operation == Operation.APPROVE) grantSeller(owner);
        } else {
            reason = decision == null ? null : plain(decision.reason());
            if (reason == null) throw new ResponseStatusException(BAD_REQUEST, "Vui lòng nhập lý do.");
        }
        shop.setStatus(operation.after);
        shop.setRejectionReason(reason);
        shops.flush();
        audit.record(actor, operation.action, "SHOP", id, operation.before.name(), operation.after.name(), reason);
        return new Outcome(id, shop.getStatus(), reason, shop.getUpdatedAt());
    }

    private void grantSeller(User owner) {
        if (grants.existsByUser_IdAndRole_Name(owner.getId(), "SELLER")) return;
        var role = roles.findByName("SELLER").orElseThrow(() ->
                new ResponseStatusException(CONFLICT, "Chưa cấu hình quyền người bán."));
        var grant = new UserRole();
        grant.setUser(owner);
        grant.setRole(role);
        grants.save(grant);
    }

    private User activeOwner(Long id) {
        return users.findLockedById(id).filter(TokenService::active).orElseThrow(() ->
                new ResponseStatusException(CONFLICT, "Tài khoản chủ cửa hàng chưa xác minh hoặc không hoạt động."));
    }

    private static void requireTerms(Edit input) {
        if (!Boolean.TRUE.equals(input.termsAccepted())) {
            throw new ResponseStatusException(BAD_REQUEST, "Vui lòng đồng ý với điều khoản bán hàng.");
        }
    }

    private static void requireState(Shop shop, ShopStatus expected) {
        if (shop.getStatus() != expected) {
            throw new ResponseStatusException(CONFLICT, "Trạng thái cửa hàng đã thay đổi. Vui lòng tải lại hồ sơ.");
        }
    }

    private static String plain(String value) {
        if (value == null || value.isBlank()) return null;
        if (UNSAFE.matcher(value).find()) {
            throw new ResponseStatusException(BAD_REQUEST, "Vui lòng nhập văn bản thuần, không chứa mã HTML hoặc JavaScript.");
        }
        return value.strip();
    }

    static String slug(String name) {
        String result = Normalizer.normalize(name.toLowerCase(Locale.ROOT).replace('đ', 'd'), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        if (result.isEmpty()) throw new ResponseStatusException(BAD_REQUEST, "Tên cửa hàng cần có chữ cái hoặc chữ số.");
        return result;
    }

    private String availableSlug(String base) {
        String slug = base;
        for (int suffix = 2; shops.existsBySlug(slug); suffix++) {
            String tail = "-" + suffix;
            slug = base.substring(0, Math.min(base.length(), 255 - tail.length())).replaceFirst("-$", "") + tail;
        }
        return slug;
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(NOT_FOUND, "Không tìm thấy cửa hàng.");
    }
}
