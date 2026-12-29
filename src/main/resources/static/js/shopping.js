import {cartRows, cartReady, editCart, reloadCart, storageKey, beginCheckout, profile} from './basket.js';

const el = name => document.getElementById('sh-' + name);
const cart = location.pathname === '/cart';
const signedIn = !!sessionStorage.getItem('ute-access');
const checkout = location.pathname === '/checkout';
const success = location.pathname === '/order-success';
const labels = {standard: 'Giao hàng tiêu chuẩn', express: 'Giao siêu tốc 2H',
    cod: 'Thanh toán khi nhận hàng (COD)', qr: 'Chuyển khoản ngân hàng / QR Pay', wallet: 'Ví điện tử'};
const moneyFormat = new Intl.NumberFormat('vi-VN', {style:'currency', currency:'VND', maximumFractionDigits:2});
const money = amount => moneyFormat.format(amount);
const count = items => items.reduce((sum, row) => sum + row.quantity, 0);
let rows = [];
let coupon = false;
let delivery = 'standard';
let version = '';
let busy = false;

function node(tag, text = '', style = '') {
    const item = document.createElement(tag);
    item.textContent = text;
    if (style) item.className = style;
    return item;
}

function icon(name) {
    const svg = document.createElementNS('http://www.w3.org/2000/svg','svg');
    const use = document.createElementNS(svg.namespaceURI,'use');
    use.setAttribute('href','#sh-' + name);
    svg.setAttribute('aria-hidden','true');
    svg.append(use);
    return svg;
}

function media(row) {
    const frame = node('span','','sh-photo');
    frame.append(icon('bag'));
    if (typeof row.imageUrl === 'string' && /^https:\/\//i.test(row.imageUrl)) {
        const img = new Image();
        img.referrerPolicy = 'no-referrer';
        img.alt = '';
        img.onerror = () => frame.replaceChildren(icon('bag'));
        frame.replaceChildren(img);
        img.src = row.imageUrl;
    }
    return frame;
}

function empty(message, link, action) {
    el('status').textContent = '';
    el('layout').hidden = true;
    el('empty').hidden = false;
    el('empty-title').textContent = message;
    el('empty-link').href = link;
    el('empty-link').textContent = action;
}

// Current prices and availability come only from the published catalog.
async function refresh(items) {
    if (signedIn) return items.map(row => ({...row}));
    const details = new Map();
    for (const {id} of items) {
        if (details.has(id)) continue;
        details.set(id, fetch('/api/catalog/products/' + id).catch(() => {
            throw new Error('Không thể kết nối để kiểm tra tồn kho.');
        }).then(response => {
            if (response.status === 404) return null;
            if (!response.ok) throw new Error('Không thể kiểm tra tồn kho.');
            return response.json();
        }));
    }
    const result = await Promise.all(items.map(async row => {
        const product = await details.get(row.id);
        const sku = product?.variants.find(v => v.id === row.variantId && v.status === 'ACTIVE');
        if (!sku) return {...row, available:0, unavailable:true};
        return {...row, name:product.name, shopId:product.shopId, shopName:product.shopName,
            variant:[sku.sku, sku.name].filter(Boolean).join(' · '), attributeIds:sku.attributeValueIds,
            unavailable:row.quantity > sku.availableQuantity, originalPrice:sku.originalPrice, price:sku.price, available:sku.availableQuantity, imageUrl:sku.imageUrl || product.images[0]?.imageUrl};
    }));
    if (result.some(row => row.attributeIds?.length)) {
        const options = await fetch('/api/catalog/options').then(r => r.ok ? r.json() : null).catch(() => null);
        const names = new Map();
        for (const attribute of options?.attributes || []) {
            for (const value of attribute.values) names.set(value.id, attribute.name + ' ' + value.value);
        }
        for (const row of result) {
            if (row.attributeIds?.length) {
                row.variant = [row.variant,...row.attributeIds.map(id => names.get(id))].filter(Boolean).join(' · ');
            }
        }
    }
    return result;
}

function action(label, title, handler) {
    const button = node('button', label);
    button.type = 'button';
    button.setAttribute('aria-label', title);
    button.onclick = handler;
    return button;
}

