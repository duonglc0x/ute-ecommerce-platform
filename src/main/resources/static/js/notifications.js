import {icon} from './portal.js';
import {chatApi, observeNotices} from './chat-socket.js';

const target = /^\/(?:products(?:\/[0-9]+)?|promotions|shops\/[a-z0-9-]+|account\/orders(?:\/[0-9]+)?|seller\/register|manage#(?:shopProfile|products|orders|cancellations|shopReviews|inventory)|manager\/(?:shops|products|shipments|cancellations)|admin\/(?:orders(?:\/[0-9]+)?|audit-logs))$/;
export const validNoticeTarget = value => typeof value === 'string' && target.test(value);
export const noticeTime = value => {
    const [date, time] = value.split('T');
    return date.split('-').reverse().join('/') + ' ' + time.slice(0,5);
};
export const noticeTypes = {
    ORDER:'Đơn hàng', ORDER_CREATED:'Đơn mới', ORDER_CONFIRMED:'Xác nhận đơn', ORDER_PROCESSING:'Chuẩn bị hàng',
    ORDER_SHIPPED:'Bàn giao', SHIPMENT_OUT_FOR_DELIVERY:'Đang giao', SHIPMENT_FAILED:'Giao thất bại',
    ORDER_DELIVERED:'Đã giao', ORDER_COMPLETED:'Hoàn thành', ORDER_CANCELLED:'Đơn đã hủy',
    CANCELLATION_REQUESTED:'Yêu cầu hủy', CANCELLATION_APPROVED:'Chấp nhận hủy', CANCELLATION_REJECTED:'Từ chối hủy',
    COD_COLLECTED:'Thu COD', PAYMENT_SUCCESS:'Thanh toán VietQR', PAYMENT_REVIEW:'Đối soát', REFUND_REQUESTED:'Hoàn tiền',
    SHOP_REGISTERED:'Đăng ký cửa hàng', SHOP_RESUBMITTED:'Bổ sung hồ sơ', SHOP_APPROVED:'Duyệt cửa hàng',
    SHOP_REJECTED:'Từ chối hồ sơ', SHOP_SUSPENDED:'Tạm ngưng cửa hàng', SHOP_REACTIVATED:'Khôi phục cửa hàng',
    PRODUCT_PENDING:'Chờ duyệt sản phẩm', PRODUCT_APPROVED:'Duyệt sản phẩm', PRODUCT_REJECTED:'Từ chối sản phẩm',
    PRODUCT_HIDDEN:'Ẩn sản phẩm', PRODUCT_RESTORED:'Khôi phục sản phẩm', LOW_STOCK:'Tồn kho thấp',
    REVIEW_CREATED:'Đánh giá mới', REVIEW_REPLY:'Phản hồi đánh giá', USER_BANNED:'Khóa tài khoản',
    USER_UNBANNED:'Mở khóa tài khoản', MANAGER_GRANTED:'Cấp quyền quản lý', MANAGER_REVOKED:'Thu quyền quản lý',
    COMMISSION_CREATED:'Tạo hoa hồng', COMMISSION_UPDATED:'Sửa hoa hồng', COMMISSION_EXPIRED:'Kết thúc hoa hồng'
};
const symbols = {ORDER:'orders', SHIPMENT:'shipments', CANCELLATION:'cancellations', SHOP:'store', PRODUCT:'products',
    REVIEW:'reviews', LOW:'inventory', PAYMENT:'reports', COD:'reports', REFUND:'reports', COMMISSION:'reports',
    USER:'users', MANAGER:'users'};
export const signalChange = () => window.dispatchEvent(new Event('notices:change'));

function noticeButton(item, choose) {
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'ute-news-item' + (item.isRead ? '' : ' fresh');
    const symbol = item.type.split('_')[0];
    button.innerHTML = icon(Object.hasOwn(symbols,symbol) ? symbols[symbol] : 'alerts') +
        '<span><b></b><span></span><small></small></span>';
    button.querySelector('b').textContent = item.title;
    button.querySelector('span span').textContent = item.content;
    button.querySelector('small').textContent = noticeTime(item.createdAt) + (item.isRead ? ' · Đã đọc' : ' · Chưa đọc');
    button.onclick = () => choose(item, button);
    return button;
}

let dispose;
export function mountNotices() {
    dispose?.();
    const bell = document.querySelector('[data-notifications]');
    if (!bell) return;
    const controller = new AbortController();
    const {signal} = controller;
    const access = sessionStorage.getItem('ute-access');
    const active = () => !signal.aborted && access === sessionStorage.getItem('ute-access');
    const panel = document.createElement('section');
    panel.id = 'ute-news';
    panel.setAttribute('aria-label', 'Thông báo gần đây');
    panel.hidden = true;
    panel.innerHTML = '<div class="ute-news-tools"><b>Thông báo</b><button type="button" disabled>Đánh dấu tất cả đã đọc</button></div>'
        + '<div class="ute-news-list">Đang tải…</div><a href="/account/notifications">Xem tất cả thông báo</a>';
    const toast = document.createElement('div');
    toast.className = 'ute-news-toast';
    toast.setAttribute('role','status');
    document.body.append(panel, toast);
    const list = panel.querySelector('.ute-news-list');
    const readAll = panel.querySelector('button');
    bell.innerHTML = icon('alerts') + '<b hidden></b>';
    bell.hidden = false;
    bell.setAttribute('aria-controls', panel.id);
    bell.setAttribute('aria-expanded','false');
    const badge = bell.querySelector('b');
    const seen = new Set();
    let timer, request = 0;

    function show(text) {
        clearTimeout(timer);
        toast.textContent = text;
        timer = setTimeout(() => toast.textContent = '', 4200);
    }
    function close() {
        panel.hidden = true;
        bell.setAttribute('aria-expanded','false');
    }
    function unread(n) {
        readAll.disabled = !n;
        badge.hidden = !n;
        badge.textContent = n > 99 ? '99+' : String(n);
        bell.setAttribute('aria-label', 'Thông báo, ' + n + ' chưa đọc');
        const menu = document.getElementById('unread');
        if (menu) {
            menu.hidden = !n;
            menu.textContent = String(n);
        }
    }
    async function choose(item, button) {
        button.disabled = true;
        try {
            if (!item?.isRead) await chatApi('notifications' + (item ? '/' + item.id + '/read' : '/read-all'), {method:'PUT'});
            if (!active()) return;
            signalChange();
            if (item && validNoticeTarget(item.targetUrl)) {
                close();
                location.assign(item.targetUrl);
            }
        } catch (error) {
            if (active()) show(error.message);
        } finally {
            button.disabled = false;
        }
    }
    async function sync() {
        const version = ++request;
        try {
            const data = await chatApi('notifications', {signal});
            if (!active() || version !== request) return;
            unread(data.unread);
            list.replaceChildren(...data.items.map(item => noticeButton(item, choose)));
            if (!data.items.length) list.textContent = 'Chưa có thông báo.';
        } catch {
            if (active() && version === request) list.textContent = 'Không tải được thông báo. Vui lòng thử lại.';
        }
    }
    function position() {
        if (panel.hidden) return;
        const box = bell.getBoundingClientRect();
        const top = Math.max(8, Math.min(box.bottom + 8, innerHeight / 2));
        panel.style.top = top + 'px';
        panel.style.maxHeight = (innerHeight - top - 12) + 'px';
        panel.style.right = Math.max(8, Math.min(innerWidth - box.right,innerWidth - panel.offsetWidth - 8)) + 'px';
    }
    bell.onclick = event => {
        event.preventDefault();
        if (!panel.hidden) return close();
        panel.hidden = false;
        bell.setAttribute('aria-expanded','true');
        position();
        sync();
        panel.querySelector('a').focus({preventScroll:true});
    };
    readAll.onclick = () => choose(null, readAll);
    document.addEventListener('click', event => {
        if (!panel.contains(event.target) && !bell.contains(event.target)) close();
    }, {signal});
    document.addEventListener('keydown', event => {
        if (!panel.hidden && event.key === 'Escape') { close(); bell.focus(); }
    }, {signal});
    window.addEventListener('resize', position, {signal});
    window.addEventListener('scroll', position, {signal});
    window.addEventListener('notices:change', sync, {signal});
    const unsubscribe = observeNotices((type, data) => {
        if (type === 'connection') {
            if (data === 'connected') {
                bell.hidden = false;
                signalChange();
            }
            if (data === 'expired' || data === 'offline' && globalThis.StompJs) {
                ++request;
                close();
                unread(0);
                bell.hidden = true;
                list.replaceChildren();
                show('');
                seen.clear();
            }
            return;
        }
        if (!active() || seen.has(data.id)) return;
        seen.add(data.id);
        if (seen.size > 200) seen.delete(seen.values().next().value);
        show(data.title);
        signalChange();
    });
    dispose = () => {
        controller.abort();
        clearTimeout(timer);
        unsubscribe();
        panel.remove();
        toast.remove();
        bell.onclick = null;
    };
    sync();
}
