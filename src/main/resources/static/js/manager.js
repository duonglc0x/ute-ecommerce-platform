import {icon, mountDrawer, portalRequest, table} from './portal.js';
import {byId, esc, choices, money} from './manage-ui.js';
import {labels, label, pill, auditState, time, productState, detailButton, logo, timeline, showDetail} from './manager-details.js';

const section = location.pathname.split('/')[2] || 'dashboard';
const input = new URLSearchParams(location.search);
const page = /^\d{1,6}$/.test(input.get('page')) ? Number(input.get('page')) : 0;
const screens = {
    dashboard:['Tổng quan','dashboard','Theo dõi hoạt động trên sàn và xử lý hồ sơ mới.'],
    shops:['Quản lý cửa hàng','store','Xét duyệt hồ sơ, tạm ngưng hoặc khôi phục cửa hàng.'],
    products:['Duyệt sản phẩm','products','Kiểm tra nội dung, hình ảnh, giá và tồn kho của từng biến thể.'],
    reviews:['Kiểm duyệt đánh giá','reviews','Xem nhận xét của khách hàng và phản hồi của người bán.'],
    orders:['Đơn hàng','orders','Theo dõi tình trạng đơn hàng của từng cửa hàng.'],
    'audit-logs':['Nhật ký hoạt động','review','Tra cứu người thực hiện, thay đổi trạng thái và lý do.']
};
const url = key => key === 'dashboard' ? '/manager' : '/manager/' + key;
const view = byId('view');
const notice = byId('notice');
let admin = false;
let toastTimer;

function setup(user) {
    admin = user.roles.includes('ADMIN');
    if (!admin && !user.roles.includes('MANAGER')) throw new Error('Tài khoản chưa có quyền vận hành sàn.');
    const [title,,intro] = screens[section];
    document.title = title + ' | Trung tâm vận hành';
    byId('title').textContent = byId('trail').textContent = title;
    byId('intro').textContent = intro;
    byId('name').textContent = user.fullName;
    byId('avatar').textContent = user.fullName.trim().split(/\s+/).at(-1).slice(0,1).toUpperCase();
    byId('role').textContent = admin ? 'Quản trị viên' : 'Quản lý vận hành';
    byId('profile').hidden = false;
    byId('nav').innerHTML = Object.entries(screens).map(([key,[name,symbol]]) =>
        `<a href="${url(key)}" ${section === key ? 'aria-current="page"' : ''}>${icon(symbol)}${name}</a>`).join('')
        + `<a href="/account">${icon('users')}Thông tin tài khoản</a>`
        + (admin ? `<a href="/admin">${icon('attributes')}Trang quản trị</a>` : '');
    byId('logout').hidden = false;
    byId('logout').onclick = async () => {
        byId('logout').disabled = true;
        try { await portalRequest('auth/logout','POST'); }
        catch { sessionStorage.setItem('ute-auth-notice','Đã thoát tại đây. Chưa xác nhận được việc thu hồi phiên trên máy chủ.'); }
        sessionStorage.removeItem('ute-access');
        sessionStorage.removeItem('ute-user-id');
        sessionStorage.removeItem('ute-merge');
        location.replace('/login');
    };
    if (section === 'dashboard') byId('actions').innerHTML = `<a class="btn-link gold" href="/manager/shops?status=PENDING">${icon('review')}Xét duyệt cửa hàng</a>`;
}

