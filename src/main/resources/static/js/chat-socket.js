// The header and the open inbox share this module and one STOMP client per document.
let client, session, badgeSide, badgeTimer;
let status = 'offline';
let version = 0;
const listeners = new Set();
const token = () => sessionStorage.getItem('ute-access');
const notify = (type, value) => listeners.forEach(listener => listener(type, value));

function setStatus(value) {
    status = value;
    notify('connection', status);
}

export async function chatApi(path, {method = 'GET', body, signal} = {}) {
    const access = token();
    if (!access) throw new Error('Vui lòng đăng nhập để nhắn tin.');
    const headers = {Authorization:'Bearer ' + access};
    if (body && !(body instanceof FormData)) {
        headers['Content-Type'] = 'application/json';
        body = JSON.stringify(body);
    }
    let response;
    try {
        response = await fetch('/api/' + path, {headers, method, body, signal, cache:'no-store'});
    } catch (error) {
        if (signal?.aborted) throw error;
        throw new Error('Không thể kết nối. Vui lòng thử lại.');
    }
    const data = await response.json().catch(() => null);
    if (token() !== access) throw new Error('Phiên đăng nhập đã thay đổi.');
    if (response.status === 401) {
        disconnectChat('expired');
        throw new Error('Phiên đã hết hạn. Vui lòng đăng nhập lại.');
    }
    if (!response.ok) throw new Error(data?.message || 'Không thể thực hiện yêu cầu. Vui lòng thử lại.');
    return data;
}

function updateBadge() {
    if (!badgeSide) return;
    const request = ++version;
    clearTimeout(badgeTimer);
    // Coalesce bursts of messages and read receipts. No periodic REST polling.
    badgeTimer = setTimeout(async () => {
        try {
            const {unreadCount} = await chatApi('chat/unread-count?side=' + badgeSide);
            if (request !== version) return;
            for (const badge of document.querySelectorAll('[data-chat-unread]')) {
                badge.hidden = !unreadCount;
                badge.textContent = String(unreadCount);
                badge.closest('a')?.setAttribute('aria-label', 'Tin nhắn, ' + unreadCount + ' tin chưa đọc');
            }
        } catch {
            // Keep the previous count until the next connection or chat event.
        }
    }, 80);
}

export function disconnectChat(reason = 'offline') {
    const closing = client;
    client = session = badgeSide = null;
    ++version;
    clearTimeout(badgeTimer);
    closing?.deactivate({force:true});
    setStatus(reason);
}

function connect() {
    if (client && session === token()) return;
    if (client) disconnectChat();
    session = token();
    if (!session || !globalThis.StompJs) return setStatus('offline');
    setStatus('connecting');
    const socket = new StompJs.Client({
        brokerURL:(location.protocol === 'https:' ? 'wss://' : 'ws://') + location.host + '/ws',
        connectHeaders:{Authorization:'Bearer ' + session},
        reconnectDelay:3500,
        connectionTimeout:10000,
        debug:() => {},
        onConnect() {
            if (socket !== client || token() !== session) return;
            for (const [queue, type] of [['messages','message'], ['chat-events','read'], ['chat-errors','error']]) {
                socket.subscribe('/user/queue/' + queue, frame => {
                    if (socket !== client || token() !== session) return;
                    const data = JSON.parse(frame.body);
                    notify(type, data);
                    if (type === 'message' || type === 'read' && !data.type) updateBadge();
                });
            }
            setStatus('connected');
            updateBadge();
        },
        onWebSocketClose() {
            if (socket !== client) return;
            if (token() !== session) return disconnectChat();
            setStatus('reconnecting');
            // Revoked or expired JWTs must stop STOMP's automatic reconnect.
            if (globalThis.navigator?.onLine !== false) chatApi('account').catch(() => {});
        }
    });
    client = socket;
    socket.activate();
}

export function watchChatBadge(side) {
    connect();
    badgeSide = side;
    updateBadge();
}

export function observeChat(listener) {
    connect();
    listeners.add(listener);
    listener('connection', status);
    return () => listeners.delete(listener);
}

export function publishChat(action, data) {
    if (!client?.connected || session !== token()) throw new Error('Đang chờ kết nối. Hãy thử lại sau.');
    client.publish({destination:'/app/chat.' + action, body:JSON.stringify(data),
        headers:{'content-type':'application/json'}});
}

if (typeof window !== 'undefined') {
    window.addEventListener('pagehide', () => {
        const savedSide = badgeSide;
        disconnectChat();
        badgeSide = savedSide;
    });
    window.addEventListener('pageshow', event => {
        if (event.persisted && (badgeSide || listeners.size)) connect();
    });
}
