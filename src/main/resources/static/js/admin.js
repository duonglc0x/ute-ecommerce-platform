import {formatTime as time, formatDate as date} from './date-time.js';
import {clearAccountStorage} from './session.js';
import {dashboard} from './dashboard.js';
import {mountNotices} from './notifications.js';
import {disconnectChat} from './chat-socket.js';
import {icon, consoleLinks, mountDrawer, table} from './portal.js';

const el = id => document.getElementById(id);
const escapeText = value => String(value ?? '').replace(/[&<>"']/g, c => ({
    '&':'&amp;', '<':'&lt;', '>':'&gt;', '"':'&quot;', "'":'&#39;'
})[c]);
const count = value => value.toLocaleString('vi-VN');
const money = value => count(value) + ' ₫';
const empty = message => `<p class="empty">${escapeText(message)}</p>`;
const labels = {
    ACTIVE:'Hoạt động', INACTIVE:'Tạm ngừng', PENDING:'Đang chờ', BANNED:'Đã khóa', VISIBLE:'Đã hiện',
    HIDDEN:'Đã ẩn', PAID:'Đã thanh toán', SUCCESS:'Đã thanh toán', FAILED:'Thất bại', CANCELLED:'Đã hủy',
    UNPAID:'Chưa thanh toán', REFUNDED:'Đã hoàn tiền', PARTIALLY_REFUNDED:'Hoàn một phần', COMPLETED:'Hoàn thành',
    PROCESSING:'Đang xử lý', SHIPPING:'Đang giao', DELIVERED:'Đã giao', CONFIRMED:'Đã xác nhận', RETURNED:'Đã trả',
    UPCOMING:'Sắp tới', EXPIRED:'Đã kết thúc', CUSTOMER:'Khách hàng', ADMIN:'Quản trị', SELLER:'Người bán', MANAGER:'Quản lý vận hành'
};
function pill(key) {
    const tone = ['ACTIVE','VISIBLE','PAID','SUCCESS','COMPLETED','DELIVERED'].includes(key) ? 'ok'
        : ['PENDING','UPCOMING','PROCESSING','UNPAID'].includes(key) ? 'warn'
        : ['BANNED','FAILED','CANCELLED','HIDDEN'].includes(key) ? 'bad' : '';
    return `<span class="pill ${tone}">${escapeText(Object.hasOwn(labels,key) ? labels[key] : key)}</span>`;
}
const [, , route, detail] = location.pathname.split('/');
const section = route || 'dashboard';
const input = new URLSearchParams(location.search);
const term = (input.get('q') || '').slice(0,255);
const page = /^\d{1,6}$/.test(input.get('page')) ? Number(input.get('page')) : 0;
const year = Number(input.get('year')) || new Date().getFullYear();
const titles = {
    dashboard:['Tổng quan','Hiệu suất kinh doanh và hoạt động của sàn UTECommerce.'],
    orders:['Quản lý đơn hàng','Tra cứu đơn hàng, thanh toán và trạng thái giao hàng của từng cửa hàng.'],
    users:['Quản lý người dùng','Theo dõi vai trò và trạng thái tài khoản trên hệ thống.'],
    promotions:['Khuyến mãi & voucher','Theo dõi điều kiện áp dụng và lượt sử dụng mã giảm giá.'],
    reviews:['Quản lý đánh giá','Theo dõi phản hồi của khách hàng về sản phẩm.'],
    reports:['Báo cáo & thống kê','Số liệu tổng hợp theo năm đặt đơn của các đơn shop đã hoàn thành.'],
    banners:['Banner trang chủ','Quản lý hình ảnh và lịch hiển thị trên trang chủ.'],
    commissions:['Cấu hình hoa hồng','Quản lý tỷ lệ áp dụng khi đặt đơn. Thời gian theo giờ Việt Nam.'],
    'audit-logs':['Nhật ký hệ thống','Tra cứu người thực hiện, lý do và các thay đổi đã ghi nhận.'],
    chat:['Chat hỗ trợ','Các cuộc trò chuyện bạn tham gia.']
};
const access = sessionStorage.getItem('ute-access');
let me;

function login() {
    location.replace('/login?next=' + encodeURIComponent(location.pathname + location.search));
}

async function api(path, method = 'GET') {
    const response = await fetch('/api/' + path, {method,headers:{Authorization:'Bearer ' + access}});
    if (response.status === 401) {
        clearAccountStorage();
        login();
    }
    if (!response.ok) throw new Error(response.status === 403 ? 'Tài khoản chưa có quyền quản trị.'
        : response.status === 404 ? 'Không tìm thấy dữ liệu.' : 'Không thể tải dữ liệu. Vui lòng thử lại.');
    return response.status === 204 || method === 'POST' ? null : response.json();
}
const get = (path, query) => api('admin/console/' + path + (query ? '?' + new URLSearchParams(query) : ''));