function metrics(data) {
    const groups = {
        shops:[['Tất cả cửa hàng',data.totalShops],['Chờ duyệt',data.pendingShops,'PENDING'],
            ['Đang hoạt động',data.activeShops,'ACTIVE'],['Bị từ chối',data.rejectedShops,'REJECTED'],
            ['Tạm ngưng',data.suspendedShops,'SUSPENDED']],
        products:[['Tất cả sản phẩm',data.totalProducts],['Chờ duyệt',data.pendingProducts,'PENDING']],
        reviews:[['Đang hiển thị',data.visibleReviews,'VISIBLE'],['Đã ẩn',data.hiddenReviews,'HIDDEN']],
        orders:[['Đang xử lý',data.processingOrders,'PROCESSING']]
    };
    const link = (key,[text,count,status],main = false) => {
        const href = url(key) + (status ? '?status=' + status : '');
        const selected = section === key && (input.get('status') || '') === (status || '');
        return `<a href="${href}" data-status="${status || ''}" ${selected ? 'aria-current="true"' : ''}>
            <span>${main ? icon(screens[key][1]) : ''}${text}</span><b>${count.toLocaleString('vi-VN')}</b></a>`;
    };
    const stats = section === 'dashboard' ? [
        ...groups.shops.map(stat => link('shops',stat,true)),
        link('products',groups.products[0],true),
        link('products',['Sản phẩm chờ duyệt',data.pendingProducts,'PENDING'],true),
        link('reviews',['Đánh giá hiển thị',data.visibleReviews,'VISIBLE'],true),
        link('reviews',['Đánh giá đã ẩn',data.hiddenReviews,'HIDDEN'],true),
        link('orders',['Đơn đang xử lý',data.processingOrders,'PROCESSING'],true)
    ] : groups[section].map(stat => link(section,stat));
    return `<nav class="ops-stats" aria-label="Thống kê vận hành">${stats.join('')}</nav>`;
}

function dashboard(data) {
    function queue(type, heading, items, filter) {
        return `<article class="panel"><div class="between"><h2>${heading}</h2>
            <a class="link" href="${url(type)}${filter}">Xem tất cả</a></div>
            ${items.map(row => `<div class="rowline">
                ${type === 'shops' ? logo(row.logoUrl) : ''}
                <div><b>${esc(row.name)}</b><small>${esc(row.ownerName || row.shopName)} · #${row.id}</small></div>
                ${type === 'shops' ? pill(row.status) : ''}
                ${detailButton(type,row.id)}</div>`).join('') || '<p class="empty">Chưa có hồ sơ phù hợp.</p>'}</article>`;
    }
    return `${metrics(data)}<div class="ops-queues">
        ${queue('shops','Cửa hàng mới đăng ký',data.recentShops,'')}
        ${queue('products','Sản phẩm chờ duyệt',data.pendingItems,'?status=PENDING')}
        </div><article class="panel"><div class="between"><h2>Hoạt động gần nhất</h2>
        <a class="link" href="/manager/audit-logs">Xem nhật ký</a></div>${timeline(data.recentActivity)}</article>`;
}

const statusOptions = {
    shops:['PENDING','ACTIVE','REJECTED','SUSPENDED'],
    products:['PENDING','APPROVED','REJECTED','HIDDEN','DRAFT','INACTIVE'],
    reviews:['VISIBLE','HIDDEN'],
    orders:['PENDING','CONFIRMED','PROCESSING','SHIPPING','DELIVERED','COMPLETED','CANCELLED','RETURNED']
};
const hints = {shops:'Tên cửa hàng hoặc chủ cửa hàng', products:'Tên sản phẩm, cửa hàng hoặc SKU', reviews:'Sản phẩm, người đánh giá hoặc nội dung', orders:'Mã đơn hoặc tên cửa hàng'};
function dropdown(name,title,items) {
    return `<label>${title}<select name="${name}">${choices(items,input.get(name) || '')}</select></label>`;
}
function filters(categories) {
    let fields = '';
    if (section === 'audit-logs') {
        if (admin) fields += dropdown('scope','Phạm vi',[['','Vận hành'],['system','Toàn hệ thống']]);
        fields += dropdown('entityType','Đối tượng',[['','Tất cả'],['SHOP','Cửa hàng'],['PRODUCT','Sản phẩm'],['REVIEW','Đánh giá']])
            + `<label>Mã đối tượng<input type="number" min="1" name="entityId" value="${esc(input.get('entityId'))}"></label>`;
    } else {
        fields += `<label class="ops-query">Từ khóa<input type="search" name="q" maxlength="255" value="${esc(input.get('q'))}" placeholder="${hints[section]}"></label>`;
        fields += dropdown('status','Trạng thái',[['','Tất cả'],...statusOptions[section].map(value =>
            [value,value === 'PENDING' && section === 'orders' ? 'Chờ xác nhận' : labels[value]])]);
        if (section === 'shops') {
            fields += `<label>Đăng ký từ<input type="date" name="from" value="${esc(input.get('from'))}"></label>
                <label>Đến ngày<input type="date" name="to" value="${esc(input.get('to'))}"></label>`
                + dropdown('sort','Sắp xếp',[['newest','Mới nhất'],['oldest','Cũ nhất'],['name','Tên A – Z']]);
        }
        if (section === 'reviews' || section === 'products') {
            const selected = input.get('shopId');
            fields += `<label>Cửa hàng<input id="shop-id" name="shopId" list="shop-options" autocomplete="off"
                placeholder="Tìm tên hoặc mã" title="Nhập mã hoặc chọn cửa hàng theo tên" pattern="[1-9][0-9]*" maxlength="255"
                value="${esc(selected)}"><datalist id="shop-options"></datalist></label>`;
        }
        if (section === 'products') fields += dropdown('categoryId','Danh mục',[['','Tất cả'],...categories.map(c => [c.id,c.name])]);
        if (section === 'reviews') fields += dropdown('rating','Điểm',[['','Tất cả'],...[5,4,3,2,1].map(r => [r,r+' sao'])]);
    }
    return `<form class="filters" role="search">${fields}<button class="gold">${icon('search')}Lọc</button>
        <a class="link" href="${url(section)}">Đặt lại</a></form>`;
}