async function commit(operation) {
    if (busy) return;
    busy = true;
    el('layout').inert = true;
    el('status').textContent = 'Đang cập nhật giỏ hàng…';
    el('error').textContent = '';
    const choices = new Map(rows.map(row => [row.variantId, row.selected]));
    try {
        if (version !== JSON.stringify(cartRows())) throw new Error('Giỏ hàng đã thay đổi. Hãy kiểm tra lại.');
        await operation();
    } catch (error) {
        el('error').textContent = error.message;
        try { await reloadCart(); } catch { /* Keep the last confirmed response. */ }
    }
    try {
        const items = cartRows();
        rows = await refresh(items);
        version = JSON.stringify(items);
        for (const row of rows) row.selected = !row.unavailable && (choices.get(row.variantId) ?? true);
        renderCart();
    } catch (error) {
        empty(error.message, '/cart', 'Thử lại');
    } finally {
        busy = false;
        el('layout').inert = false;
        el('status').textContent = '';
    }
}

function choose(box, members) {
    box.type = 'checkbox';
    const eligible = members.filter(row => !row.unavailable);
    const selected = eligible.filter(row => row.selected);
    box.disabled = !eligible.length;
    box.checked = eligible.length > 0 && selected.length === eligible.length;
    box.indeterminate = selected.length > 0 && !box.checked;
    box.onchange = () => {
        for (const row of eligible) row.selected = box.checked;
        renderCart();
    };
    return box;
}

function remove(members, all = false) {
    if (confirm(all ? 'Xóa toàn bộ giỏ hàng?' : 'Xóa ' + count(members) + ' sản phẩm khỏi giỏ hàng?')) {
        commit(async () => {
            if (all) return editCart(null);
            for (const row of members) await editCart(row);
        });
    }
}

function quantityPicker(row) {
    const picker = node('div','','sh-picker');
    const input = node('input');
    input.type = 'number';
    input.min = '1';
    const editable = row.available > 0 && (!row.unavailable || row.quantity > row.available);
    input.max = row.available;
    input.value = row.quantity;
    input.disabled = !editable;
    input.setAttribute('aria-label','Số lượng ' + row.name);
    const change = quantity => {
        if (!Number.isInteger(quantity) || quantity < 1 || quantity > row.available) {
            input.value = row.quantity;
            el('error').textContent = 'Chọn số lượng từ 1 đến ' + row.available + ' cho ' + row.name + '.';
            return;
        }
        if (quantity !== row.quantity) commit(() => editCart(row,quantity));
    };
    input.onchange = () => change(input.valueAsNumber);
    input.onkeydown = event => { if (event.key === 'Enter') input.blur(); };
    const down = action('−', 'Giảm số lượng ' + row.name, () => change(Math.min(row.available, row.quantity - 1)));
    const up = action('+', 'Tăng số lượng ' + row.name, () => change(row.quantity + 1));
    down.disabled = row.quantity <= 1 || !editable;
    up.disabled = row.quantity >= row.available || !editable;
    picker.append(down, input, up);
    return picker;
}

function itemLine(row, editable) {
    const line = node('div','',editable ? 'sh-item' : 'sh-line');
    const info = node('div','','sh-info');
    const title = node(row.unavailable ? 'strong' : 'a', row.name);
    if (!row.unavailable) title.href = '/products/' + row.id + '?variant=' + row.variantId;
    const detail = [row.variant, editable ? null : 'SL ' + row.quantity].filter(Boolean).join(' · ');
    info.append(title,node('small',detail));
    if (editable) {
        const box = choose(node('input'),[row]);
        box.setAttribute('aria-label','Chọn ' + row.name + ' ' + (row.variant || ''));
        const removeRow = action('', 'Xóa ' + row.name, () => remove([row]));
        removeRow.className = 'sh-remove';
        removeRow.append(icon('bin'));
        const price = node('small',money(row.price),'sh-price');
        if (row.originalPrice > row.price) price.append(' ',node('del',money(row.originalPrice)));
        info.append(price);
        if (row.unavailable) {
            const reason = row.unavailableReason || (row.available ? 'Chỉ còn ' + row.available : 'Hết hàng hoặc ngừng bán');
            info.append(node('small',reason,'sh-warn'));
        }
        line.append(box,media(row),info,quantityPicker(row),node('strong', row.unavailable ? '—' : money(row.lineTotal ?? row.price * row.quantity)),removeRow);
    } else {
        line.append(media(row),info,node('strong',money(row.price * row.quantity)));
    }
    return line;
}