function setup() {
    mountNotices();
    el('nav').innerHTML = consoleLinks(me.roles).map(([key,title,url]) => `<a href="${url}" ${key === section && url.startsWith('/admin') ? 'aria-current="page"' : ''}>${icon(key)}${title}</a>`).join('');
    el('profile').hidden = false;
    el('profile').setAttribute('aria-label','Hồ sơ ' + me.fullName);
    el('name').textContent = me.fullName;
    el('avatar').textContent = me.fullName.trim().split(/\s+/).at(-1).slice(0,1).toUpperCase();
    el('logout').hidden = false;
    el('logout').onclick = async () => {
        disconnectChat();
        try { await api('auth/logout','POST'); }
        catch { sessionStorage.setItem('ute-auth-notice','Đã thoát tại đây. Chưa xác nhận được việc thu hồi phiên trên máy chủ.'); }
        clearAccountStorage();
        location.replace('/login');
    };
}
for (const id of ['store','menu','logout']) el(id).insertAdjacentHTML('afterbegin',icon(id));
el('search').querySelector('button').innerHTML = icon('search');
mountDrawer();

function filter(hint, key, keys = []) {
    const select = keys.length ? `<select aria-label="Bộ lọc" name="${key}"><option value="">Tất cả</option>
        ${keys.map(k => `<option value="${k}" ${input.get(key) === String(k) ? 'selected' : ''}>${labels[k] || k + ' sao'}</option>`).join('')}</select>` : '';
    return `<form class="filters" role="search"><input name="q" aria-label="${hint}" type="search" maxlength="255"
        value="${escapeText(term)}" placeholder="${hint}">${select}<button class="gold">${icon('search')}Tìm kiếm</button></form>`;
}
function pager(data) {
    if (!data.hasNext && page === 0) return '';
    const pageUrl = i => {
        const args = new URLSearchParams(input);
        args.set('page',i);
        return '?' + escapeText(args.toString());
    };
    return `<nav aria-label="Phân trang" class="pager"><span>Trang ${page+1}</span><div class="tools">
        ${page ? `<a class="btn-link" href="${pageUrl(page-1)}">Trước</a>` : ''}
        ${data.hasNext ? `<a class="btn-link" href="${pageUrl(page+1)}">Sau</a>` : ''}</div></nav>`;
}
function stats(values) {
    return `<div class="stats">${values.map(([title,value,key]) => `<article class="stat">
        <div class="between"><span>${title}</span><span class="symbol">${icon(key)}</span></div><strong>${value}</strong></article>`).join('')}</div>`;
}
const line = (title, value) => `<div class="rowline"><span>${title}</span><b>${value}</b></div>`;
const printButton = `<button type="button" id="print">${icon('print')}In / PDF</button>`;

function orderTable(items) {
    return table(['Mã đơn','Người nhận','Ngày đặt','Tổng tiền','Thanh toán','Thao tác'],items.map(r => [
        '<b>#' + escapeText(r.code) + '</b>', escapeText(r.name) + '<small>' + escapeText(r.phone) + '</small>',
        time(r.createdAt), money(r.total), pill(r.payment) + '<small>' + escapeText(r.method) + '</small>',
        `<a href="/admin/orders/${r.id}">Xem chi tiết</a>`
    ]));
}

