import {chatApi, observeChat, publishChat} from './chat-socket.js';
export {watchChatBadge, disconnectChat} from './chat-socket.js';

const paths = {
    back:'M19 12H5m7-7-7 7 7 7',
    search:'M17 10a7 7 0 1 1-14 0 7 7 0 0 1 14 0Zm-2 5 6 6',
    photo:'M3 5h18v14H3z M3 16l5-5 4 4 3-3 6 6 M15 9h.1',
    send:'M21 3 9 15M21 3l-7 18-5-6-6-5Z',
    chat:'M3 4h18v13H9l-6 4V4ZM8 9h8M8 13h5',
    close:'m6 6 12 12M6 18 18 6'
};
const icon = name => `<svg aria-hidden="true" viewBox="0 0 24 24"><path d="${paths[name]}"/></svg>`;
const positiveId = value => Number.isSafeInteger(value) && value > 0;
const imageUrl = url => /^https:\/\//i.test(url || '');
const fold = text => text.toLocaleLowerCase('vi').normalize('NFD').replace(/\p{M}/gu,'').replaceAll('đ','d');
const date = new Intl.DateTimeFormat('vi-VN', {day:'2-digit', month:'2-digit', hour:'2-digit', minute:'2-digit'});
const clock = new Intl.DateTimeFormat('vi-VN', {hour:'2-digit', minute:'2-digit'});

function element(tag, className, value) {
    const node = document.createElement(tag);
    node.className = className;
    if (value != null) node.textContent = value;
    return node;
}

function avatar(peer) {
    const node = element('span', 'chat-avatar', peer.peerName.trim().charAt(0).toUpperCase());
    node.setAttribute('aria-hidden', 'true');
    if (imageUrl(peer.avatarUrl)) {
        const image = new Image();
        image.alt = '';
        image.referrerPolicy = 'no-referrer';
        image.onload = () => node.replaceChildren(image);
        image.src = peer.avatarUrl;
    }
    return node;
}

function time(value, compact = false) {
    const instant = new Date(value);
    const today = instant.toDateString() === new Date().toDateString();
    const node = element('time', 'chat-time', (compact && today ? clock : date).format(instant));
    node.dateTime = instant.toISOString();
    node.title = instant.toLocaleString('vi-VN');
    return node;
}

function threadRow(peer, selected, actor) {
    const row = element('button', 'chat-row');
    row.type = 'button';
    row.dataset.conversation = peer.id;
    if (selected) row.setAttribute('aria-current','true');
    const copy = element('span', 'chat-copy');
    const last = peer.lastMessage;
    const text = last?.messageType === 'IMAGE' ? 'Hình ảnh' : last?.content;
    copy.append(element('strong', '', peer.peerName),
        element('span', '', last ? (last.senderId === actor ? 'Bạn: ' : '') + text : 'Chưa có tin nhắn'));
    const meta = element('span', 'chat-meta');
    if (last) meta.append(time(last.createdAt, true));
    if (peer.unreadCount) {
        const badge = element('b', 'chat-count', peer.unreadCount);
        badge.setAttribute('aria-label', peer.unreadCount + ' tin chưa đọc');
        meta.append(badge);
    }
    row.append(avatar(peer), copy, meta);
    return row;
}

function bubble(message, actor) {
    const own = message.senderId === actor;
    const row = element('div', 'chat-message' + (own ? ' chat-own' : ''));
    row.dataset.message = message.id;
    const body = element('div', 'chat-bubble');
    if (message.messageType === 'IMAGE' && imageUrl(message.mediaUrl)) {
        const link = element('a', 'chat-photo');
        link.href = message.mediaUrl;
        link.rel = 'noopener noreferrer';
        link.target = '_blank';
        const image = new Image();
        image.alt = 'Xem ảnh trong tin nhắn';
        image.referrerPolicy = 'no-referrer';
        image.onerror = () => {
            image.alt = 'Ảnh không tải được. Mở lại hội thoại để thử lại.';
        };
        image.src = message.mediaUrl;
        link.append(image);
        body.append(link);
    } else {
        const product = message.content?.match(/\n(\/products\/[1-9]\d*)$/);
        if (product) {
            body.textContent = message.content.slice(0,product.index);
            const link = element('a','chat-product','Xem sản phẩm');
            link.href = product[1];
            body.append(link);
        } else body.textContent = message.content || 'Không thể tải ảnh.';
    }
    const stamp = time(message.createdAt);
    stamp.prepend(element('span', 'visually-hidden', (own ? 'Bạn' : message.senderName) + ', '));
    row.append(body, stamp);
    return row;
}

