import {favorites, toggleFavorite, addToCart, profile as accountReady, wishlistReady, clearSession} from './basket.js';
import {validNoticeTarget, noticeTime, noticeTypes, signalChange} from './notifications.js';
import {announce} from './site.js';
import {showReview} from './reviews.js';
import {statusNames, paymentNames, paymentLabel, badge, shipmentNames, refund, historyTimeline, tracking, requestSummary} from './order-display.js';
import {bindBuyerActions, parcelTools, orderTools} from './customer-orders.js';

const byId = id => document.getElementById(id);
const content = byId('ac-content');
const feedback = byId('ac-status');
const action = byId('ac-action');
const params = new URLSearchParams(location.search);
const page = Math.max(0, parseInt(params.get('page'),10) || 0);
const path = location.pathname;
const customer = '/customer';
const token = sessionStorage.getItem('ute-access');
const paymentMethodName = method => method === 'COD' ? 'Thanh toán khi nhận hàng' :
    method === 'VIETQR' ? 'Chuyển khoản VietQR' : escape(method);
const escape = text => String(text ?? '').replace(/[&<>"']/g, ch => ({
    '&':'&amp;', '<':'&lt;', '>':'&gt;', '"':'&quot;', "'":'&#39;'
})[ch]);
const currency = amount => Number(amount).toLocaleString('vi-VN') + ' ₫';
const date = value => new Date(value).toLocaleString('vi-VN',{dateStyle:'medium',timeStyle:'short'});
const image = url => /^https:\/\//i.test(url) ? `<img alt="" src="${escape(url)}" loading="lazy" referrerpolicy="no-referrer">` : '<span class="ac-placeholder">UTE</span>';
const fullAddress = row => [row.addressDetail,row.ward,row.district,row.province].filter(Boolean).join(', ');

function login() {
    clearSession();
    location.replace('/login?next=' + encodeURIComponent(path + location.search + location.hash));
}

async function api(route, method = 'GET', body) {
    const headers = {};
    if (token) headers.Authorization = 'Bearer ' + token;
    const multipart = body instanceof FormData;
    if (body && !multipart) headers['Content-Type'] = 'application/json';
    const response = await fetch('/api' + route, {method,headers,body:multipart ? body : JSON.stringify(body)});
    if (response.status === 401) {
        if (route === '/account/password') throw new Error('Mật khẩu hiện tại không đúng hoặc phiên đã hết hạn.');
        login();
        throw new Error('Vui lòng đăng nhập lại.');
    }
    if (!response.ok) {
        const messages = {
            400:'Vui lòng kiểm tra các trường đã nhập.',
            403:'Chức năng này dành cho tài khoản khách hàng.',
            404:'Không tìm thấy dữ liệu.',
            409:'Dữ liệu đã thay đổi. Vui lòng tải lại trang.'
        };
        const details = multipart || route.startsWith('/customer/shop-orders/') || route.startsWith('/customer/orders/') ? await response.json().catch(() => null) : null;
        const error = new Error(details?.message || messages[response.status] || 'Không thể hoàn tất yêu cầu. Vui lòng thử lại sau.');
        error.status = response.status;
        throw error;
    }
    if (response.status === 204 || route === '/account/password') return;
    return response.json();
}

function message(text, error = false) {
    feedback.textContent = text;
    feedback.className = error ? 'ac-error' : 'ac-ok';
}

function fail(error) {
    message(error instanceof TypeError ? 'Không tải được dữ liệu. Vui lòng thử lại.' : error.message,true);
}

function handle(button, operation, preventDoubleClick = false) {
    button.onclick = async event => {
        if (preventDoubleClick && event.detail > 1) return;
        button.disabled = true;
        try { await operation(); }
        catch (error) { fail(error); }
        finally { button.disabled = false; }
    };
}

