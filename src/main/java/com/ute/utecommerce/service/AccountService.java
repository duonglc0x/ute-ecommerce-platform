package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.UserStatus;
import com.ute.utecommerce.dto.Accounts.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static com.ute.utecommerce.service.TokenService.*;
import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
@Transactional(noRollbackFor=AccountService.InvalidCode.class)
public class AccountService {
    static class InvalidCode extends ResponseStatusException {
        InvalidCode() { super(BAD_REQUEST); }
    }

    private final UserRepository users;
    private final RoleRepository roles;
    private final UserRoleRepository grants;
    private final VerificationTokenRepository codes;
    private final AuditLogRepository logs;
    private final PasswordEncoder passwords;
    private final TokenService tokens;
    private final JavaMailSender mail;
    private final SecureRandom random = new SecureRandom();
    @Value("${spring.mail.username}")
    private String sender;

    private String normalize(String email) {
        return email.toLowerCase(Locale.ROOT);
    }

    private String checked(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) throw new ResponseStatusException(BAD_REQUEST);
        return password;
    }

    private User lock(Long id) {
        return users.findLockedById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
    }

    private void grant(User user, Authority authority) {
        Role role = roles.findByName(authority.name()).orElseGet(() -> {
            Role created = new Role();
            created.setName(authority.name());
            return roles.save(created);
        });
        UserRole link = new UserRole();
        link.setUser(user);
        link.setRole(role);
        grants.save(link);
    }

    public void register(Register input) {
        String email = normalize(input.email());
        if (users.existsByEmail(email)) throw new ResponseStatusException(CONFLICT);
        User user = new User();
        user.setFullName(input.fullName().strip());
        user.setEmail(email);
        user.setPasswordHash(passwords.encode(checked(input.password())));
        users.save(user);
        grant(user, Authority.CUSTOMER);
        send(user, "VERIFY_EMAIL");
    }

    private Optional<VerificationToken> latest(User user, String purpose) {
        return codes.findFirstByUser_IdAndPurposeAndUsedAtIsNullOrderByCreatedAtDescIdDesc(user.getId(), purpose);
    }

    public void requestCode(String email, boolean reset) {
        users.findLockedByEmail(normalize(email))
                .filter(u -> reset ? active(u) : u.getStatus() == UserStatus.PENDING)
                .ifPresent(u -> send(u, reset ? "RESET_PASSWORD" : "VERIFY_EMAIL"));
    }

    private void send(User user, String purpose) {
        var old = latest(user, purpose);
        if (old.isPresent() && old.get().getExpiresAt().isAfter(now().plusMinutes(9))) return;
        old.ifPresent(c -> c.setUsedAt(now()));
        String otp = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        VerificationToken code = new VerificationToken();
        code.setUser(user);
        code.setPurpose(purpose);
        code.setTokenHash(passwords.encode(otp));
        code.setExpiresAt(now().plusMinutes(10));
        codes.save(code);
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(sender);
        message.setTo(user.getEmail());
        message.setSubject("UTECommerce - " + (purpose.equals("VERIFY_EMAIL") ? "Xác minh email" : "Đặt lại mật khẩu"));
        message.setText("Mã OTP của bạn là " + otp + ". Mã có hiệu lực 10 phút. Không chia sẻ mã với bất kỳ ai.");
        mail.send(message);
    }

    private User consume(String email, String otp, String purpose) {
        User user = users.findLockedByEmail(normalize(email)).orElseThrow(InvalidCode::new);
        VerificationToken code = latest(user, purpose).orElseThrow(InvalidCode::new);
        if (!code.getExpiresAt().isAfter(now()) || code.getAttempts() >= 5) throw new InvalidCode();
        if (!passwords.matches(otp, code.getTokenHash())) {
            code.setAttempts(code.getAttempts() + 1);
            throw new InvalidCode();
        }
        code.setUsedAt(now());
        return user;
    }

    public void verify(Code input) {
        User user = consume(input.email(), input.otp(), "VERIFY_EMAIL");
        if (user.getStatus() != UserStatus.PENDING) throw new ResponseStatusException(CONFLICT);
        user.setEmailVerified(true);
        user.setStatus(UserStatus.ACTIVE);
    }

    public Tokens login(Login input) {
        User user = users.findLockedByEmail(normalize(input.email())).filter(TokenService::active)
                .orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED));
        checkPassword(user, input.password());
        return tokens.issue(user);
    }

    private void checkPassword(User user, String password) {
        if (!passwords.matches(checked(password), user.getPasswordHash())) throw new ResponseStatusException(UNAUTHORIZED);
    }

    public void reset(Reset input) {
        User user = consume(input.email(), input.otp(), "RESET_PASSWORD");
        if (!active(user)) throw new ResponseStatusException(FORBIDDEN);
        user.setPasswordHash(passwords.encode(checked(input.newPassword())));
        tokens.revokeAll(user.getId());
    }

    public void change(Long id, Change input) {
        User user = lock(id);
        checkPassword(user, input.currentPassword());
        user.setPasswordHash(passwords.encode(checked(input.newPassword())));
        invalidate(user);
    }

    private void invalidate(User user) {
        latest(user, "RESET_PASSWORD").ifPresent(c -> c.setUsedAt(now()));
        tokens.revokeAll(user.getId());
    }

    public void logout(Long id) {
        tokens.revokeAll(lock(id).getId());
    }

    private Account view(User user) {
        var names = grants.findByUser_Id(user.getId()).stream().map(g -> g.getRole().getName()).collect(Collectors.toSet());
        return new Account(user.getId(), user.getEmail(), user.getFullName(), user.getPhone(),
                user.getStatus(), user.getEmailVerified(), names);
    }

    public Account profile(Long id) {
        return view(users.findById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND)));
    }

    public Account update(Long id, Profile input) {
        User user = lock(id);
        user.setFullName(input.fullName().strip());
        user.setPhone(input.phone());
        return view(user);
    }

    public List<Account> list(int page, String email) {
        if (page < 0) throw new ResponseStatusException(BAD_REQUEST);
        if (email != null) return users.findByEmail(normalize(email)).stream().map(this::view).toList();
        return users.findAll(PageRequest.of(page, 20, Sort.by("id"))).stream().map(this::view).toList();
    }

    public Account administer(Long actor, Long id, Set<Authority> requested, UserStatus status) {
        if (actor.equals(id)) throw new ResponseStatusException(FORBIDDEN);
        User user = lock(id);
        if (!user.getEmailVerified() || status == UserStatus.PENDING) throw new ResponseStatusException(CONFLICT);
        AuditLog log = new AuditLog();
        log.setUser(users.getReferenceById(actor));
        log.setEntityType("USER");
        log.setEntityId(id);
        log.setOldData(snapshot(user));
        if (requested != null) {
            log.setAction("CHANGE_ROLES");
            var current = grants.findByUser_Id(id);
            for (var link : current) {
                if (requested.stream().noneMatch(r -> r.name().equals(link.getRole().getName()))) grants.delete(link);
            }
            for (var role : requested) {
                if (current.stream().noneMatch(g -> g.getRole().getName().equals(role.name()))) grant(user, role);
            }
        } else {
            log.setAction("CHANGE_STATUS");
            user.setStatus(status);
        }
        invalidate(user);
        log.setNewData(snapshot(user));
        logs.save(log);
        return view(user);
    }

    private Map<String,Object> snapshot(User user) {
        return Map.of("status", user.getStatus().name(), "roles", view(user).roles());
    }
}
