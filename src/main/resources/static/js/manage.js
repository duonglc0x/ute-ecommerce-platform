import {formatTime} from './date-time.js';
import {clearAccountStorage} from './session.js';
import {dashboard} from './dashboard.js';
import {mountNotices} from './notifications.js';
import {icon, consoleLinks} from './portal.js';
import {showOrders} from './manage-orders.js';
import {showShop} from './shop-form.js';
import {showSellerReviews} from './reviews.js';
import {watchChatBadge, mountChat, disconnectChat} from './chat.js';
import {byId, esc, money, number, image, field, area, choices, select,
    titleFields, autoSlug, modal, button} from './manage-ui.js';
import {editProduct, reviewProduct} from './product-editor.js';

import {voucherActions, voucherCells} from './manage-vouchers.js';

const screens = {
    dashboard:['Tổng quan cửa hàng','Theo dõi doanh thu dự kiến, đơn hàng và tồn kho.',null,'SELLER'],
    products: ['Sản phẩm', 'Quản lý sản phẩm và biến thể của cửa hàng.', 'Thêm sản phẩm', 'SELLER'],
    orders: ['Quản lý đơn hàng','Xác nhận, chuẩn bị và bàn giao đơn của cửa hàng.',null,'SELLER'],
    cancellations: ['Yêu cầu hủy đơn','Xem lý do hủy và phản hồi yêu cầu của khách.',null,'SELLER'],
    shopProfile: ['Thông tin cửa hàng', 'Quản lý hồ sơ, hình ảnh và tài khoản ngân hàng của cửa hàng.', null, 'SELLER'],
    shopReviews: ['Đánh giá sản phẩm', 'Xem nhận xét và phản hồi khách đã mua hàng.', null, 'SELLER'],
    messages: ['Tin nhắn khách hàng', 'Trò chuyện trực tiếp với khách hàng của cửa hàng.', null, 'SELLER'],
    inventory: ['Tồn kho', 'Theo dõi số lượng khả dụng và lịch sử nhập xuất theo SKU.', null, 'SELLER'],
    categories: ['Danh mục', 'Sắp xếp danh mục theo cấp và quản lý hiển thị trên sàn.', 'Thêm danh mục', 'ADMIN'],
    brands: ['Thương hiệu', 'Quản lý tên, hình ảnh và trạng thái thương hiệu.', 'Thêm thương hiệu', 'ADMIN'],
    attributes: ['Thuộc tính', 'Thiết lập các lựa chọn cho biến thể sản phẩm.', 'Thêm thuộc tính', 'ADMIN'],
    vouchers: ['Mã giảm giá toàn sàn','Tạo chương trình ưu đãi do sàn tài trợ.', 'Tạo mã giảm giá', 'ADMIN'],
    shopVouchers: ['Mã giảm giá cửa hàng','Quản lý ưu đãi cho sản phẩm của cửa hàng.', 'Tạo mã giảm giá', 'SELLER'],
    review: ['Duyệt sản phẩm', 'Kiểm tra nội dung trước khi sản phẩm xuất hiện trên sàn.', null, 'ADMIN']
};
const states = {
    ACTIVE:['Hoạt động','ok'], INACTIVE:['Tạm ẩn',''], DRAFT:['Bản nháp',''],
    PENDING:['Chờ duyệt','warn'], APPROVED:['Đã duyệt','ok'], REJECTED:['Từ chối','bad']
};
const filters = byId('filters');
const results = byId('results');
const login = byId('login');
const voucherTab = key => key === 'vouchers' || key === 'shopVouchers';
const urls = { vouchers:'/admin/vouchers', shopVouchers:'/seller/vouchers',
    products:'/seller/products', review:'/admin/products', inventory:'/seller/inventory' };
let token = sessionStorage.getItem('ute-access');
let current, page, data, records;
let revision = 0;
let leaveChat;

function signOut(message = '') {
    leaveChat?.();
    leaveChat = null;
    disconnectChat();
    ++revision;
    token = null;
    clearAccountStorage();
    byId('editor').close();
    byId('workspace').hidden = true;
    byId('welcome').hidden = false;
    byId('login-error').textContent = message;
    results.replaceChildren();
    byId('fields').replaceChildren();
    login.reset();
}