function heading(title, subtitle, label, operation) {
    document.title = title + ' | UTECommerce';
    byId('ac-title').textContent = byId('ac-page').textContent = title;
    byId('ac-subtitle').textContent = subtitle;
    action.hidden = !label;
    if (label) {
        action.textContent = label;
        handle(action,operation);
    }
    const active = path.startsWith('/account/orders/') ? '/account/orders'
        : path === '/account' && location.hash === '#password' ? '/account#password' : path;
    for (const a of document.querySelectorAll('.ac-menu a')) {
        if (a.getAttribute('href') === active) a.setAttribute('aria-current','page');
        else a.removeAttribute('aria-current');
    }
}

function count(id, number) {
    byId(id).hidden = !number;
    byId(id).textContent = number;
}

function empty(text, explore = false) {
    return `<div class="ac-card ac-empty"><h2>${escape(text)}</h2>${explore ? '<a class="ac-btn ac-gold" href="/products">Khám phá sản phẩm</a>' : ''}</div>`;
}

function url(query) {
    const values = new URLSearchParams(params);
    for (const [name,value] of Object.entries(query)) {
        if (value) values.set(name,value);
        else values.delete(name);
    }
    return path + (values.size ? '?' + values : '');
}

function tabs(options, field, selected) {
    return `<nav class="ac-tabs" aria-label="Lọc kết quả">${Object.entries(options).map(([value,text]) =>
        `<a href="${escape(url({[field]:value,page:0}))}" ${value === selected ? 'aria-current="page"' : ''}>${escape(text)}</a>`
    ).join('')}</nav>`;
}

function pager(total) {
    if (total <= 1 && page === 0) return '';
    return `<nav class="ac-row" aria-label="Phân trang">
        ${page > 0 ? `<a class="ac-btn" href="${escape(url({page:page - 1}))}">Trang trước</a>` : ''}
        ${page < total ? `<span>Trang ${page+1} / ${total}</span>` : ''}
        ${page + 1 < total ? `<a class="ac-btn" href="${escape(url({page:page + 1}))}">Trang sau</a>` : ''}
    </nav>`;
}

function identity(user) {
    const initials = user.fullName.trim().split(/\s+/).slice(-2).map(s => s.charAt(0)).join('').toUpperCase();
    document.querySelectorAll('.ac-avatar').forEach(node => node.textContent = initials);
    byId('ac-name').textContent = user.fullName;
    byId('ac-email').textContent = user.email;
}

function profile(user) {
    const profileForm = byId('ac-profile');
    const changeForm = byId('ac-password');
    function showForm() {
        message('');
        changeForm.reset();
        const password = location.hash === '#password';
        profileForm.hidden = password;
        changeForm.hidden = !password;
        if (password) heading('Đổi mật khẩu','Sau khi đổi mật khẩu, bạn cần đăng nhập lại trên tất cả thiết bị.');
        else heading('Hồ sơ của tôi','Quản lý thông tin hồ sơ và số điện thoại liên hệ.');
    }
    showForm();
    window.addEventListener('hashchange',showForm);
    for (const key of ['fullName','phone','email']) profileForm.elements[key].value = user[key] || '';
    profileForm.onsubmit = async event => {
        event.preventDefault();
        const {fullName,phone} = profileForm.elements;
        const submit = profileForm.querySelector('button');
        submit.disabled = true;
        try {
            const updated = await api('/account','PUT',{fullName:fullName.value.trim(),phone:phone.value || null});
            identity(updated);
            message('Đã lưu thay đổi hồ sơ.');
        } catch (error) { fail(error); }
        finally { submit.disabled = false; }
    };
    changeForm.onsubmit = async event => {
        event.preventDefault();
        const {currentPassword,newPassword,confirm} = Object.fromEntries(new FormData(changeForm));
        if (newPassword !== confirm) return message('Hai mật khẩu mới không khớp.',true);
        if (new TextEncoder().encode(newPassword).length > 72) return message('Mật khẩu mới vượt quá giới hạn 72 byte.',true);
        const submit = changeForm.querySelector('button');
        submit.disabled = true;
        try {
            await api('/account/password','PUT',{currentPassword,newPassword});
            sessionStorage.setItem('ute-auth-notice','Đã đổi mật khẩu. Vui lòng đăng nhập lại.');
            clearSession();
            location.replace('/login');
        } catch (error) { fail(error); }
        finally { submit.disabled = false; }
    };
}