async function summary() {
    const data = await get('summary',{year});
    const total = data.months.reduce((n,m) => n + m.total,0);
    const orders = data.months.reduce((n,m) => n + m.orders,0);
    const max = Math.max(1,...data.months.map(m => m.total));
    const months = Array.from({length:12},(_,i) => data.months.find(m => m.month === i+1) || {month:i+1,orders:0,total:0});
    const period = `<form class="tools"><input aria-label="Năm báo cáo" name="year" type="number" min="2000" max="9998" required value="${data.year}"><button>Xem</button></form>`;
    el('actions').innerHTML = period + printButton;
    const cards = [
        ['Giá trị đơn hoàn thành',money(total),'reports'],['Đơn shop hoàn thành',count(orders),'orders'],
        ['Giá trị đơn trung bình',orders ? money(Math.round(total/orders)) : '—','promotions'],
        ['Tháng có đơn',count(data.months.length),'dashboard']
    ];
    const graph = `<article class="panel"><h2>Giá trị đơn theo tháng</h2><p>Đơn shop đã hoàn thành · Năm ${data.year}</p>
        <div class="chart">${months.map(m => {
            const text = money(m.total) + ' · ' + count(m.orders) + ' đơn';
            return `<div class="month" tabindex="0" aria-label="Tháng ${m.month}, ${text}">
                <span class="tip">${text}</span><span class="bar" style="height:${m.total/max*87}%"></span>T${m.month}</div>`;
        }).join('')}</div></article>`;
    const ranking = `<article class="panel"><h2>Sản phẩm bán chạy</h2>${data.products.length ?
        data.products.map(p => `<div class="rowline"><div>${escapeText(p.name)}<small>${count(p.units)} sản phẩm</small></div><b>${money(p.total)}</b></div>`).join('')
        : empty('Chưa có sản phẩm trong đơn hoàn thành.')}</article>`;
    const bottom = `<article class="panel"><h2>Hiệu suất theo danh mục</h2><p>Tổng tiền hàng trước phí vận chuyển và giảm giá của đơn.</p>
        ${table(['Danh mục','Số lượng bán','Tiền hàng'],data.categories.map(c => [escapeText(c.name),count(c.units),money(c.total)]))}</article>
        <article class="panel"><h2>Thống kê theo tháng</h2>${table(['Tháng','Số đơn shop hoàn thành','Giá trị đơn'],months.map(m => [m.month,count(m.orders),money(m.total)]))}</article>`;
    return stats(cards) + `<div class="split">${graph}${ranking}</div>${bottom}`;
}

async function orderDetail() {
    const data = await get('orders/' + detail);
    const order = data.order;
    el('title').textContent = 'Đơn hàng #' + order.code;
    el('intro').textContent = 'Ngày đặt · ' + time(order.createdAt);
    el('actions').innerHTML = '<a href="/admin/orders" class="btn-link">← Đơn hàng</a>' + printButton;
    return `<div class="split"><div class="stack"><article class="panel">
        <h2>Sản phẩm trong đơn (${data.lines.length})</h2>
        ${table(['Sản phẩm','Đơn shop','Đơn giá','Số lượng','Thành tiền'],data.lines.map(l => [
            `<b>${escapeText(l.name)}</b><small>${escapeText([l.variant,l.sku].filter(Boolean).join(' · '))}</small>`,
            escapeText(l.code),money(l.price),l.quantity,money(l.total)
        ]))}
        </article><article class="panel"><h2>Tổng kết thanh toán</h2>
            ${line('Tạm tính',money(data.subtotal))}${line('Phí vận chuyển',money(data.shipping))}
            ${line('Giảm giá',money(data.discount))}${line('Tổng cộng',money(order.total))}
        </article><article class="panel"><h2>Lịch sử xử lý đơn</h2>
            ${data.history.length ? data.history.map(event => `<div class="rowline">
            <div>${pill(event.status)} ${escapeText(event.code)}<p>${escapeText(event.note)}</p></div>
            <small>${time(event.createdAt)}</small></div>`).join('') : empty('Chưa có lịch sử xử lý.')}
        </article></div>
        <div class="stack"><article class="panel"><h2>Người nhận</h2>
            <b>${escapeText(order.name)}</b><p>${escapeText(order.phone)}</p><p>${escapeText(data.address)}</p></article>
            <article class="panel"><h2>Thanh toán</h2>${escapeText(order.method)} ${pill(order.payment)}</article>
            <article class="panel"><h2>Vận chuyển</h2>${data.shipments.length ? data.shipments.map(s => `<div class="rowline">
                <div><b>${escapeText(s.shop)}</b><small>${escapeText(s.code)}</small>
                <p>${escapeText([s.carrier,s.tracking].filter(Boolean).join(' · '))}</p></div>${pill(s.status)}</div>`).join('')
                : empty('Chưa có đơn theo cửa hàng.')}</article>
        </div></div>`;
}

async function orders() {
    if (detail) return orderDetail();
    const tab = input.get('view');
    const navigation = '<nav class="tools" aria-label="Tra cứu đơn hàng">' +
        [['orders','Đơn hàng'],['payments','Thanh toán'],['events','Đối soát Casso']].map(([key,name]) =>
            `<a class="btn-link" href="/admin/orders?view=${key}" ${key === (tab || 'orders') ? 'aria-current="page"' : ''}>${name}</a>`
        ).join('') + '</nav>';
    if (tab === 'payments' || tab === 'events') return navigation + await paymentTable(tab === 'events');
    const data = await get('orders',{q:term, payment:input.get('payment') || '', page});
    return navigation + `<section class="panel">${filter('Mã đơn, người nhận, số điện thoại','payment',
        ['PENDING','PAID','SUCCESS','FAILED','CANCELLED','REFUNDED','PARTIALLY_REFUNDED'])}
        ${orderTable(data.items)}${pager(data)}</section>`;
}