function renderCart() {
    const focus = document.activeElement;
    const focusLabel = focus.getAttribute('aria-label');
    const focusIndex = [...el('cart').querySelectorAll('[aria-label]')].indexOf(focus);
    const heading = node('span','(' + count(rows) + ' sản phẩm)');
    el('heading').replaceChildren('Giỏ hàng của bạn ',heading);
    if (!rows.length) return empty('Giỏ hàng của bạn đang trống','/products','Khám phá sản phẩm');
    choose(el('all'), rows);
    const selected = rows.filter(row => row.selected);
    el('clear').onclick = () => remove(rows, true);
    el('remove').disabled = !selected.length;
    el('remove').onclick = () => remove(selected);
    const groups = new Map();
    for (const row of rows) {
        const key = row.shopId ?? row.shopName;
        if (!groups.has(key)) groups.set(key,[]);
        groups.get(key).push(row);
    }
    el('shops').replaceChildren();
    for (const members of groups.values()) {
        const section = node('section','','sh-panel');
        const label = node('label','','sh-store');
        label.append(choose(node('input'), members),icon('store'),node('span',members[0].shopName));
        section.append(label,...members.map(row => itemLine(row,true)));
        el('shops').append(section);
    }
    el('next').disabled = !selected.length;
    recalculate();
    const replacement = el('cart').querySelectorAll('[aria-label]')[focusIndex];
    if (replacement && replacement.getAttribute('aria-label') === focusLabel) replacement.focus({preventScroll:true});
}

function recalculate() {
    const items = rows.filter(r => r.selected && !r.unavailable);
    const subtotal = items.reduce((sum,row) => sum + (row.lineTotal ?? row.price * row.quantity),0);
    const fee = cart ? 0 : delivery === 'express' ? 45000 : 30000;
    const saved = coupon ? Math.round(subtotal * 0.1) : 0;
    el('subtotal').textContent = money(subtotal);
    el('savings').textContent = money(-saved || 0);
    el('fee').textContent = cart ? 'Tính khi thanh toán' : money(fee);
    el('total').textContent = money(subtotal + fee - saved);
}

function renderCoupon() {
    el('discount').value = coupon ? 'UTE10' : '';
    el('discount').readOnly = coupon;
    el('apply').textContent = coupon ? 'Gỡ mã' : 'Áp dụng';
    el('feedback').textContent = coupon ? 'Đã áp dụng giảm 10% cho đơn thử.' : '';
    el('coupon').onsubmit = event => {
        event.preventDefault();
        if (!coupon && el('discount').value.trim().toUpperCase() !== 'UTE10') {
            el('feedback').textContent = 'Dùng mã thử UTE10 để giảm 10%.';
            return;
        }
        coupon = !coupon;
        sessionStorage.setItem(storageKey('discount'),String(coupon));
        renderCoupon();
        recalculate();
    };
}

function summaryLines() {
    el('lines').hidden = false;
    el('lines').replaceChildren(...rows.map(row => itemLine(row,false)));
    recalculate();
}

function renderSuccess() {
    const receipt = JSON.parse(sessionStorage.getItem(storageKey('demo')));
    if (!receipt || receipt.code !== new URLSearchParams(location.search).get('demo') || !receipt.items?.length) {
        return empty('Chưa có đơn thử trong phiên này','/cart','Xem giỏ hàng');
    }
    rows = receipt.items;
    delivery = receipt.delivery;
    coupon = receipt.coupon;
    el('success').hidden = false;
    el('receipt').hidden = false;
    el('coupon').hidden = true;
    el('order-code').textContent = receipt.code;
    el('shipping-name').textContent = labels[delivery];
    el('payment-name').textContent = labels[receipt.payment];
    el('copy-code').onclick = async () => {
        try {
            await navigator.clipboard.writeText(receipt.code);
            el('copied').textContent = 'Đã sao chép mã đơn thử.';
        } catch {
            el('copied').textContent = 'Hãy chọn mã để sao chép thủ công.';
        }
    };
    summaryLines();
}