const addressesPath = customer + '/addresses';
function editAddress(row = {}) {
    const dialog = byId('ac-dialog');
    const form = byId('ac-address-form');
    const error = byId('ac-address-error');
    const submit = form.querySelector('button.ac-gold');
    byId('ac-dialog-title').textContent = row.id ? 'Cập nhật địa chỉ' : 'Thêm địa chỉ mới';
    error.textContent = '';
    form.reset();
    for (const key of ['receiverName','receiverPhone','province','district','ward','addressDetail']) {
        form.elements[key].value = row[key] || '';
    }
    form.elements.isDefault.checked = form.elements.isDefault.disabled = !!row.isDefault;
    byId('ac-close').onclick = () => dialog.close();
    form.onsubmit = async event => {
        event.preventDefault();
        submit.disabled = true;
        const fields = Object.fromEntries(new FormData(form));
        fields.isDefault = form.elements.isDefault.checked;
        try {
            await api(addressesPath + (row.id ? '/' + row.id : ''),row.id ? 'PUT' : 'POST',fields);
            dialog.close();
            await addresses();
            announce('Đã lưu địa chỉ.');
        } catch (e) {
            if (dialog.open) error.textContent = e.message;
            else fail(e);
        } finally { submit.disabled = false; }
    };
    dialog.showModal();
}

async function addresses() {
    const rows = await api(addressesPath);
    heading('Địa chỉ của tôi','Quản lý thông tin nhận hàng để thanh toán nhanh chóng hơn.','+ Thêm địa chỉ mới',() => editAddress());
    content.innerHTML = rows.map(a => `<article class="ac-card ac-pad ac-stack">
        <div class="ac-row"><h2>${escape(a.receiverName)} <span>· ${escape(a.receiverPhone)}</span></h2>
            ${a.isDefault ? '<span class="ac-badge">Mặc định</span>' : ''}</div>
        <p>${escape(fullAddress(a))}</p>
        <div class="ac-tools"><button data-update>Cập nhật</button><button data-delete class="ac-danger">Xóa</button>
            ${a.isDefault ? '' : '<button data-primary>Thiết lập mặc định</button>'}</div>
    </article>`).join('') || empty('Chưa có địa chỉ nhận hàng');
    rows.forEach((row,index) => {
        const card = content.children[index];
        const endpoint = addressesPath + '/' + row.id;
        handle(card.querySelector('[data-update]'),() => editAddress(row));
        handle(card.querySelector('[data-delete]'),async () => {
            if (!window.confirm('Xóa địa chỉ của ' + row.receiverName + '?')) return;
            await api(endpoint,'DELETE');
            await addresses();
            announce('Đã xóa địa chỉ.');
        });
        if (!row.isDefault) handle(card.querySelector('[data-primary]'),async () => {
            const {id,...fields} = row;
            await api(endpoint,'PUT',{...fields,isDefault:true});
            await addresses();
        });
    });
}

function bindReviews(orders) {
    const lines = orders.flatMap(order => order.shops.flatMap(parcel => parcel.items));
    for (const line of lines) {
        if (!line.canReview && !line.reviewed) continue;
        const button = byId('rv-order-' + line.orderItemId);
        if (!button) continue;
        handle(button, async () => {
            if (!line.reviewId) return composeReview(line,button);
            const dialog = byId('rv-sent');
            // A slow response from a previously closed dialog cannot replace the active review.
            const details = document.createElement('div');
            dialog.querySelector('.rv-details').replaceChildren(details);
            details.textContent = 'Đang tải đánh giá…';
            dialog.showModal();
            try {
                const review = await api('/customer/reviews/' + line.reviewId);
                if (dialog.open) showReview(details,review);
            } catch {
                details.textContent = 'Không tải được đánh giá. Hãy đóng và mở lại để thử lại.';
            }
        });
    }
}