// Both cursor pages and the live stream can contain the same persisted message.
const stampKey = value => value.replace(/Z$/, '');
export function mergeMessages(current, incoming) {
    const seen = new Map(current.map(row => [row.id, row]));
    for (const row of incoming) if (!seen.has(row.id)) seen.set(row.id, row);
    // Ignore the trailing Z so exact seconds sort before their fractional parts.
    return [...seen.values()].sort((a, b) => stampKey(a.createdAt).localeCompare(stampKey(b.createdAt)) || a.id - b.id);
}

function shell(seller) {
    const search = seller ? 'Tìm khách hàng' : 'Tìm cửa hàng';
    return `<div class="chat-box">
        <div class="chat-list">
            <div class="chat-toolbar">
                <div class="chat-list-title"><h2>Hội thoại</h2><span class="chat-state" role="status"></span></div>
                <div class="chat-search">${icon('search')}<input type="search" maxlength="255" aria-label="${search}" placeholder="${search}"></div>
            </div>
            <div class="chat-threads"><p class="chat-hint" role="status">Đang tải hội thoại…</p></div>
        </div>
        <div class="chat-room">
            <div class="chat-top">
                <button class="chat-back" type="button" aria-label="Danh sách hội thoại">${icon('back')}</button>
                <div class="chat-peer"></div>
                <span class="chat-state" role="status"></span>
            </div>
            <div class="chat-placeholder">${icon('chat')}<p>Chọn một hội thoại để xem tin nhắn.</p></div>
            <div class="chat-history" hidden role="log" tabindex="0" aria-label="Lịch sử tin nhắn">
                <button type="button" class="chat-older" hidden>Tải tin nhắn cũ hơn</button>
                <p class="chat-hint" role="status"></p>
                <div class="chat-stream"></div>
            </div>
            <button class="chat-jump" type="button" hidden>Tin nhắn mới ↓</button>
            <form class="chat-composer" hidden>
                <button class="chat-share" type="button" hidden>Gửi sản phẩm đang xem</button>
                <div class="chat-preview" hidden>
                    <img alt="Ảnh đã chọn">
                    <button type="button" aria-label="Bỏ ảnh">${icon('close')}</button>
                </div>
                <div class="chat-write">
                    <input type="file" accept="image/jpeg,image/png,image/webp" hidden>
                    <button type="button" class="chat-attach" aria-label="Chọn ảnh" title="JPEG, PNG hoặc WEBP đến 5 MB">${icon('photo')}</button>
                    <textarea rows="1" maxlength="2000" aria-label="Nội dung tin nhắn" placeholder="Nhập tin nhắn…"></textarea>
                    <button type="submit" class="chat-send">${icon('send')}<span>Gửi</span></button>
                </div>
            </form>
        </div>
    </div>
    <div class="chat-error" role="alert"></div>`;
}

