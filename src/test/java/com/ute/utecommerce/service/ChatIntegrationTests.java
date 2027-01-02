package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.*;
import com.ute.utecommerce.dto.Chat.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.RoleRepository;
import com.ute.utecommerce.security.JwtTokenProvider;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.persistence.EntityManager;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties="spring.datasource.url=jdbc:h2:mem:chat;MODE=MySQL;NON_KEYWORDS=VALUE,KEY")
@AutoConfigureMockMvc(print=MockMvcPrint.NONE)
class ChatIntegrationTests {
    @LocalServerPort int port;
    @Autowired ChatService chat;
    @Autowired TokenService tokens;
    @Autowired JwtTokenProvider jwt;
    @Autowired OperationNotifications notices;
    @Autowired CustomerAccountService accounts;
    @Autowired RoleRepository roles;
    @Autowired EntityManager em;
    @Autowired TransactionTemplate tx;
    @Autowired MockMvc mvc;
    @MockitoBean MediaService media;
    @Autowired org.springframework.core.env.Environment environment;

    private Long buyer, seller, outsider, shop;
    private String customerJwt, sellerJwt, outsiderJwt;

    private User user(String authority) {
        var role = roles.findByName(authority).orElseGet(() -> {
            var created = new Role();
            created.setName(authority);
            em.persist(created);
            return created;
        });
        var user = new User();
        user.setFullName(authority + " test");
        user.setEmail(UUID.randomUUID() + "@example.test");
        user.setPasswordHash("unused");
        user.setEmailVerified(true);
        user.setStatus(UserStatus.ACTIVE);
        em.persist(user);
        var grant = new UserRole();
        grant.setUser(user);
        grant.setRole(role);
        em.persist(grant);
        return user;
    }

    @BeforeEach
    void setUp() {
        tx.executeWithoutResult(s -> {
            User customer = user("CUSTOMER"), owner = user("SELLER"), other = user("CUSTOMER");
            buyer = customer.getId();
            seller = owner.getId();
            outsider = other.getId();
            var store = new Shop();
            store.setOwner(owner);
            store.setSlug(UUID.randomUUID().toString());
            store.setName("Test shop");
            store.setStatus(ShopStatus.ACTIVE);
            em.persist(store);
            shop = store.getId();
            customerJwt = tokens.issue(customer).accessToken();
            sellerJwt = tokens.issue(owner).accessToken();
            outsiderJwt = tokens.issue(other).accessToken();
        });
    }

    private Long start() {
        return chat.start(buyer, shop).id();
    }