function composeReview(line, button) {
    const dialog = byId('rv-compose');
    const form = dialog.querySelector('form');
    const submit = form.querySelector('[type=submit]');
    const cancel = form.querySelector('[data-cancel]');
    const picker = byId('rv-files');
    const previews = form.querySelector('.rv-previews');
    const error = form.querySelector('[role=alert]');
    const files = new Map();
    form.reset();
    error.textContent = '';
    form.querySelector('.rv-item').innerHTML = `${image(line.imageUrl)}
        <div><strong>${escape(line.productName)}</strong><p>${escape(line.variantName || line.sku)}</p></div>`;
    picker.onchange = () => {
        error.textContent = '';
        for (const file of picker.files) {
            if (files.size >= 5 || !file.size || file.size > 5 * 1024 * 1024 ||
                    (file.type && !['image/jpeg','image/png','image/webp'].includes(file.type))) {
                error.textContent = 'Ảnh chưa được thêm. Hãy chọn tối đa 5 ảnh JPEG, PNG hoặc WebP hợp lệ, mỗi ảnh tối đa 5 MB.';
                break;
            }
            const url = URL.createObjectURL(file);
            files.set(url,file);
            const preview = document.createElement('div');
            preview.innerHTML = '<img alt="Ảnh đã chọn"><button type="button">Xóa</button>';
            preview.querySelector('img').src = url;
            const remove = preview.querySelector('button');
            remove.setAttribute('aria-label','Xóa ảnh ' + file.name);
            remove.onclick = () => {
                URL.revokeObjectURL(url);
                files.delete(url);
                preview.remove();
                error.textContent = '';
                picker.focus();
            };
            previews.append(preview);
        }
        picker.value = '';
    };
    dialog.onclose = () => {
        for (const url of files.keys()) URL.revokeObjectURL(url);
        previews.replaceChildren();
        form.reset();
    };
    cancel.onclick = () => dialog.close();
    dialog.oncancel = event => { if (submit.disabled) event.preventDefault(); };
    const sent = (id, message) => {
        line.reviewId = id;
        line.reviewed = true;
        line.canReview = false;
        button.textContent = 'Đã đánh giá · Xem lại';
        button.classList.remove('ac-gold');
        dialog.close();
        announce(message);
    };
    form.onsubmit = async event => {
        event.preventDefault();
        if (submit.disabled) return;
        error.textContent = '';
        const data = new FormData(form);
        data.set('orderItemId',line.orderItemId);
        for (const file of files.values()) data.append('images',file);
        const controls = [...form.elements];
        controls.forEach(el => el.disabled = true);
        submit.textContent = 'Đang gửi…';
        try {
            const review = await api('/customer/reviews','POST',data);
            sent(review.id,'Cảm ơn bạn đã đánh giá sản phẩm.');
        } catch (failure) {
            if (failure.status === 409) {
                const state = await api('/customer/order-items/' + line.orderItemId + '/review-eligibility').catch(() => null);
                if (state?.reviewId) return sent(state.reviewId,'Sản phẩm này đã được đánh giá.');
            }
            error.textContent = failure instanceof TypeError ? 'Chưa thể xác nhận kết quả. Vui lòng kiểm tra kết nối.' : failure.message;
        } finally {
            controls.forEach(el => el.disabled = false);
            submit.textContent = 'Gửi đánh giá';
        }
    };
    dialog.showModal();
}