export function mountChat(root, side, actor, widget = false) {
    const seller = side === 'SELLER';
    const lifetime = new AbortController();
    const {signal} = lifetime;
    root.innerHTML = shell(seller);
    const find = selector => root.querySelector(selector);
    const box = find('.chat-box');
    const threads = find('.chat-threads');
    const search = find('input[type=search]');
    const log = find('.chat-history');
    const stream = find('.chat-stream');
    const hint = find('.chat-history .chat-hint');
    const older = find('.chat-older');
    const jump = find('.chat-jump');
    const form = find('.chat-composer');
    const file = find('input[type=file]');
    const input = find('textarea');
    const preview = find('.chat-preview');
    const send = find('.chat-send');
    const share = find('.chat-share');
    const error = find('.chat-error');
    const drafts = new Map();
    let peers = [], room, photo, previewUrl, typingTimer;
    let connected = false, listVersion = 0, refreshTimer, starting = true, refreshPending = false;
    const active = view => !signal.aborted && view === room;
    const nearEnd = () => log.scrollHeight - log.clientHeight - log.scrollTop < 50;
    const scrollEnd = () => {
        log.scrollTop = log.scrollHeight;
        jump.hidden = true;
    };

    function warn(message, retry) {
        if (signal.aborted) return;
        error.textContent = message;
        if (!retry) return;
        const button = element('button', '', 'Thử lại');
        button.onclick = () => { error.replaceChildren(); retry(); };
        error.append(button);
    }

    function updatePeer() {
        if (!room) return;
        const peer = peers.find(row => row.id === room.id);
        const note = find('.chat-presence');
        if (!peer || !note) return;
        note.textContent = !connected ? '' : room.typing ? 'Đang nhập…' : peer.online ? 'Đang hoạt động' : 'Ngoại tuyến';
        note.classList.toggle('active-now', connected && peer.online);
        stream.querySelector('.chat-seen')?.remove();
        if (!peer.peerReadAt) return;
        const index = room.rows.findLastIndex(row => row.senderId === actor &&
            stampKey(row.createdAt) <= stampKey(peer.peerReadAt));
        if (index >= 0) stream.children[index].lastElementChild.append(element('span', 'chat-seen', ' · Đã xem'));
    }

    function renderList() {
        const term = fold(search.value.trim());
        const focused = document.activeElement?.dataset.conversation;
        const rows = peers.filter(peer => fold(peer.peerName).includes(term));
        threads.replaceChildren(...rows.map(peer => threadRow(peer, peer.id === room?.id, actor)));
        if (!rows.length) threads.append(element('p', 'chat-hint', term ? 'Không tìm thấy hội thoại.'
            : seller ? 'Chưa có khách hàng nhắn tin.' : 'Chọn “Chat ngay” trên trang sản phẩm để nhắn tin cho cửa hàng.'));
        if (focused) threads.querySelector('[data-conversation="' + focused + '"]')?.focus({preventScroll:true});
    }

    async function loadList() {
        const request = ++listVersion;
        try {
            const rows = await chatApi('chat/conversations?side=' + side, {signal});
            if (request !== listVersion || signal.aborted) return;
            peers = rows;
            renderList();
            updatePeer();
            if (room && !rows.some(peer => peer.id === room.id)) closeRoom();
        } catch (e) {
            if (request !== listVersion || signal.aborted) return;
            if (!peers.length) threads.replaceChildren(element('p', 'chat-hint', 'Không tải được hội thoại.'));
            warn(e.message, loadList);
        }
    }

    function refreshList() {
        if (signal.aborted) return;
        if (starting) {
            refreshPending = true;
            return;
        }
        clearTimeout(refreshTimer);
        refreshTimer = setTimeout(loadList, 100);
    }

    // Read only through an incoming message whose timestamp is actually on screen.
    // Scrolling up, loading a background tab or receiving another message cannot advance it.
    function readVisible() {
        if (!room || !connected || document.hidden || !document.hasFocus()) return;
        const bounds = log.getBoundingClientRect();
        const top = Math.max(0, bounds.top);
        const bottom = Math.min(innerHeight, bounds.bottom);
        for (let i = room.rows.length - 1; i > room.readIndex; i--) {
            const message = room.rows[i];
            if (message.senderId === actor) continue;
            const stamp = stream.children[i].lastElementChild.getBoundingClientRect();
            if (stamp.height && stamp.top >= top && stamp.bottom <= bottom) {
                try {
                    publishChat('read', {conversationId:room.id, messageId:message.id});
                    room.readIndex = i;
                } catch (e) { warn(e.message); }
                return;
            }
        }
    }
    const visible = new IntersectionObserver(readVisible, {threshold:1});
    window.addEventListener('focus', readVisible, {signal});
    document.addEventListener('visibilitychange', readVisible, {signal});

    function append(view, batch, mode, hasMore) {
        const atEnd = nearEnd();
        const previousHeight = log.scrollHeight;
        if (hasMore !== undefined) older.hidden = !hasMore;
        const previousCount = view.rows.length;
        const read = view.rows[view.readIndex];
        view.rows = mergeMessages(view.rows, batch);
        view.readIndex = read ? view.rows.indexOf(read) : -1;
        for (const [index, message] of view.rows.entries()) {
            if (Number(stream.children[index]?.dataset.message) === message.id) continue;
            const node = bubble(message, actor);
            stream.insertBefore(node, stream.children[index] || null);
            if (message.senderId !== actor) visible.observe(node.lastElementChild);
        }
        hint.textContent = view.rows.length ? '' : 'Chưa có tin nhắn. Hãy bắt đầu trò chuyện.';
        updatePeer();
        if (mode === 'older') log.scrollTop += log.scrollHeight - previousHeight;
        else if (mode === 'initial' || atEnd) scrollEnd();
        else if (view.rows.length > previousCount) jump.hidden = false;
    }

    async function history(view, mode) {
        if (!active(view)) return;
        if (view.loading) {
            if (mode === 'newer') view.catchUp = true;
            return;
        }
        view.loading = true;
        older.disabled = true;
        older.textContent = 'Đang tải…';
        if (mode === 'initial') hint.textContent = 'Đang tải tin nhắn…';
        let cursor = mode === 'older' ? view.rows[0]?.id : mode === 'newer'
            ? (view.resumeAfter || view.rows.at(-1)?.id) : null;
        try {
            do {
                const query = cursor ? '?' + (mode === 'older' ? 'beforeId=' : 'afterId=') + cursor : '';
                const page = await chatApi(view.path + '/messages' + query, {signal});
                if (!active(view)) return;
                append(view, page.items, mode, !cursor || mode === 'older' ? page.hasMore : undefined);
                if (mode !== 'newer' || !cursor || !page.hasMore || !page.items.length) break;
                cursor = page.items.at(-1).id;
            } while (active(view));
            view.ready = true;
            if (mode !== 'older') view.resumeAfter = null;
        } catch (e) {
            if (!active(view)) return;
            if (mode === 'newer') view.resumeAfter = cursor;
            if (!view.rows.length) hint.textContent = 'Không tải được tin nhắn.';
            warn(e.message, () => history(view, mode));
        } finally {
            if (active(view)) {
                view.loading = older.disabled = false;
                older.textContent = 'Tải tin nhắn cũ hơn';
                // A reconnect during an in-flight request must not advance the cursor
                // past missed messages just because a newer frame arrived first.
                if (view.catchUp) {
                    view.catchUp = false;
                    history(view, view.ready ? 'newer' : 'initial');
                } else if (view.buffer.length) {
                    append(view, view.buffer.splice(0), 'live');
                }
            }
        }
    }

    function updateComposer() {
        share.hidden = !room?.productId;
        share.disabled = !connected;
        input.disabled = !!photo;
        input.placeholder = photo ? 'Gửi ảnh đã chọn' : 'Nhập tin nhắn…';
        send.disabled = !room || room.uploading || (!photo && (!connected || !input.value.trim()));
        find('.chat-attach').disabled = !!room?.uploading;
        preview.querySelector('button').disabled = !!room?.uploading;
    }

    function selectPhoto(selected) {
        if (previewUrl) URL.revokeObjectURL(previewUrl);
        file.value = '';
        preview.hidden = !selected;
        photo = selected;
        const image = preview.querySelector('img');
        if (selected) image.src = previewUrl = URL.createObjectURL(selected);
        else image.removeAttribute('src');
        updateComposer();
    }

    function closeRoom() {
        clearTimeout(typingTimer);
        if (room) drafts.set(room.id, input.value);
        room = null;
        visible.disconnect();
        box.classList.remove('chat-open');
        find('.chat-placeholder').hidden = false;
        form.hidden = log.hidden = jump.hidden = older.hidden = true;
        stream.replaceChildren();
        find('.chat-peer').replaceChildren();
        selectPhoto(null);
        renderList();
    }

    function openRoom(peer, productId) {
        if (!peer || room?.id === peer.id) return;
        closeRoom();
        warn('');
        if (!seller && !widget) window.history.replaceState(null, '', location.pathname + '?conversationId=' + peer.id);
        room = {id:peer.id, path:'chat/conversations/' + peer.id, rows:[], buffer:[], readIndex:-1,
            productId: positiveId(productId) ? productId : null, lastTyping:0};
        input.value = drafts.get(peer.id) || '';
        input.style.height = 'auto';
        box.classList.add('chat-open');
        find('.chat-placeholder').hidden = true;
        form.hidden = log.hidden = false;
        const identity = element('div', 'chat-identity');
        identity.append(element('strong', '', peer.peerName), element('span', 'chat-presence'));
        find('.chat-peer').append(avatar(peer), identity);
        updatePeer();
        updateComposer();
        renderList();
        history(room, 'initial');
    }

    search.oninput = renderList;
    threads.onclick = event => {
        const id = Number(event.target.closest('[data-conversation]')?.dataset.conversation);
        openRoom(peers.find(peer => peer.id === id));
    };
    find('.chat-back').onclick = () => {
        closeRoom();
        if (!seller && !widget) window.history.replaceState(null, '', location.pathname);
        search.focus();
    };
    older.onclick = () => history(room, 'older');
    jump.onclick = scrollEnd;
    log.onscroll = () => {
        if (nearEnd()) jump.hidden = true;
        if (room && log.scrollTop <= 24 && !older.hidden && !older.disabled) history(room, 'older');
    };
    find('.chat-attach').onclick = () => file.click();
    file.onchange = () => {
        const selected = file.files[0];
        if (!selected) return;
        if (!selected.size || selected.size > 5 * 1024 * 1024 || !['image/jpeg','image/png','image/webp'].includes(selected.type)) {
            file.value = '';
            return warn('Chọn ảnh JPEG, PNG hoặc WEBP tối đa 5 MB.');
        }
        warn('');
        selectPhoto(selected);
    };
    preview.querySelector('button').onclick = () => selectPhoto(null);
    share.onclick = () => {
        if (!room?.productId || !connected) return;
        try {
            publishChat('product', {conversationId:room.id, productId:room.productId});
            room.productId = null;
            share.hidden = true;
        } catch (e) { warn(e.message); }
    };
    input.oninput = () => {
        input.style.height = 'auto';
        input.style.height = Math.min(120, input.scrollHeight + 2) + 'px';
        if (room && connected && input.value.trim() && Date.now() - room.lastTyping > 1800) {
            room.lastTyping = Date.now();
            try { publishChat('typing', {conversationId:room.id}); }
            catch { /* The connection indicator handles transient failures. */ }
        }
        updateComposer();
    };
    input.onkeydown = event => {
        if (event.key !== 'Enter' || event.shiftKey || event.isComposing) return;
        event.preventDefault();
        if (!send.disabled) form.requestSubmit();
    };
    form.onsubmit = async event => {
        event.preventDefault();
        const view = room;
        if (!view || send.disabled) return;
        warn('');
        try {
            if (photo) {
                const body = new FormData();
                body.append('image', photo);
                view.uploading = true;
                updateComposer();
                const message = await chatApi(view.path + '/images', {method:'POST', body, signal});
                refreshList();
                if (!active(view)) return;
                selectPhoto(null);
                if (view.loading) view.buffer.push(message);
                else append(view, [message], 'live');
            } else {
                publishChat('send', {conversationId:view.id, content:input.value.trim(), messageType:'TEXT'});
                input.value = '';
                input.oninput();
            }
            input.focus();
            scrollEnd();
        } catch (e) {
            if (active(view)) warn(e.message);
        } finally {
            view.uploading = false;
            if (active(view)) updateComposer();
        }
    };

    const unsubscribe = observeChat((type, data) => {
        if (type === 'connection') {
            connected = data === 'connected';
            updatePeer();
            for (const state of root.querySelectorAll('.chat-state')) {
                state.classList.toggle('chat-online', connected);
                state.textContent = {connecting:'Đang kết nối…', connected:'Đã kết nối', reconnecting:'Đang kết nối lại…',
                    expired:'Phiên đã hết hạn', offline:'Chưa kết nối'}[data];
            }
            updateComposer();
            if (data === 'expired') {
                warn('Phiên đã hết hạn. ');
                const login = element('a', '', 'Đăng nhập lại');
                login.href = '/login?next=' + encodeURIComponent(location.pathname + location.search + location.hash);
                error.append(login);
            }
            if (connected) {
                if (!starting) refreshList();
                if (room) {
                    room.readIndex = -1;
                    history(room, room.ready ? 'newer' : 'initial');
                    readVisible();
                }
            }
            return;
        }
        if (type === 'error') return warn(data.message);
        if (data.type === 'TYPING') {
            if (room && room.id === data.conversationId) {
                room.typing = true;
                updatePeer();
                clearTimeout(typingTimer);
                typingTimer = setTimeout(() => { if (room) { room.typing = false; updatePeer(); } }, 3000);
            }
            return;
        }
        refreshList();
        if (type === 'message' && data.conversationId === room?.id) {
            if (data.senderId !== actor) room.typing = false;
            if (room.loading) room.buffer.push(data);
            else append(room, [data], 'live');
        }
    });

    async function start() {
        try {
            const params = new URLSearchParams(widget ? '' : location.search);
            const shopId = Number(params.get('shopId'));
            const id = Number(params.get('conversationId'));
            if (!seller && positiveId(shopId)) {
                const peer = await chatApi('customer/conversations', {method:'POST', body:{shopId}, signal});
                if (signal.aborted) return;
                openRoom(peer, Number(params.get('productId')));
            }
            await loadList();
            if (!seller && !room && positiveId(id) && !signal.aborted) openRoom(peers.find(peer => peer.id === id));
        } catch (e) {
            if (signal.aborted) return;
            warn(e.message, start);
            await loadList();
        } finally {
            starting = false;
            if (refreshPending) {
                refreshPending = false;
                refreshList();
            }
        }
    }
    start();
    return () => {
        lifetime.abort();
        unsubscribe();
        visible.disconnect();
        clearTimeout(refreshTimer);
        clearTimeout(typingTimer);
        if (previewUrl) URL.revokeObjectURL(previewUrl);
        root.replaceChildren();
    };
}

