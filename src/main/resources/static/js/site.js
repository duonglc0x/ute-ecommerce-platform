import {cartCount, cartReady, wishlistReady, favorites, profile, clearSession} from './basket.js';
import {mountNotices} from './notifications.js';
import {watchChatBadge, disconnectChat} from './chat-socket.js';

let timer;
export function announce(message) {
    const notice = document.getElementById('ute-notice');
    if (!notice) return;
    clearTimeout(timer);
    notice.textContent = message;
    timer = setTimeout(() => notice.textContent = '', 4000);
}

function updateBasket() {
    const saved = favorites().length;
    document.getElementById('ute-saved').textContent = saved;
    document.getElementById('ute-saved').parentNode.setAttribute('aria-label','Yêu thích, ' + saved + ' sản phẩm');
    const count = cartCount();
    document.getElementById('ute-count').textContent = count;
    document.getElementById('ute-cart').setAttribute('aria-label','Giỏ hàng, ' + count + ' sản phẩm');
}

async function initHeader() {
    const path = location.pathname;
    document.querySelectorAll('.ute-primary a').forEach(link => {
        const href = link.getAttribute('href');
        const active = href === '/' ? path === '/' : path === href || path.startsWith(href + '/');
        if (active) link.setAttribute('aria-current', 'page');
        else link.removeAttribute('aria-current');
    });
    const warnings = [];
    window.addEventListener('basket-warning', event => {
        warnings.push(event.detail);
        announce(warnings.join(' '));
    });
    for (const ready of [cartReady, wishlistReady]) ready.catch(error => announce(error.message));
    updateBasket();
    window.addEventListener('basket-change', updateBasket);
    const token = sessionStorage.getItem('ute-access');
    if (!token) return;
    const headers = {Authorization:'Bearer ' + token};
    const logout = document.getElementById('ute-logout');
    logout.hidden = false;
    document.querySelectorAll('.ute-head [data-guest]').forEach(a => a.hidden = true);
    logout.onclick = async () => {
        logout.disabled = true;
        disconnectChat();
        let destination = '/';
        try {
            const response = await fetch('/api/auth/logout',{method:'POST',headers});
            if (!response.ok) throw new Error();
        } catch {
            sessionStorage.setItem('ute-auth-notice','Đã thoát tại đây. Chưa xác nhận được việc thu hồi phiên trên máy chủ.');
            destination = '/login';
        }
        clearSession();
        location.replace(destination);
    };
    const me = await profile;
    if (sessionStorage.getItem('ute-access') !== token) return;
    mountNotices();
    const side = me.roles.includes('CUSTOMER') ? 'CUSTOMER' : me.roles.includes('SELLER') ? 'SELLER' : null;
    if (side) {
        const inbox = document.getElementById('ute-inbox');
        inbox.hidden = false;
        if (side === 'SELLER') inbox.href = '/manage#messages';
        watchChatBadge(side);
        if (side === 'CUSTOMER' && (location.pathname === '/' || /^\/products(?:\/\d+)?$/.test(location.pathname))) {
            const style = document.createElement('link');
            style.rel = 'stylesheet';
            style.href = '/css/chat.css';
            document.head.append(style);
            const launcher = document.createElement('button');
            launcher.type = 'button';
            launcher.className = 'ute-chat-launch';
            launcher.setAttribute('aria-label','Mở trò chuyện nhanh');
            launcher.append(inbox.querySelector('svg').cloneNode(true));
            launcher.onclick = async () => {
                try {
                    const {openChatWidget} = await import('./chat.js');
                    if (sessionStorage.getItem('ute-access') === token) openChatWidget(me.id);
                } catch { location.assign(inbox.href); }
            };
            document.body.append(launcher);
        }
    }
    updateBasket();
    document.querySelectorAll('[data-ute-role]').forEach(a => {
        a.hidden = !a.dataset.uteRole.split(' ').some(role => me.roles.includes(role));
    });
    document.querySelectorAll('[data-sell]').forEach(a => {
        a.hidden = !me.roles.includes('CUSTOMER') || me.roles.includes('SELLER');
    });
    if (!me.roles.includes('CUSTOMER')) {
        document.querySelectorAll('.ac-menu a[href="/account/addresses"],.ac-menu a[href="/account/orders"]')
            .forEach(link => link.hidden = true);
        const admin = me.roles.includes('ADMIN');
        const manager = me.roles.includes('MANAGER');
        document.querySelectorAll('a[href="/account/orders"]').forEach(link => {
            if (link.matches('.ute-track')) link.hidden = true;
            if (link.hidden) return;
            link.href = admin ? '/admin/orders' : manager ? '/manager/orders' : '/manage#orders';
            const title = link.querySelector('strong') || link;
            title.textContent = manager ? 'Theo dõi đơn hàng' : 'Quản lý đơn hàng';
            const caption = link.querySelector('span');
            if (caption) caption.textContent = admin || manager ? 'Tra cứu đơn trên sàn' : 'Xử lý đơn của cửa hàng';
        });
    }
}

if (document.getElementById('ute-cart')) initHeader().catch(() => announce('Chưa tải được thông tin tài khoản.'));