function parcelCard(order, parcel, detail = false) {
    const shipment = parcel.shipment;
    return `<section class="ac-stack ord-parcel">
        <div class="ac-row"><strong>${escape(parcel.shopName)} · ${escape(parcel.shopOrderCode)}</strong>
            ${badge(parcel.status)}</div>
        <div>
            <p>${paymentLabel(order.paymentMethod,parcel.paymentStatus)} · Cập nhật ${date(parcel.updatedAt || order.createdAt)}</p>
            ${shipment && !detail ? `<p>${escape(shipment.carrier)} · ${escape(shipment.trackingNumber)}
                ${badge(shipment.status,shipmentNames)}</p>` : ''}
            ${refund(parcel)}
        </div>
        ${parcel.items.map(item => `<div class="ac-item">
            ${image(item.imageUrl)}
            <div><strong>${escape(item.productName)}</strong><p>${escape(item.variantName || item.sku)} · ${currency(item.unitPrice)} × ${item.quantity}</p>
                ${item.canReview || item.reviewed ? `<button type="button" id="rv-order-${item.orderItemId}"
                    class="mt-2 ${item.canReview ? 'ac-gold' : ''}">${item.reviewed ? 'Đã đánh giá · Xem lại' : 'Đánh giá'}</button>` : ''}
            </div>
            <strong class="ac-price">${currency(item.totalPrice)}</strong>
        </div>`).join('')}
        <div class="ac-row">
            <span>Phí giao hàng · ${currency(parcel.shippingFee)}</span>
            ${parcel.discountAmount ? '<span>Giảm giá · ' + currency(parcel.discountAmount) + '</span>' : ''}
            <strong>Tổng của shop · ${currency(parcel.totalAmount)}</strong>
        </div>
        ${parcel.hasPendingCancellation && !detail ? badge('PENDING',{PENDING:'Đang chờ duyệt hủy'}) : ''}
        ${parcelTools(order,parcel)}
        ${detail ? `
            ${parcel.note ? '<p>Ghi chú · ' + escape(parcel.note) + '</p>' : ''}
            ${parcel.cancellations.map(requestSummary).join('')}
            <div class="ord-columns">
                <div><h2>Tiến trình đơn hàng</h2>${historyTimeline(parcel.history)}</div>
                ${tracking(shipment)}
            </div>` : ''}
    </section>`;
}

function orderUpdated(text) {
    announce(text);
    content.replaceChildren();
    message('Đang cập nhật đơn hàng…');
    const refresh = path === '/account/orders' ? orders() : detail();
    refresh.then(() => message('')).catch(fail);
}

async function orders() {
    heading('Đơn hàng của tôi','Theo dõi, kiểm tra trạng thái và quản lý các đơn hàng đã đặt.');
    const q = params.get('q') || '';
    const status = params.get('status') || '';
    const filter = new URLSearchParams({page,q});
    if (status) filter.set('status',status);
    const rows = await api(customer + '/orders?' + filter);
    if (page > 0 && page >= rows.totalPages) {
        location.replace(url({page:Math.max(0,rows.totalPages - 1)}));
        return;
    }
    const orderTabs = {'':'Tất cả',PENDING:statusNames.PENDING, PROCESSING:statusNames.PROCESSING,
        SHIPPING:statusNames.SHIPPING, DELIVERED:statusNames.DELIVERED,
        COMPLETED:statusNames.COMPLETED, CANCELLED:statusNames.CANCELLED};
    const cards = rows.items.map(order => `<article class="ac-card ac-pad ac-stack">
        <div class="ac-row"><strong>Mã đơn · ${escape(order.orderCode)}</strong><span>${date(order.createdAt)}</span></div>
        <p>${paymentMethodName(order.paymentMethod)} · ${escape(paymentNames[order.paymentStatus] || order.paymentStatus)}</p>
        <strong>${escape(order.aggregateStatus)}</strong>
        ${order.shops.filter(s => !status || s.status === status || (status === 'PROCESSING' && s.status === 'CONFIRMED'))
            .map(s => parcelCard(order,s)).join('')}
        ${orderTools(order)}
        <div class="ac-row ac-border"><strong>Tổng đơn lúc đặt · <span class="ac-price">${currency(order.totalAmount)}</span></strong>
            <a href="/account/orders/${order.id}" class="ac-btn ac-gold">Xem chi tiết</a></div>
    </article>`).join('');
    content.innerHTML = `<div class="ac-card ac-pad ac-stack">
        ${tabs(orderTabs,'status',status)}
        <form class="ac-tools" method="get">
            <input name="q" value="${escape(q)}" maxlength="255" type="search" aria-label="Tìm đơn hàng" placeholder="Tìm theo mã đơn hoặc tên sản phẩm">
            <input type="hidden" name="status" value="${escape(status)}">
            <button>Tìm kiếm</button>
        </form>
    </div>${cards || empty(q || status ? 'Không tìm thấy đơn hàng phù hợp' : 'Bạn chưa có đơn hàng nào',true)}${pager(rows.totalPages)}`;
    content.querySelector('.ac-tabs [aria-current]')?.scrollIntoView({block:'nearest',inline:'nearest'});
    bindReviews(rows.items);
    bindBuyerActions(content,rows.items,api,handle,orderUpdated);
}