async function api(path, method = 'GET', body) {
    const headers = {};
    if (token) headers.Authorization = 'Bearer ' + token;
    if (body) headers['Content-Type'] = 'application/json';
    const response = await fetch('/api' + path, {method, headers, body:JSON.stringify(body)});
    if (response.status === 401 && token) {
        signOut('Phiên đã hết hạn. Vui lòng đăng nhập lại.');
        throw new Error('Phiên đã hết hạn.');
    }
    const result = await response.json().catch(() => null);
    if (!response.ok) {
        if (path === '/auth/login') throw new Error('Kiểm tra lại email, mật khẩu và trạng thái tài khoản.');
        const error = new Error(result?.message || 'Không thể thực hiện yêu cầu. Vui lòng thử lại.');
        error.status = response.status;
        throw error;
    }
    return result;
}

async function enter() {
    const account = await api('/account');
    const sections = Object.keys(screens).filter(key => account.roles.includes(screens[key][3]));
    sessionStorage.setItem('ute-user-id',String(account.id));
    if (!sections.length) return location.replace(account.roles.includes('MANAGER') ? '/manager' : '/account');
    mountNotices();
    byId('store').innerHTML = icon('store');
    byId('portal').textContent = account.roles.includes('ADMIN') ? 'Quản trị sàn' : 'Kênh người bán';
    byId('person').textContent = account.fullName;
    byId('avatar').textContent = account.fullName.trim().split(/\s+/).at(-1)[0]?.toUpperCase() || 'U';
    byId('roles').textContent = [account.roles.includes('SELLER') && 'Người bán', account.roles.includes('ADMIN') && 'Quản trị viên'].filter(Boolean).join(' · ');
    byId('menu').innerHTML = consoleLinks(account.roles).map(([key,label,url]) => sections.includes(key) && url.startsWith('/manage#')
        ? `<button data-tab="${key}">${icon(key)}${label}</button>`
        : `<a href="${url}">${icon(key)}${label}</a>`).join('');
    if (account.roles.includes('SELLER')) {
        byId('menu').querySelector('[data-tab="messages"]').insertAdjacentHTML('beforeend',
            '<span class="badge text-bg-danger" data-chat-unread hidden></span>');
        watchChatBadge('SELLER');
    }
    window.onhashchange = () => {
        const key = location.hash.slice(1);
        if (token && sections.includes(key) && key !== current) openScreen(key);
    };
    byId('welcome').hidden = true;
    byId('workspace').hidden = false;
    openScreen(sections.includes(location.hash.slice(1)) ? location.hash.slice(1) : sections[0]);
}

login.onsubmit = async event => {
    event.preventDefault();
    const submit = login.querySelector('button');
    submit.disabled = true;
    try {
        const auth = await api('/auth/login','POST',Object.fromEntries(new FormData(login)));
        login.reset();
        token = auth.accessToken;
        sessionStorage.setItem('ute-access',token);
        await enter();
    } catch (error) {
        signOut(error.message);
    } finally {
        submit.disabled = false;
    }
};
byId('logout').onclick = async () => {
    try {
        await api('/auth/logout','POST');
        signOut();
    } catch {
        signOut('Đã thoát trên trình duyệt này. Không thể xác nhận thu hồi phiên trên máy chủ.');
    }
};
byId('menu').onclick = event => {
    const target = event.target.closest('[data-tab]');
    if (target) openScreen(target.dataset.tab);
};
filters.onsubmit = event => { event.preventDefault(); page = 0; load(); };
filters.elements.status.onchange = () => filters.requestSubmit();
filters.elements.q.onsearch = () => { if (!filters.elements.q.value) filters.requestSubmit(); };

function notice(text, error = false) {
    byId('notice').textContent = text;
    byId('notice').classList.toggle('error',error);
}