export function openChatWidget(actor) {
    const dialog = element('dialog', 'chat-widget');
    dialog.setAttribute('aria-label', 'Tin nhắn');
    dialog.innerHTML = `<div class="chat-widget-bar"><a href="/account/messages">Mở hộp thư</a>
        <button type="button" aria-label="Đóng trò chuyện">${icon('close')}</button></div><div class="widget-body"></div>`;
    document.body.append(dialog);
    dialog.querySelector('button').onclick = () => dialog.close();
    dialog.showModal();
    const unmount = mountChat(dialog.querySelector('.widget-body'), 'CUSTOMER', actor, true);
    dialog.onclose = () => {
        unmount();
        dialog.remove();
    };
}

async function customerPage(root) {
    try {
        const {profile} = await import('./basket.js');
        const me = await profile;
        if (!me) return location.replace('/login?next=' + encodeURIComponent(location.pathname + location.search));
        if (me.roles.includes('CUSTOMER')) mountChat(root, 'CUSTOMER', me.id);
        else if (me.roles.includes('SELLER')) location.replace('/manage#messages');
        else root.textContent = 'Hộp thư này dành cho khách hàng.';
    } catch {
        root.textContent = 'Chưa tải được tài khoản. Vui lòng tải lại trang.';
    }
}
if (typeof document !== 'undefined') {
    const inbox = document.getElementById('customer-chat');
    if (inbox) customerPage(inbox);
}