function paymentHistory(info) {
    if (!info) return '<p role="status">Chưa tải được lịch sử giao dịch. Hãy thử tải lại trang.</p>';
    const payments = info.transactions.map(tx => `<div class="ac-stack ac-border">
        <strong>${escape(tx.paymentCode)}</strong>
        <p>${paymentMethodName(tx.method)} · ${currency(tx.amount)} · ${escape(paymentNames[tx.status] || tx.status)}</p>
        ${tx.paidAt ? '<p>Thu tiền lúc ' + date(tx.paidAt + 'Z') + '</p>' : ''}
    </div>`).join('');
    const receipts = info.receipts.map(receipt => `<div class="ac-row ac-border">
        <strong>Đã thu đơn cửa hàng #${receipt.shopOrderId}</strong>
        <span>${currency(receipt.amount)} · ${date(receipt.collectedAt + 'Z')}</span>
    </div>`).join('');
    return `<details><summary>Lịch sử giao dịch</summary>
        ${payments || '<p>Chưa có giao dịch.</p>'}${receipts}</details>`;
}

async function detail() {
    heading('Chi tiết đơn hàng','');
    const order = await api(customer + '/orders/' + path.split('/').at(-1));
    const {delivery,paymentMethod} = order;
    const info = await api(customer + '/orders/' + order.id + '/payment').catch(() => null);
    const paymentStatus = info?.status || order.paymentStatus;
    const paymentText = paymentMethod === 'COD' && paymentStatus === 'PENDING' && info?.collected > 0
        ? 'Đã thu một phần' : paymentLabel(paymentMethod,paymentStatus);
    heading('Chi tiết đơn hàng #' + order.orderCode, 'Đặt ngày ' + date(order.createdAt));
    content.innerHTML = `<a href="/account/orders">← Quay lại đơn hàng</a>
        <strong>${escape(order.aggregateStatus)}</strong>
        <div class="ac-two">
            <div class="ac-card ac-pad ac-stack"><h2>Địa chỉ nhận hàng</h2>
                <strong>${escape(delivery.receiverName)} · ${escape(delivery.receiverPhone)}</strong>
                <p>${escape(fullAddress(delivery))}</p>
            </div>
            <div class="ac-card ac-pad ac-stack"><h2>Thanh toán</h2>
                <strong>${paymentMethodName(paymentMethod)}</strong>
                <p>${paymentText}</p>
                ${paymentMethod === 'COD' && info ? '<p>Đã thu · ' + currency(info.collected) + '</p>' : ''}
                ${paymentMethod === 'VIETQR' && info?.canPay ?
                    '<a class="ac-btn ac-gold" href="/payment?paymentCode=' + encodeURIComponent(info.paymentCode) + '">Tiếp tục thanh toán</a>' : ''}
                ${paymentMethod === 'VIETQR' && paymentStatus === 'PENDING' && info && !info.canPay ?
                    '<p>Phiên QR không còn khả dụng. Vui lòng không chuyển khoản.</p>' : ''}
                ${orderTools(order,true)}
                ${paymentHistory(info)}
            </div>
        </div>
        ${order.shops.map(s => `<div class="ac-card ac-pad">${parcelCard(order,s,true)}</div>`).join('')}
        <div class="ac-card ac-pad ac-stack">
            <div class="ac-row">Tạm tính <strong>${currency(order.subtotal)}</strong></div>
            <div class="ac-row">Phí vận chuyển <strong>${currency(order.shippingFee)}</strong></div>
            <div class="ac-row">Giảm giá <strong>− ${currency(order.discountAmount)}</strong></div>
            <div class="ac-row ac-border"><b>Tổng thanh toán</b><strong class="ac-price">${currency(order.totalAmount)}</strong></div>
            ${info && info.amount !== order.totalAmount ? '<div class="ac-row"><b>Số tiền sau điều chỉnh</b><strong>' + currency(info.amount) + '</strong></div>' : ''}
        </div>`;
    bindReviews([order]);
    bindBuyerActions(content,[order],api,handle,orderUpdated);
}