function openScreen(key) {
    leaveChat?.();
    leaveChat = null;
    results.replaceChildren();
    current = key;
    page = 0;
    history.replaceState(null,'','#' + key);
    for (const button of byId('menu').children) {
        if (button.dataset.tab === key) {
            button.setAttribute('aria-current','page');
            const menu = byId('menu');
            menu.scrollLeft = button.offsetLeft - menu.offsetLeft - (menu.clientWidth - button.offsetWidth) / 2;
        } else button.removeAttribute('aria-current');
    }
    const [name,sub,add] = screens[key];
    byId('title').textContent = byId('trail').textContent = name;
    byId('subtitle').textContent = sub;
    document.title = name + ' | UTECommerce';
    byId('new-item').hidden = !add;
    byId('new-item').innerHTML = icon('add') + (add || '');
    filters.reset();
    filters.hidden = ['dashboard','shopReviews','messages','shopProfile','orders','cancellations'].includes(key);
    if (filters.hidden) {
        ++revision;
        byId('metrics').replaceChildren();
        results.removeAttribute('aria-busy');
        notice('');
        if (key === 'dashboard') {
            dashboard(results, 'seller', path => api('/' + path));
        } else if (key === 'orders' || key === 'cancellations') {
            showOrders(results,'seller',key);
        } else if (key === 'shopProfile') {
            const panel = document.createElement('div');
            results.append(panel);
            showShop(panel, true);
        } else if (key === 'shopReviews') showSellerReviews(results, api, modal, notice);
        else leaveChat = mountChat(results, 'SELLER', Number(sessionStorage.getItem('ute-user-id')));
        return;
    }
    filters.elements.q.placeholder = voucherTab(key) ? 'Tìm mã giảm giá' : urls[key] ? 'Tìm tên sản phẩm hoặc SKU' : 'Tìm tên hoặc mã';
    const statuses = voucherTab(key) ? ['ACTIVE','INACTIVE'] : key === 'products' ? ['DRAFT','ACTIVE','INACTIVE']
        : key === 'review' ? ['PENDING','APPROVED','REJECTED'] : [];
    filters.elements.status.hidden = !statuses.length;
    filters.elements.status.innerHTML = choices([['','Tất cả trạng thái'],...statuses.map(s => [s,states[s][0]])], '');
    load();
}

const badge = key => `<span class="tag ${states[key][1]}">${states[key][0]}</span>`;
const item = (record, title, detail) => `<div class="item">${image(record.imageUrl)}
    <div><strong>${esc(title)}</strong><span class="sub">${esc(detail)}</span></div></div>`;
const actions = (...buttons) => `<div class="actions">${buttons.join('')}</div>`;
const voucherColumns = ['Mã giảm giá','Ưu đãi','Đã dùng','Trạng thái','Thao tác'];
const columns = {
    vouchers: voucherColumns, shopVouchers: voucherColumns,
    products: ['Sản phẩm','Giá từ','Khả dụng','Trạng thái','Thao tác'],
    review: ['Sản phẩm','Giá từ','Khả dụng','Trạng thái','Thao tác'],
    inventory: ['Sản phẩm / SKU','Tồn kho','Đang giữ','Khả dụng','Thao tác'],
    brands: ['Thương hiệu','Trạng thái','Thao tác'],
    categories: ['Danh mục','Danh mục cha','Trạng thái','Thao tác'],
    attributes: ['Thuộc tính','Giá trị','Thao tác']
};

function cells(row) {
    const edit = button('edit','Sửa');
    const remove = button('delete','Xóa','danger');
    switch (current) {
        case 'vouchers':
        case 'shopVouchers':
            return voucherCells(row,badge,actions);
        case 'inventory':
            return [item(row,row.productName,[row.sku,row.name].filter(Boolean).join(' · ')),
                row.stockQuantity,row.reservedQuantity,
                `<b class="tag ${row.availableQuantity ? 'ok' : 'bad'}">${row.availableQuantity}</b>`,
                actions(button('adjust','Điều chỉnh'),button('history','Lịch sử'))];
        case 'categories':
            return [item(row,row.name,row.slug),esc(data.categories.find(c => c.id === row.parentId)?.name || '—'),
                badge(row.status),actions(edit,remove)];
        case 'brands':
            return [item(row,row.name,row.slug),badge(row.status),actions(edit,remove)];
        case 'attributes':
            return [`<b>${esc(row.name)}</b><span class="sub">${esc(row.code)}</span>`,
                `<div class="chips">${row.values.map(v => `<span class="tag">${esc(v.value)}</span>`).join('') || 'Chưa có giá trị'}</div>`,
                actions(button('value','Thêm giá trị'))];
        default:
            return [item(row,row.name, current === 'review' ? row.shopName : row.variantCount + ' biến thể'),
                `<span class="money">${money(row.price)}</span>`,row.availableQuantity,
                badge(row.status === 'ACTIVE' ? row.approvalStatus : row.status),
                current === 'review' ? actions(button('review','Chi tiết')) : actions(edit,remove)];
    }
}

function pager(total, pages, index) {
    return `<div class="pager"><span>${total == null ? '' : total + ' kết quả · '}Trang ${index + 1}/${pages}</span>
        <div class="d-flex gap-2">${index > 0 ? button('prev','Trước') : ''}
        ${index + 1 < pages ? button('next','Sau') : ''}</div></div>`;
}