async function paymentTable(events) {
    const path = events ? 'admin/payments/casso-events' : 'admin/payments';
    const data = await api(path + '?page=' + page);
    const outcomes = {
        SUCCESS:'Đã ghi nhận', WRONG_AMOUNT:'Sai số tiền', WRONG_ACCOUNT:'Sai tài khoản',
        LATE:'Quá hạn', CLOSED:'Phiên đã đóng', UNKNOWN_CODE:'Không tìm thấy mã',
        UNKNOWN_SESSION:'Không tìm thấy phiên', WRONG_PROVIDER:'Sai nhà cung cấp',
        ORDER_CHANGED:'Đơn đã thay đổi', INVALID_AMOUNT:'Số tiền không hợp lệ',
        NOT_CREDIT:'Không phải tiền vào', MISSING_ACCOUNT:'Thiếu tài khoản',
        INVALID_DESCRIPTION:'Nội dung không hợp lệ', RECEIVED:'Đã tiếp nhận'
    };
    const headers = events
        ? ['Giao dịch Casso','Mã thanh toán','Số tiền','Tiếp nhận','Kết quả']
        : ['Đơn hàng','Mã thanh toán','Phương thức','Số tiền','Thanh toán lúc','Trạng thái'];
    const rows = data.items.map(row => events ? [
        escapeText(row.providerTransactionId), escapeText(row.paymentCode || '—'),
        row.amount == null ? '—' : money(row.amount), time(row.receivedAt + 'Z'),
        escapeText(outcomes[row.outcome] || row.outcome)
    ] : [
        `<a href="/admin/orders/${row.orderId}">${escapeText(row.orderCode)}</a>`,
        escapeText(row.paymentCode || '—'), escapeText(row.method), money(row.amount),
        row.paidAt ? time(row.paidAt + 'Z') : '—', pill(row.status)
    ]);
    return `<section class="panel"><h2>${events ? 'Đối soát Casso' : 'Giao dịch thanh toán'}</h2>
        ${table(headers,rows)}${pager({hasNext:page+1 < data.totalPages})}</section>`;
}

async function users() {
    const { userDirectory } = await import('./admin-users.js');
    return userDirectory({me, input, term, page, stats, pill, pager, labels, count});
}

async function promotions() {
    const data = await get('promotions',{q:term,page});
    const rows = data.items.map(v => {
        const state = v.status !== 'ACTIVE' ? v.status : new Date(v.start + 'Z') > new Date() ? 'UPCOMING'
            : new Date(v.end + 'Z') <= new Date() ? 'EXPIRED' : 'ACTIVE';
        return [
            `<b>${escapeText(v.code)}</b><small>${escapeText(v.shop || 'Toàn sàn')}</small>`,
            escapeText(v.name), (v.type === 'PERCENT' ? count(v.amount) + '%' : money(v.amount))
                + (v.maximum == null ? '' : `<small>Tối đa ${money(v.maximum)}</small>`),
            money(v.minimum),count(v.uses) + ' / ' + (v.limit ?? '∞'),
            date(v.start + 'Z') + '<small>đến ' + date(v.end + 'Z') + '</small>',pill(state)
        ];
    });
    return `<section class="panel"><a href="/manage#vouchers" class="d-inline-block mb-3 fw-semibold">Quản lý mã giảm giá toàn sàn →</a>
        ${filter('Mã voucher hoặc tên chương trình')}
        ${table(['Mã voucher','Chương trình','Mức giảm','Đơn tối thiểu','Lượt dùng','Thời gian','Trạng thái'],rows)}
        ${pager(data)}</section>`;
}