let noticeVersion = 0;
async function notifications() {
    const version = ++noticeVersion;
    const endpoint = '/notifications';
    const read = params.get('unread') === 'true' ? 'false' : params.get('read') || '';
    const type = params.get('type') || '';
    const query = new URLSearchParams({page});
    if (read) query.set('read', read);
    if (type) query.set('type', type);
    const rows = await api(endpoint + '?' + query);
    if (version !== noticeVersion || token !== sessionStorage.getItem('ute-access')) return;
    count('unread',rows.unread);
    heading('Thông báo của tôi','Cập nhật đơn hàng, cửa hàng và tin tức hệ thống.',
        rows.unread ? 'Đánh dấu tất cả đã đọc' : '', async () => {
            await api(endpoint + '/read-all','PUT');
            signalChange();
        });
    const cards = rows.items.map(n => `<article class="ac-pad ac-card ac-stack ${n.isRead ? '' : 'ac-unread'}">
        <div class="ac-row"><h2>${escape(n.title)}</h2><span>${escape(noticeTime(n.createdAt))}</span></div>
        <p>${escape(n.content)}</p>
        <div class="ac-tools">
            ${validNoticeTarget(n.targetUrl) ? `<button class="ac-btn" data-detail="${n.id}">Xem chi tiết</button>` : ''}
            ${n.isRead ? '<span>Đã đọc</span>' : `<button data-notice="${n.id}">Đánh dấu đã đọc</button>`}
        </div>
    </article>`).join('');
    const filters = {'':'Tất cả',false:'Chưa đọc',true:'Đã đọc'};
    const statuses = Object.entries(filters).map(([key,name]) =>
        `<a href="${escape(url({read:key,unread:null,page:0}))}" ${key === read ? 'aria-current="page"' : ''}>${name}</a>`).join('');
    const options = Object.entries(noticeTypes).map(([key,name]) =>
        `<option value="${key}" ${key === type ? 'selected' : ''}>${name}</option>`).join('');
    content.innerHTML = `<div class="ac-card ac-pad ac-stack"><nav class="ac-tabs" aria-label="Trạng thái đọc">${statuses}</nav>
        <label>Loại thông báo <select id="notice-type"><option value="">Tất cả</option>${options}</select></label></div>
        ${cards || empty('Không có thông báo phù hợp') }${pager(rows.totalPages)}`;
    byId('notice-type').onchange = e => location.assign(url({type:e.target.value,page:0}));
    content.querySelectorAll('[data-notice],[data-detail]').forEach(btn => handle(btn,async () => {
        const row = rows.items.find(n => String(n.id) === (btn.dataset.notice || btn.dataset.detail));
        if (!row.isRead) await api(endpoint + '/' + row.id + '/read','PUT');
        signalChange();
        if (btn.dataset.detail && validNoticeTarget(row.targetUrl)) location.assign(row.targetUrl);
    }));
}