async function finish(event) {
    event.preventDefault();
    if (busy) return;
    busy = true;
    el('submit').disabled = true;
    el('error').textContent = '';
    try {
        await reloadCart();
        const current = cartRows().filter(item => rows.some(row => row.cartItemId === item.cartItemId));
        if (version !== JSON.stringify(cartRows()) || current.length !== rows.length || current.some(row => row.unavailable)) {
            throw new Error('Giỏ hàng, giá hoặc tồn kho đã thay đổi. Vui lòng quay lại giỏ hàng để kiểm tra.');
        }
        // The demonstration never serializes the recipient fields or calls an order/payment endpoint.
        const code = 'DEMO-' + Date.now().toString(36).toUpperCase();
        const payment = el('checkout').elements.payment.value;
        sessionStorage.setItem(storageKey('demo'), JSON.stringify({code, payment, delivery, coupon, items:current}));
        el('checkout').reset();
        location.assign('/order-success?demo=' + code);
    } catch (error) {
        el('error').textContent = error.message || 'Không thể tạo đơn thử. Vui lòng thử lại.';
        el('submit').disabled = false;
        busy = false;
    }
}

async function init() {
    const title = cart ? 'Giỏ hàng' : checkout ? 'Thanh toán' : 'Đặt hàng thử thành công';
    el('current').textContent = title;
    document.title = title + ' | UTECommerce';
    el('back-cart').hidden = cart;
    el('status').textContent = '';
    const user = await profile;
    if (user && !user.roles.includes('CUSTOMER')) return empty('Chức năng dành cho khách hàng','/products','Tiếp tục mua sắm');
    if (!user && (checkout || success)) return empty('Vui lòng đăng nhập trước khi thanh toán','/login?next=/cart','Đăng nhập');
    if (success) {
        el('layout').hidden = false;
        renderSuccess();
        return;
    }
    el('heading').textContent = cart ? 'Giỏ hàng của bạn' : 'Thanh toán đơn hàng';
    el('heading').hidden = false;
    el('status').textContent = 'Đang kiểm tra giá và tồn kho…';
    await cartReady;
    const items = cartRows();
    version = JSON.stringify(items);
    const ids = checkout ? JSON.parse(sessionStorage.getItem(storageKey('checkout')) || '[]') : [];
    rows = await refresh(cart ? items : items.filter(row => ids.includes(row.cartItemId)));
    const guestSelection = signedIn && cart && JSON.parse(sessionStorage.getItem('ute-shop:guest:selection'));
    for (const row of rows) {
        if (guestSelection) row.selected = guestSelection.includes(row.variantId);
        if (row.unavailable) row.selected = false;
    }
    if (guestSelection) sessionStorage.removeItem('ute-shop:guest:selection');
    el('status').textContent = '';
    coupon = sessionStorage.getItem(storageKey('discount')) === 'true';
    renderCoupon();
    el('layout').hidden = false;
    if (cart) {
        el('cart').hidden = false;
        el('next').hidden = false;
        if (signedIn) el('local').textContent = 'Giỏ hàng được lưu trong tài khoản của bạn.';
        el('next').onclick = () => {
            try { beginCheckout(rows.filter(row => row.selected && !row.unavailable)); }
            catch (error) { el('error').textContent = error.message; }
        };
        renderCart();
    } else if (checkout) {
        if (!rows.length || rows.length !== ids.length || rows.some(row => row.unavailable)) {
            return empty('Chọn sản phẩm còn hàng trước khi thanh toán','/cart','Quay lại giỏ hàng');
        }
        el('checkout').hidden = false;
        el('submit').hidden = false;
        el('back').hidden = false;
        el('checkout').onchange = () => {
            delivery = el('checkout').elements.delivery.value;
            recalculate();
        };
        el('checkout').onsubmit = finish;
        summaryLines();
    }
}

window.addEventListener('storage', event => {
    if (cart && !signedIn && event.key === storageKey('cart')) location.reload();
});
init().catch(error => empty(error.message || 'Chưa thể tải dữ liệu mua sắm',location.pathname,'Thử lại'));