async function reviews() {
    el('actions').innerHTML = '<a href="/manager/reviews" class="btn-link gold">Kiểm duyệt đánh giá</a>';
    const data = await get('reviews',{q:term, rating:input.get('rating') || 0,page});
    const n = data.distribution.reduce((t,r) => t+r.count,0);
    const points = data.distribution.reduce((t,r) => t + r.count*r.rating,0);
    const rows = data.results.items.map(r => [escapeText(r.product),escapeText(r.customer),
        `<span class="star">${r.rating} ★</span>`,escapeText(r.comment || '—')
            + (r.reply ? `<p>Phản hồi của shop · ${escapeText(r.reply)}</p>` : ''),date(r.createdAt),pill(r.status)]);
    return `<div class="split"><article class="panel">
        <h2>Điểm đánh giá trung bình</h2><h1 class="star">${n ? count(Math.round(points/n*10)/10) : '—'} / 5</h1>
        <p>Tổng số đánh giá · ${count(n)} lượt</p></article>
        <article class="panel"><h2>Phân bổ theo số sao</h2>${[5,4,3,2,1].map(k => {
            const amount = data.distribution.find(r => r.rating === k)?.count || 0;
            return `<div class="rating"><span class="star">${k} ★</span>
                <progress max="${n || 1}" value="${amount}" aria-label="${k} sao"></progress>${count(amount)}</div>`;
        }).join('')}</article></div>
        <article class="panel">${filter('Sản phẩm, khách hàng hoặc nội dung','rating',[5,4,3,2,1])}
            ${table(['Sản phẩm','Khách hàng','Điểm','Bình luận','Ngày gửi','Trạng thái'],rows)}
            ${pager(data.results)}</article>`;
}

async function chat() {
    const data = await get('chat',{q:term,page});
    const list = data.items.map(r => `<button class="thread" data-chat="${r.id}">
        ${escapeText(r.customer)}<small>${escapeText(r.shop)} · ${time(r.updatedAt)}</small></button>`).join('');
    return `<div class="split chat"><section class="panel"><h2>Hội thoại</h2>
        ${filter('Tên khách hoặc cửa hàng')}${list || empty('Không có hội thoại phù hợp.') }${pager(data)}</section>
        <section class="panel" id="discussion" aria-live="polite">${empty(list ? 'Chọn một hội thoại để xem tin nhắn.' : 'Chưa có tin nhắn.')}</section></div>`;
}

let sequence = 0;
async function conversation(id, index) {
    const current = ++sequence;
    const target = el('discussion');
    for (const button of document.querySelectorAll('[data-chat]')) {
        if (button.dataset.chat === id) button.setAttribute('aria-current','true');
        else button.removeAttribute('aria-current');
    }
    target.textContent = 'Đang tải…';
    try {
        const data = await get('chat/' + id,{page:index});
        if (current !== sequence) return;
        const bubbles = data.items.reverse().map(m => `<div class="bubble ${m.mine ? 'mine' : ''}"><b>${escapeText(m.sender)}</b><br>${escapeText(m.content || m.type)}<small>${time(m.createdAt)}</small></div>`).join('');
        target.innerHTML = `<div class="between"><h2>Tin nhắn</h2><div class="tools">
            ${data.hasNext ? `<button data-chat="${id}" data-index="${index+1}">Cũ hơn</button>` : ''}
            ${index ? `<button data-chat="${id}" data-index="${index-1}">Mới hơn</button>` : ''}
            </div></div><div class="bubbles">${bubbles || empty('Chưa có tin nhắn.')}</div>`;
        target.scrollIntoView({block:'nearest'});
    } catch (error) {
        if (current === sequence) target.textContent = error.message;
    }
}

async function init() {
    if (!access) return login();
    me = await api('account');
    if (!me.roles.includes('ADMIN')) throw new Error('Tài khoản chưa có quyền quản trị.');
    setup();
    const [title,intro] = titles[section];
    el('title').textContent = title;
    el('intro').textContent = intro;
    if (section === 'dashboard') dashboard(el('view'), 'admin');
    else if (section === 'banners') {
        const {showBanners} = await import('./admin-banners.js');
        await showBanners(el('view'));
    } else if (['commissions','audit-logs'].includes(section)) {
        const {adminOperations} = await import('./admin-operations.js');
        await adminOperations(el('view'), section);
    } else {
        const pages = {reports:summary,orders,promotions,reviews,users,chat};
        el('view').innerHTML = await pages[section]();
    }
    el('notice').textContent = '';
    document.title = el('title').textContent + ' | Quản trị UTECommerce';
    if (el('print')) el('print').onclick = () => window.print();
    if (section === 'chat') {
        el('view').onclick = event => {
            const button = event.target.closest('[data-chat]');
            if (button) conversation(button.dataset.chat, Number(button.dataset.index || 0));
        };
    }
}
init().catch(error => {
    el('notice').setAttribute('role','alert');
    el('notice').textContent = error.message;
    el('view').innerHTML = '<div class="tools"><a href="/account" class="btn-link">Tài khoản</a><a href="/products" class="btn-link">Xem sản phẩm</a></div>';
});