function wishlist() {
    const rows = favorites();
    const detailUrl = item => '/products/' + item.id + (item.variantId ? '?variant=' + item.variantId : '');
    count('wish-count',rows.length);
    heading('Sản phẩm yêu thích (' + rows.length + ')',token ? 'Đã lưu trong tài khoản của bạn.' : 'Đã lưu trên trình duyệt này.',
        'Tiếp tục mua sắm', () => location.assign('/products'));
    if (!rows.length) {
        content.innerHTML = empty('Bạn chưa lưu sản phẩm nào',true);
        return;
    }
    const list = document.createElement('div');
    list.className = 'ac-wishlist';
    content.replaceChildren(list);
    rows.forEach(item => {
        const card = byId('favorite-card').content.firstElementChild.cloneNode(true);
        card.querySelectorAll('a').forEach(link => link.href = detailUrl(item));
        card.querySelector('.ac-product').insertAdjacentHTML('afterbegin', image(item.imageUrl));
        card.querySelector('h2').textContent = item.name;
        const availability = !token ? '' : !item.published ? 'Ngừng bán' : item.availableQuantity ? 'Còn hàng' : 'Hết hàng';
        card.querySelector('p').textContent = [item.shopName,item.brandName,availability].filter(Boolean).join(' · ');
        const price = card.querySelector('.ac-price');
        price.textContent = item.price == null ? '—' : (item.variantCount > 1 ? 'Từ ' : '') + currency(item.price);
        if (item.originalPrice > item.price) {
            const original = document.createElement('del');
            original.textContent = currency(item.originalPrice);
            price.append(' ',original);
        }
        card.querySelector('.ac-remove').setAttribute('aria-label', 'Bỏ yêu thích ' + item.name);
        list.append(card);
        handle(card.querySelector('.ac-remove'),async () => {
            await toggleFavorite(item);
            wishlist();
        });
        const add = card.querySelector('.ac-gold');
        if (token && !item.published) card.querySelectorAll('a').forEach(a => a.removeAttribute('href'));
        if (token && !item.availableQuantity) {
            add.disabled = true;
            add.textContent = availability;
            return;
        }
        if (item.variantCount > 1) add.textContent = 'Chọn loại';
        handle(add,async () => {
            if (item.variantCount > 1) return location.assign('/products/' + item.id);
            const product = await api('/catalog/products/' + item.id);
            if (product.variants.length !== 1) return location.assign('/products/' + item.id);
            await addToCart(product,product.variants[0],1);
            announce('Đã thêm sản phẩm vào giỏ hàng.');
        },true);
    });
}

async function start() {
    message('');
    if (!token && path !== '/account/wishlist') return login();
    let user;
    if (token) {
        user = await accountReady;
        identity(user);
        if (!user.roles.includes('CUSTOMER') && path !== '/account' && path !== '/account/notifications') {
            return heading('Chức năng dành cho khách hàng', 'Tài khoản hiện tại chưa có quyền khách hàng.',
                'Về hồ sơ', () => location.assign('/account'));
        }
    }
    if (path === '/account/wishlist') await wishlistReady;
    const refreshCount = () => count('wish-count',favorites().length);
    window.addEventListener('basket-change',refreshCount);
    refreshCount();
    switch (path) {
        case '/account': return profile(user);
        case '/account/addresses': return addresses();
        case '/account/orders': return orders();
        case '/account/notifications':
            window.addEventListener('notices:change', () => notifications().catch(fail));
            return notifications();
        case '/account/wishlist':
            if (!token) window.addEventListener('storage', wishlist);
            return wishlist();
        default: return detail();
    }
}

start().catch(fail);
