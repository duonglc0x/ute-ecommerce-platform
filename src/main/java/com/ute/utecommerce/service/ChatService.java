package com.ute.utecommerce.service;

import com.ute.utecommerce.dto.Chat.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import static com.ute.utecommerce.constant.ShopStatus.ACTIVE;
import static com.ute.utecommerce.repository.ChatQueries.missing;
import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatService {
    private final ConversationRepository rooms;
    private final ConversationMemberRepository members;
    private final UserRepository users;
    private final UserRoleRepository roles;
    private final ShopRepository shops;
    private final MessageRepository messages;
    private final ChatQueries queries;
    private final ApplicationEventPublisher events;
    private final MediaService media;
    private final SimpUserRegistry online;
    private final ProductQueryService products;

    @Transactional
    public Room start(Long actor, Long shopId) {
        // Lock before the first consistent read so concurrent starts see the committed room in MySQL.
        User customer = users.findLockedById(actor).filter(TokenService::active).orElseThrow(ChatQueries::missing);
        Shop shop = shops.findById(shopId).filter(s -> s.getStatus() == ACTIVE).orElseThrow(ChatQueries::missing);
        User owner = shop.getOwner();
        if (owner.getId().equals(actor) || !TokenService.active(owner)
                || !roles.existsByUser_IdAndRole_Name(owner.getId(), "SELLER")
                || !roles.existsByUser_IdAndRole_Name(actor, "CUSTOMER")) {
            throw new ResponseStatusException(FORBIDDEN, "Không thể bắt đầu trò chuyện với cửa hàng này.");
        }
        var room = rooms.findByShop_IdAndCustomer_Id(shopId, actor).orElseGet(() -> {
            var created = new Conversation();
            created.setCustomer(customer);
            created.setShop(shop);
            return rooms.save(created);
        });
        var existing = members.findByConversation_Id(room.getId());
        for (var user : List.of(customer, owner)) {
            if (existing.stream().noneMatch(m -> m.getId().getUserId().equals(user.getId()))) {
                var member = new ConversationMember();
                member.setUser(user);
                member.setConversation(room);
                member.setJoinedAt(LocalDateTime.now());
                members.save(member);
            }
        }
        return room(actor, room.getId());
    }

    public Room room(Long actor, Long id) {
        return inbox(actor, null, id).stream().findFirst().orElseThrow(ChatQueries::missing);
    }

    public List<Room> inbox(Long actor, Side side, Long id) {
        var rows = queries.inbox(actor, side, id);
        var latest = queries.latest(rows.stream().map(ChatQueries.Inbox::lastId).filter(Objects::nonNull).toList())
                .stream().collect(Collectors.toMap(Message::getId, Function.identity()));
        return rows.stream().map(row -> {
            boolean buying = row.customerId().equals(actor);
            var last = latest.get(row.lastId());
            return new Room(row.id(), row.shopId(), buying ? Side.CUSTOMER : Side.SELLER,
                    buying ? row.shopName() : row.customerName(), buying ? row.logo() : row.avatar(),
                    last == null ? null : view(last), row.unread(), online.getUser(row.peerId().toString()) != null,
                    row.readAt() == null ? null : row.readAt().atZone(ZoneId.systemDefault()).toInstant());
        }).toList();
    }

    public Unread unread(Long actor, Side side) {
        return new Unread(queries.unread(actor, side));
    }

    public History history(Long actor, Long id, Long before, Long after) {
        queries.member(actor, id);
        var rows = queries.history(id, before, after);
        var items = rows.stream().limit(ChatQueries.PAGE_SIZE).map(this::view).toList();
        return new History(after == null ? items.reversed() : items, rows.size() > items.size());
    }

    private Entry view(Message row) {
        return view(row, row.getConversationId(), row.getSender());
    }

    private Entry view(Message row, Long conversationId, User sender) {
        return new Entry(row.getId(), conversationId, sender.getId(), sender.getFullName(),
                row.getMessageType(), row.getContent(), media.chatUrl(row.getMediaPublicId()),
                row.getCreatedAt().atZone(ZoneId.systemDefault()).toInstant());
    }

    public record Delivered(Long customer, Long seller, Entry message) {}
    public record Seen(Long actor, Long peer, Read marker) {}

    public List<Long> contacts(Long actor) {
        return queries.contacts(actor);
    }

    public Long peer(Long actor, Long id) {
        return peerOf(actor, queries.member(actor, id).getConversation());
    }

    private Long peerOf(Long actor, Conversation room) {
        return room.getCustomer().getId().equals(actor) ? room.getShop().getOwner().getId() : room.getCustomer().getId();
    }

    @Transactional
    public void share(Long actor, Share input) {
        var room = rooms.findLockedById(input.conversationId()).orElseThrow(ChatQueries::missing);
        if (!room.getCustomer().getId().equals(actor)) throw missing();
        var product = products.visible(input.productId());
        if (!product.shopId().equals(room.getShop().getId())) throw missing();
        save(actor, room.getId(), "Mình muốn hỏi về " + product.name() + "\n/products/" + product.id(), null);
    }

    @Transactional
    public void send(Long actor, Send input) {
        String text = input.content();
        if (text == null || text.length() > 2000 ||
                text.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c)) ||
                input.messageType() != null && !"TEXT".equals(input.messageType())) {
            throw new ResponseStatusException(BAD_REQUEST, "Nhập tin nhắn văn bản từ 1 đến 2000 ký tự.");
        }
        save(actor, input.conversationId(), text.strip(), null);
    }

    @Transactional
    public Entry image(Long actor, Long id, MultipartFile image) {
        return save(actor, id, null, image);
    }

    private Entry save(Long actor, Long id, String text, MultipartFile image) {
        var room = rooms.findLockedById(id).orElseThrow(ChatQueries::missing);
        var member = queries.member(actor, id);
        var row = new Message();
        row.setSenderMembership(member);
        if (text != null) row.setContent(text);
        else {
            var asset = media.chat(image);
            row.setMessageType("IMAGE");
            row.setMediaPublicId(asset.publicId());
            row.setMediaUrl(asset.url());
        }
        // last_read_at has microsecond precision. Serialize writers and always advance at least one tick.
        // Match BaseEntity timestamps. Hibernate already converts JVM time to UTC for MySQL.
        var now = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
        var previous = messages.findFirstByConversationIdOrderByCreatedAtDescIdDesc(id);
        row.setCreatedAt(previous.map(Message::getCreatedAt).filter(t -> !t.isBefore(now))
                .map(t -> t.plusNanos(1000)).orElse(now));
        room.setUpdatedAt(row.getCreatedAt());
        messages.saveAndFlush(row);
        var entry = view(row, id, member.getUser());
        events.publishEvent(new Delivered(room.getCustomer().getId(), room.getShop().getOwner().getId(), entry));
        return entry;
    }

    @Transactional
    public void read(Long actor, Read input) {
        Long id = input.conversationId();
        rooms.findLockedById(id).orElseThrow(ChatQueries::missing);
        var member = queries.member(actor, id);
        var time = queries.cursor(id, input.messageId()).getCreatedAt();
        if (member.getLastReadAt() == null || time.isAfter(member.getLastReadAt())) {
            member.setLastReadAt(time);
            events.publishEvent(new Seen(actor, peerOf(actor, member.getConversation()), input));
        }
    }
}