function wireFilters() {
    const form = view.querySelector('form');
    form.onsubmit = event => {
        event.preventDefault();
        const args = new URLSearchParams();
        for (const [key,value] of new FormData(form)) if (value.trim()) args.set(key,value.trim());
        location.assign(url(section) + '?' + args);
    };
    const shop = byId('shop-id');
    if (!shop) return;
    let timer;
    async function suggest() {
        const q = shop.value.trim();
        const options = byId('shop-options');
        try {
            const data = await portalRequest('manager/shops?' + new URLSearchParams({q}));
            if (q !== shop.value.trim() || !options.isConnected) return;
            options.replaceChildren(...data.items.map(item => new Option(item.name, item.id)));
            const match = data.items.find(item => String(item.id) === q);
            shop.title = match?.name || 'Nhập mã hoặc chọn cửa hàng theo tên';
        } catch { shop.title = 'Không tải được gợi ý. Vui lòng nhập mã cửa hàng.'; }
    }
    shop.oninput = () => { clearTimeout(timer); timer = setTimeout(suggest,250); };
    suggest();
}

function list(items) {
    switch (section) {
        case 'shops': return table(['Cửa hàng','Chủ cửa hàng','Ngày đăng ký','Sản phẩm','Trạng thái','Thao tác'],items.map(s => [
            `<div class="ops-name">${logo(s.logoUrl)}<div><b>${esc(s.name)}</b><small>#${s.id}</small></div></div>`,
            `${esc(s.ownerName)}<small>${esc(s.phone || s.ownerEmail)}</small>`, time(s.createdAt),s.productCount,pill(s.status),detailButton(section,s.id)]));
        case 'products': return table(['Sản phẩm','Cửa hàng','Danh mục','Cập nhật','Trạng thái','Thao tác'],items.map(p => [
            `<b>${esc(p.name)}</b><small>#${p.id}</small>`,esc(p.shopName),esc(p.categoryName),time(p.updatedAt),pill(productState(p)),detailButton(section,p.id)]));
        case 'reviews': return table(['Sản phẩm','Người đánh giá','Nhận xét','Ngày gửi','Trạng thái','Thao tác'],items.map(r => [
            `<b>${esc(r.productName)}</b><small>${esc(r.shopName)}</small>`,
            `${esc(r.reviewerName)}<small class="star">${r.rating} ★</small>`,
            `<div class="ops-excerpt">${esc(r.comment || '—')}</div>${r.images.length ? `<small>${r.images.length} ảnh</small>` : ''}
                ${r.sellerReply ? `<small class="ops-excerpt">Cửa hàng · ${esc(r.sellerReply)}</small>` : ''}`,
            time(r.createdAt),pill(r.status),detailButton(section,r.id)]));
        case 'orders': return table(['Mã đơn hàng','Mã đơn cửa hàng','Cửa hàng','Tổng tiền','Trạng thái','Ngày đặt'],items.map(o => [
            esc(o.orderCode),esc(o.shopOrderCode),esc(o.shopName),money(o.totalAmount),
            o.status === 'PENDING' ? '<span class="pill warn">Chờ xác nhận</span>' : pill(o.status),time(o.createdAt)]));
        case 'audit-logs': return table(['Thời gian','Người thực hiện','Thao tác','Đối tượng','Thay đổi','Lý do'],items.map(log => [
            time(log.createdAt),esc(log.actorName || 'Hệ thống'),label(log.action),
            label(log.entityType) + ' #' + esc(log.entityId),auditState(log,log.before) + ' → ' + auditState(log,log.after),esc(log.reason || '—')]));
    }
}