    @Test
    void simultaneousStartsReuseRoomAndMemberships() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var gate = new CyclicBarrier(2);
            Callable<Long> task = () -> { gate.await(5, TimeUnit.SECONDS); return start(); };
            var left = pool.submit(task);
            var right = pool.submit(task);
            Long room = left.get(15, TimeUnit.SECONDS);
            assertThat(right.get(15, TimeUnit.SECONDS)).isEqualTo(room);
            assertThat(start()).isEqualTo(room);
            assertThat(chat.inbox(seller, Side.SELLER, null)).hasSize(1);
            assertThat(chat.inbox(seller, Side.CUSTOMER, null)).isEmpty();
            assertThat(chat.room(buyer, room).peerName()).isEqualTo("Test shop");
            assertThat(chat.room(seller, room).peerName()).isEqualTo("CUSTOMER test");
        }
    }

    @Test
    void authenticatedRestGuardsHistoryCursorReadAndUpload() throws Exception {
        Long id = start();
        mvc.perform(post("/api/customer/conversations").contentType("application/json")
                .header("Authorization","Bearer " + customerJwt).content("{\"shopId\":" + shop + "}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        String base = "/api/chat/conversations/" + id;
        mvc.perform(get(base)).andExpect(status().isUnauthorized());
        for (String suffix : new String[]{"", "/messages"}) {
            mvc.perform(get(base + suffix).header("Authorization","Bearer " + outsiderJwt))
                    .andExpect(status().isNotFound());
        }
        mvc.perform(put(base + "/read").header("Authorization","Bearer " + outsiderJwt)
                .contentType("application/json").content("{\"conversationId\":" + id + ",\"messageId\":1}"))
                .andExpect(status().isNotFound());
        var file = new MockMultipartFile("image", new byte[]{1,2,3});
        mvc.perform(multipart(base + "/images").file(file).header("Authorization","Bearer " + outsiderJwt))
                .andExpect(status().isNotFound());
        verify(media, never()).chat(any());
        when(media.chat(any())).thenReturn(new MediaService.Asset("https://ignored.test/x", "utecommerce/chat/abc"));
        when(media.chatUrl("utecommerce/chat/abc")).thenReturn("https://signed.test/x");
        mvc.perform(multipart(base + "/images").file(file).header("Authorization","Bearer " + sellerJwt))
                .andExpect(status().isOk()).andExpect(jsonPath("$.messageType").value("IMAGE"))
                .andExpect(jsonPath("$.mediaUrl").value("https://signed.test/x"));
        mvc.perform(get(base + "/messages").header("Authorization","Bearer " + customerJwt))
                .andExpect(jsonPath("$.items[0].mediaUrl").value("https://signed.test/x"))
                .andExpect(jsonPath("$.items[0].mediaPublicId").doesNotExist());
        var other = chat.start(outsider, shop);
        Long image = chat.room(seller, id).lastMessage().id();
        assertThatThrownBy(() -> chat.read(seller, new Read(other.id(), image)))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> chat.history(seller, other.id(), image, null))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void cursorAndReadWatermarkDoNotSkipIncomingMessages() {
        var id = start();
        for (int i=1; i<=28; i++) chat.send(buyer, new Send(id, "Line " + i, "TEXT"));
        var page = chat.history(seller, id, null, null);
        assertThat(page.items()).hasSize(25);
        assertThat(page.hasMore()).isTrue();
        var first = page.items().getFirst();
        assertThat(first.content()).isEqualTo("Line 4");
        assertThat(chat.history(seller, id, first.id(), null).items()).extracting(Entry::content)
                .containsExactly("Line 1", "Line 2", "Line 3");
        assertThat(chat.unread(buyer, null).unreadCount()).isZero();
        assertThat(chat.unread(seller, null).unreadCount()).isEqualTo(28);
        chat.send(buyer, new Send(id, "newer", "TEXT"));
        chat.read(seller, new Read(id, page.items().getLast().id()));
        chat.read(seller, new Read(id, first.id()));
        assertThat(chat.room(seller, id).unreadCount()).isOne();
        assertThat(chat.unread(seller, Side.SELLER).unreadCount()).isOne();
        assertThat(chat.history(seller, id, null, page.items().getLast().id()).items())
                .extracting(Entry::content).containsExactly("newer");
        chat.read(seller, new Read(id, chat.room(seller, id).lastMessage().id()));
        assertThat(chat.unread(seller, null).unreadCount()).isZero();
    }

    @Test
    void invalidMessagesAndFormerOwnersCannotSend() {
        Long id = start();
        for (String body : new String[]{"", "   \n", "\u00a0", "a".repeat(2001)}) {
            assertThatThrownBy(() -> chat.send(buyer, new Send(id, body, "TEXT")))
                    .isInstanceOf(ResponseStatusException.class);
        }
        assertThatThrownBy(() -> chat.send(buyer, new Send(id, "url", "IMAGE")))
                .isInstanceOf(ResponseStatusException.class);
        tx.executeWithoutResult(s -> em.find(Shop.class,shop).setOwner(user("SELLER")));
        assertThatThrownBy(() -> chat.send(seller, new Send(id,"x","TEXT")))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(chat.inbox(seller, null, null)).isEmpty();
    }

    @Test
    void privateNoticesUseCommittedRowsAndShareTheChatSocket() throws Exception {
        var id = start();
        var event = new AuditLogService.OperationCommitted(1L, outsider, "SHOP_APPROVED", "SHOP", shop);
        try (var store = new Client(sellerJwt); var customer = new Client(customerJwt)) {
            for (var client : new Client[]{store, customer}) {
                client.expect("CONNECTED");
                client.subscribe("/user/queue/notifications");
                client.subscribe("/user/queue/messages");
                client.subscribe("/user/queue/chat-errors");
                client.message(id, " ", 0L);
                client.expect("MESSAGE").contains("chat-errors");
            }
            tx.executeWithoutResult(s -> {
                notices.saveFor(event);
                s.setRollbackOnly();
            });
            assertThat(accounts.unread(seller)).isZero();
            tx.executeWithoutResult(s -> notices.saveFor(event));
            var item = accounts.notices(seller, false, "SHOP_APPROVED", 0).items().getFirst();
            store.expect("MESSAGE").contains("/user/queue/notifications", "\"id\":" + item.id(), "SHOP_APPROVED");
            customer.message(id, "hello", seller);
            store.expect("MESSAGE").contains("/user/queue/messages", "hello");
            customer.expect("MESSAGE").contains("/user/queue/messages", "hello");
            assertThat(customer.frames.poll(150, TimeUnit.MILLISECONDS)).isNull();
            assertThat(store.frames.poll(150, TimeUnit.MILLISECONDS)).isNull();
        }
        String api = "/api/notifications";
        mvc.perform(get(api)).andExpect(status().isUnauthorized());
        mvc.perform(get(api + "/unread-count").header("Authorization","Bearer " + sellerJwt))
                .andExpect(status().isOk()).andExpect(jsonPath("$.unread").value(1));
        Long noticeId = accounts.notices(seller, null, null, 0).items().getFirst().id();
        mvc.perform(put(api + "/" + noticeId + "/read").header("Authorization","Bearer " + outsiderJwt))
                .andExpect(status().isNotFound());
        mvc.perform(put(api + "/" + noticeId + "/read").header("Authorization","Bearer " + sellerJwt))
                .andExpect(status().isNoContent());
        mvc.perform(get(api + "?read=true&type=SHOP_APPROVED").header("Authorization","Bearer " + sellerJwt))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(noticeId))
                .andExpect(jsonPath("$.unread").value(0));
    }

    @Test
    void notificationAccessDoesNotAuthorizeChatOrBrokerWrites() throws Exception {
        String manager = tx.execute(s -> tokens.issue(user("MANAGER")).accessToken());
        try (var client = new Client(manager)) {
            client.expect("CONNECTED");
            client.subscribe("/user/queue/notifications");
            assertThat(client.frames.poll(200, TimeUnit.MILLISECONDS)).isNull();
            client.subscribe("/user/queue/messages");
            client.expect("CLOSE 1008");
        }
        try (var client = new Client(customerJwt)) {
            client.expect("CONNECTED");
            client.subscribe("/user/" + seller + "/queue/notifications");
            client.expect("CLOSE 1008");
        }
        try (var client = new Client(customerJwt)) {
            client.expect("CONNECTED");
            client.send("SEND\ndestination:/user/queue/notifications\n\nbad");
            client.expect("CLOSE 1008");
        }
    }

    @Test
    void realStompTwoWayPrivateDeliveryAndReconnect() throws Exception {
        var id = start();
        try (var customer = new Client(customerJwt); var store = new Client(sellerJwt);
             var stranger = new Client(outsiderJwt)) {
            for (Client client : new Client[]{customer, store, stranger}) {
                client.expect("CONNECTED");
                client.subscribe("/user/queue/messages");
                client.subscribe("/user/queue/chat-errors");
                // A private validation error confirms that this client's subscriptions are active.
                client.message(id, "  ", 0L);
                client.expect("MESSAGE").contains("/user/queue/chat-errors");
            }
            stranger.message(id, "injected", seller);
            stranger.expect("MESSAGE").contains("/user/queue/chat-errors");
            assertThat(chat.room(seller, id).online()).isTrue();
            store.subscribe("/user/queue/chat-events");
            store.message(id, " ", buyer);
            store.expect("MESSAGE").contains("/user/queue/chat-errors");
            customer.send("SEND\ndestination:/app/chat.typing\ncontent-type:application/json\n\n"
                    + "{\"conversationId\":" + id + "}");
            store.expect("MESSAGE").contains("TYPING");
            assertThat(chat.history(seller, id, null, null).items()).isEmpty();
            tx.executeWithoutResult(status -> {
                chat.send(buyer, new Send(id, "rolled back", "TEXT"));
                status.setRollbackOnly();
            });
            customer.message(id, "Xin chào", seller);
            store.expect("MESSAGE").contains("Xin chào", "\"senderId\":" + buyer);
            customer.expect("MESSAGE").contains("Xin chào");
            assertThat(chat.history(seller, id, null, null).items()).hasSize(1);
            store.message(id, "Hello", buyer);
            customer.expect("MESSAGE").contains("Hello", "\"senderId\":" + seller);
            store.expect("MESSAGE").contains("Hello");
            customer.subscribe("/user/queue/chat-events");
            Long lastId = chat.room(buyer, id).lastMessage().id();
            customer.send("SEND\ndestination:/app/chat.read\ncontent-type:application/json\n\n"
                    + "{\"conversationId\":" + id + ",\"messageId\":" + lastId + "}");
            customer.expect("MESSAGE").contains("/user/queue/chat-events", "\"messageId\":" + lastId);
            store.expect("MESSAGE").contains("SEEN");
            assertThat(chat.room(seller, id).peerReadAt()).isEqualTo(chat.room(buyer, id).lastMessage().createdAt());
            assertThat(chat.room(buyer, id).unreadCount()).isZero();
            assertThat(stranger.frames.poll(200, TimeUnit.MILLISECONDS)).isNull();
        }
        try (var reconnected = new Client(customerJwt)) {
            reconnected.expect("CONNECTED");
            assertThat(chat.history(buyer, id, null, null).items()).extracting(Entry::content)
                    .containsExactly("Xin chào", "Hello");
        }
    }

    @Test
    void multipleTabsKeepPeerOnlineAndForeignProductIsRejected() throws Exception {
        var id = start();
        try (var store = new Client(sellerJwt); var first = new Client(customerJwt)) {
            store.expect("CONNECTED");
            first.expect("CONNECTED");
            store.subscribe("/user/queue/chat-events");
            store.subscribe("/user/queue/chat-errors");
            store.message(id, " ", buyer);
            store.expect("MESSAGE").contains("/user/queue/chat-errors");
            try (var second = new Client(customerJwt)) {
                second.expect("CONNECTED");
                store.expect("MESSAGE").contains("PRESENCE");
                for (var tab : new Client[]{first, second}) {
                    tab.subscribe("/user/queue/messages");
                    tab.subscribe("/user/queue/chat-errors");
                    tab.message(id, " ", seller);
                    tab.expect("MESSAGE").contains("/user/queue/chat-errors");
                }
                store.message(id, "two tabs", buyer);
                first.expect("MESSAGE").contains("two tabs");
                second.expect("MESSAGE").contains("two tabs");
                assertThat(first.frames.poll(150, TimeUnit.MILLISECONDS)).isNull();
                assertThat(second.frames.poll(150, TimeUnit.MILLISECONDS)).isNull();
            }
            store.expect("MESSAGE").contains("PRESENCE");
            assertThat(chat.room(seller, id).online()).isTrue();
            assertThatThrownBy(() -> chat.share(seller, new Share(id, 1L))).isInstanceOf(ResponseStatusException.class);
            assertThatThrownBy(() -> chat.share(outsider, new Share(id, 1L))).isInstanceOf(ResponseStatusException.class);
        }
    }

    @Test
    void disabledAccountAndSuspendedShopLoseAccess() throws Exception {
        var id = start();
        tx.executeWithoutResult(s -> em.find(Shop.class, shop).setStatus(ShopStatus.SUSPENDED));
        assertThatThrownBy(this::start).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> chat.room(buyer, id)).isInstanceOf(ResponseStatusException.class);
        tx.executeWithoutResult(s -> em.find(User.class, buyer).setStatus(UserStatus.BANNED));
        try (var client = new Client(customerJwt)) { client.expect("CLOSE 1008"); }
    }

    @Test
    void rejectsInvalidExpiredAndRevokedJwtAndBrokerBypass() throws Exception {
        var ref = jwt.verify(customerJwt);
        var secret = environment.getRequiredProperty("jwt.secret");
        var expired = Jwts.builder().issuer("utecommerce").id(String.valueOf(ref.id())).subject(ref.subject())
                .expiration(Date.from(Instant.now().minusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8))).compact();
        for (String bad : new String[]{"invalid", expired}) {
            try (var client = new Client(bad)) { client.expect("CLOSE 1008"); }
        }
        try (var client = new Client(customerJwt)) {
            client.expect("CONNECTED");
            client.subscribe("/user/" + seller + "/queue/messages");
            client.expect("CLOSE 1008");
        }
        try (var client = new Client(customerJwt)) {
            client.expect("CONNECTED");
            client.send("SEND\ndestination:/queue/messages\n\nbad");
            client.expect("CLOSE 1008");
        }
        try (var client = new Client(customerJwt)) {
            client.expect("CONNECTED");
            tx.executeWithoutResult(s -> tokens.revokeAll(buyer));
            client.subscribe("/user/queue/messages");
            client.expect("CLOSE 1008");
        }
    }

    // Real WebSocket transport and STOMP 1.2 frames, independent of Spring's controller invocation.
    private class Client implements WebSocket.Listener, AutoCloseable {
        private final BlockingQueue<String> frames = new LinkedBlockingQueue<>();
        private final WebSocket socket;
        private final StringBuilder buffer = new StringBuilder();
        private int subscription;

        Client(String jwt) {
            socket = HttpClient.newHttpClient().newWebSocketBuilder().subprotocols("v12.stomp")
                    .buildAsync(URI.create("ws://localhost:" + port + "/ws"), this).orTimeout(10,TimeUnit.SECONDS).join();
            send("CONNECT\naccept-version:1.2\nhost:localhost\nAuthorization:Bearer " + jwt + "\n\n");
        }

        void send(String frame) { socket.sendText(frame + "\0", true).join(); }
        void subscribe(String queue) { send("SUBSCRIBE\nid:s" + ++subscription + "\ndestination:" + queue + "\n\n"); }
        void message(Long id, String content, Long spoofedSender) {
            send("SEND\ndestination:/app/chat.send\ncontent-type:application/json\n\n"
                    + "{\"conversationId\":" + id + ",\"content\":\"" + content + "\",\"senderId\":" + spoofedSender + "}");
        }
        org.assertj.core.api.AbstractStringAssert<?> expect(String kind) throws Exception {
            return assertThat(frames.poll(8, TimeUnit.SECONDS)).isNotNull().startsWith(kind);
        }
        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            buffer.append(data);
            if (last) {
                frames.add(buffer.toString());
                buffer.setLength(0);
            }
            ws.request(1);
            return null;
        }
        @Override
        public CompletionStage<?> onClose(WebSocket ws, int statusCode, String reason) {
            frames.add("CLOSE " + statusCode);
            return null;
        }
        @Override public void close() { socket.abort(); }
    }
}