function renderMetrics(key, rows) {
    const stats = [];
    if (key === 'categories' || key === 'brands') {
        const all = data[key];
        const active = all.filter(r => r.status === 'ACTIVE').length;
        stats.push([key === 'categories' ? 'Tổng danh mục' : 'Tổng thương hiệu', all.length],
            ['Hoạt động',active], ['Tạm ẩn', all.length - active]);
        if (key === 'categories') stats.push(['Danh mục gốc',all.filter(r => !r.parentId).length]);
    } else if (key === 'inventory') {
        stats.push(['Số SKU',rows.length], ['Có thể bán',rows.reduce((sum,r) => sum + r.availableQuantity,0)],
            ['Còn 1–14 sản phẩm',rows.filter(r => r.availableQuantity > 0 && r.availableQuantity < 15).length],
            ['Hết hàng',rows.filter(r => r.availableQuantity === 0).length]);
    }
    byId('metrics').innerHTML = (key === 'inventory' ? '<span>Thống kê trên trang này</span>' : '') +
        stats.map(([label,value]) => `<div>${label}<strong>${value.toLocaleString('vi-VN')}</strong></div>`).join('');
}

async function load(message = '') {
    const request = ++revision;
    const key = current;
    const query = new URLSearchParams({q:filters.elements.q.value.trim(),page});
    const status = filters.elements.status.value;
    if (status) query.set(key === 'review' ? 'approvalStatus' : 'status',status);
    byId('metrics').replaceChildren();
    results.setAttribute('aria-busy','true');
    byId('new-item').disabled = true;
    notice(message);
    try {
        let list;
        if (urls[key]) {
            list = await api(urls[key] + '?' + query);
        } else {
            const options = await api('/admin/catalog/options');
            if (request !== revision) return;
            data = options;
            const q = query.get('q').toLowerCase();
            const rows = data[key].filter(r => (r.name + ' ' + (r.slug || r.code)).toLowerCase().includes(q));
            list = {items:rows.slice(page * 12, page * 12 + 12),totalElements:rows.length,totalPages:Math.ceil(rows.length / 12)};
        }
        if (request !== revision) return;
        if (page && !list.items.length) { page--; return load(message); }
        byId('new-item').disabled = false;
        records = list.items;
        renderMetrics(key, records);
        if (!records.length) {
            results.innerHTML = `<div class="sheet empty">${icon(key)}<h3>Chưa có kết quả</h3>
                <p>${query.get('q') || status ? 'Hãy thử từ khóa hoặc trạng thái khác.' : screens[key][2] ? 'Chọn “' + screens[key][2] + '” để bắt đầu.' : 'Dữ liệu mới sẽ xuất hiện tại đây.'}</p></div>`;
            return;
        }
        const labels = columns[key];
        results.innerHTML = `<div class="sheet"><table><thead><tr>${labels.map(l => `<th scope="col">${l}</th>`).join('')}</tr></thead>
            <tbody>${records.map((r,i) => `<tr data-index="${i}">${cells(r).map((cell,j) =>
                `<td data-label="${labels[j]}">${cell}</td>`).join('')}</tr>`).join('')}</tbody></table></div>
            ${pager(list.totalElements,list.totalPages,page)}`;
    } catch (error) {
        if (request !== revision) return;
        results.replaceChildren();
        if (error.status === 403 && screens[key][3] === 'SELLER') {
            results.innerHTML = '<a href="/manage#shopProfile">Kiểm tra trạng thái cửa hàng</a>';
        }
        notice(error.message,true);
    } finally {
        if (request === revision) results.removeAttribute('aria-busy');
    }
}

async function persist(path, method, body) {
    await api(path,method,body);
    if (method === 'POST') {
        page = 0;
        filters.reset();
    }
    await load(method === 'DELETE' ? 'Đã xóa.' : 'Đã lưu thay đổi.');
}

function taxonomyEditor(row = {}) {
    const category = current === 'categories';
    const label = category ? 'danh mục' : 'thương hiệu';
    const parents = data.categories.filter(c => c.id !== row.id).map(c => [c.id,c.name]);
    modal((row.id ? 'Sửa ' : 'Thêm ') + label, `
        ${titleFields(row,category ? 'Tên danh mục' : 'Tên thương hiệu')}
        ${category ? select('parentId','Danh mục cha',[['','Không có'],...parents],row.parentId) : ''}
        ${area('description','Mô tả',row.description,16000)}
        ${field('imageUrl',category ? 'URL ảnh' : 'URL logo',row.imageUrl,'maxlength="500" type="url" pattern="https://.+" placeholder="https://…"')}
        ${select('status','Trạng thái',[['ACTIVE','Hoạt động'],['INACTIVE','Tạm ẩn']],row.status)}`,
        'Lưu', fields => persist('/admin/' + current + (row.id ? '/' + row.id : ''),row.id ? 'PUT' : 'POST',
            {...fields, parentId:category ? number(fields.parentId) : null}));
    autoSlug();
}