function pager(data) {
    function link(index,title) {
        const query = new URLSearchParams(input);
        query.set('page',index);
        return `<a class="btn-link" href="?${esc(query)}">${title}</a>`;
    }
    const pages = data.totalPages;
    return `<nav aria-label="Phân trang" class="pager"><span>${data.totalElements.toLocaleString('vi-VN')} kết quả
        ${pages ? ' · Trang ' + (page + 1) + '/' + pages : ''}</span><div class="tools">
        ${page ? link(page - 1,'Trước') : ''}${page + 1 < pages ? link(page + 1,'Sau') : ''}</div></nav>`;
}

async function load() {
    view.setAttribute('aria-busy','true');
    notice.textContent = 'Đang tải…';
    try {
        if (section === 'dashboard') {
            view.innerHTML = dashboard(await portalRequest('manager/dashboard'));
        } else {
            const audit = section === 'audit-logs';
            const system = audit && admin && input.get('scope') === 'system';
            const query = new URLSearchParams({page});
            const params = audit ? ['entityType','entityId'] : ['q','status','shopId','categoryId','rating','sort','from','to'];
            params.forEach(key => { if (input.get(key)) query.set(key,input.get(key)); });
            const [data,stats,options] = await Promise.all([
                portalRequest((system ? 'admin/' : 'manager/') + section + '?' + query),
                audit ? null : portalRequest('manager/dashboard'),
                section === 'products' ? portalRequest('catalog/options') : null
            ]);
            if (page && page >= data.totalPages) {
                input.set('page',Math.max(0,data.totalPages - 1));
                return location.replace('?' + input);
            }
            view.innerHTML = (stats ? metrics(stats) : '') + `<section class="panel">${filters(options?.categories)}
                ${list(data.items)}${pager(data)}</section>`;
            wireFilters();
        }
        notice.textContent = '';
    } catch (error) {
        failure(error);
    } finally {
        view.removeAttribute('aria-busy');
    }
}

function failure(error) {
    notice.textContent = error.message;
    view.innerHTML = `<div class="tools"><a class="btn-link" href="${url(section)}">Tải lại</a>
        <a class="btn-link" href="/account">Thông tin tài khoản</a></div>`;
}
function updated(message) {
    byId('ops-toast').textContent = message;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => byId('ops-toast').textContent = '',4000);
    load();
}

document.addEventListener('click', async event => {
    const button = event.target.closest('[data-detail]');
    if (!button || button.disabled || view.hasAttribute('aria-busy')) return;
    const group = button.closest('#fields') || view;
    const feedback = group === view ? notice : byId('form-error');
    group.querySelectorAll('[data-detail]').forEach(b => b.disabled = true);
    feedback.textContent = 'Đang tải…';
    try {
        await showDetail(button.dataset.detail,button.dataset.id,updated);
        feedback.textContent = '';
    } catch (error) {
        feedback.textContent = error.message;
    } finally {
        group.querySelectorAll('[data-detail]').forEach(b => b.disabled = false);
    }
});
document.addEventListener('error', event => {
    if (event.target instanceof HTMLImageElement) event.target.hidden = true;
},true);

for (const id of ['store','menu','logout']) byId(id).insertAdjacentHTML('afterbegin',icon(id));
mountDrawer();
try {
    setup(await portalRequest('account'));
    await load();
} catch (error) {
    failure(error);
}