function adjust(row) {
    modal('Điều chỉnh tồn kho', `<div>${item(row,row.productName,row.sku)}</div>
        <p>Tồn kho · ${row.stockQuantity} &nbsp; Đang giữ · ${row.reservedQuantity} &nbsp; Khả dụng · ${row.availableQuantity}</p>
        ${select('direction','Thao tác',[[1,'Nhập kho'],[-1,'Xuất kho']],1)}
        ${field('quantity','Số lượng','','type="number" min="1" step="1" max="2147483647" required')}
        ${area('note','Ghi chú','',1000)}`, 'Xác nhận', fields =>
        persist('/seller/inventory/' + row.id + '/adjust','POST',{
            delta: fields.direction * fields.quantity, note: fields.note, version:row.version
        }));
}

async function movements(row, index = 0) {
    const result = await api('/seller/inventory/' + row.id + '/history?page=' + index);
    const history = result.items.map(m => `<div class="block">
        <div class="between"><b>${m.transactionType === 'INITIAL' ? 'Tồn đầu kỳ' : m.quantityDelta > 0 ? 'Nhập kho' : 'Xuất kho'}</b>
        <span class="tag ${m.quantityDelta > 0 ? 'ok' : 'warn'}">${m.quantityDelta > 0 ? '+' : ''}${m.quantityDelta}</span></div>
        ${m.stockBefore} → ${m.stockAfter}<span class="sub">${formatTime(m.createdAt)}</span>
        <p>${esc(m.note)}</p></div>`).join('');
    modal('Lịch sử kho · ' + row.sku,history ? history + pager(result.totalElements,result.totalPages,index) : '<p>Chưa có giao dịch.</p>');
    byId('fields').onclick = event => {
        const action = event.target.dataset.action;
        if (action) movements(row,index + (action === 'next' ? 1 : -1)).catch(e => byId('form-error').textContent = e.message);
    };
}

async function run(action,row) {
    const key = current;
    const base = urls[key] || '/admin/' + key;
    const path = base + (row ? '/' + row.id : '');
    if (voucherTab(key)) {
        return voucherActions({action,row,path,api,persist,pager,current:() => current === key && !!token});
    }
    if (action === 'delete') {
        const text = key === 'products' ? 'Sản phẩm sẽ bị ẩn khỏi sàn. Lịch sử kho vẫn được lưu.' : 'Thao tác này không thể hoàn tác.';
        return modal('Xóa “' + row.name + '”?','<p>' + text + '</p>','Xóa',() => persist(path,'DELETE'));
    }
    if (action === 'adjust') return adjust(row);
    if (action === 'history') return movements(row);
    if (action === 'value') {
        return modal('Thêm giá trị · ' + row.name,field('value','Giá trị','','required maxlength="255"'),
            'Lưu',fields => persist(path + '/values','POST',fields));
    }
    if (key === 'attributes') {
        return modal('Thêm thuộc tính',field('name','Tên thuộc tính','','required maxlength="255"') +
            field('code','Mã thuộc tính','','required maxlength="100" pattern="[A-Za-z0-9_\\-]+"'),
            'Lưu',fields => persist(path,'POST',fields));
    }
    if (key === 'products' || key === 'review') {
        const [options,detail] = await Promise.all([
            api(key === 'review' ? '/admin/catalog/options' : '/catalog/options'),row ? api(path) : {}
        ]);
        if (current !== key) return;
        if (key === 'review') return reviewProduct(detail,options,body => persist(path + '/approval','PUT',body));
        return editProduct(detail,options,body => persist(path,row ? 'PUT' : 'POST',body));
    }
    taxonomyEditor(row);
}

function handle(action,row) {
    if (action === 'next' || action === 'prev') {
        page += action === 'next' ? 1 : -1;
        return load();
    }
    run(action,row).catch(e => notice(e.message,true));
}

byId('new-item').onclick = () => handle('new');
results.onclick = event => {
    if (filters.hidden) return;
    const target = event.target.closest('[data-action]');
    if (!target || results.getAttribute('aria-busy')) return;
    handle(target.dataset.action,records[target.closest('tr')?.dataset.index]);
};
if (token) enter().catch(error => signOut(error.message));
