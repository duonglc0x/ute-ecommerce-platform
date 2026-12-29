import {cartReady, reloadCart, request, storageKey} from './basket.js';

const addressText = a => [a.addressDetail,a.ward,a.district,a.province].filter(Boolean).join(', ');
const receiver = a => a.receiverName + ' · ' + a.receiverPhone;
const valid = id => Number.isSafeInteger(id) && id > 0;

export async function openOrder({el,node,money,empty,media,success}) {
    const selection = storageKey('checkout');
    const pendingKey = storageKey('pending-order');
    const notes = new Map();

    function summary(data) {
        el('subtotal').textContent = money(data.subtotal);
        el('savings').textContent = money(-data.discountAmount || 0);
        el('fee').textContent = money(data.shippingFee);
        el('total').textContent = money(data.totalAmount);
    }

    function parcel(shop) {
        const block = node('section','','sh-package');
        block.append(node('h3',shop.shopName));
        for (const item of shop.items) {
            const line = node('div','','sh-line');
            const info = node('div','','sh-info');
            info.append(node('b',item.productName),
                node('small',[item.sku,item.variantName].filter((v,i,a) => v && a.indexOf(v) === i).join(' · ')),
                node('small',money(item.unitPrice) + ' × ' + item.quantity));
            line.append(media(item),info,node('strong',money(item.lineTotal ?? item.totalPrice)));
            block.append(line);
        }
        if (!success) {
            const label = node('label','','sh-choice');
            const radio = node('input');
            radio.type = 'radio';
            radio.name = 'shipping-' + shop.shopId;
            radio.value = shop.shippingMethod;
            radio.checked = true;
            label.append(radio,node('span','Giao hàng tiêu chuẩn'),node('strong',money(shop.shippingFee)));
            const note = node('textarea');
            note.maxLength = 500;
            note.rows = 2;
            note.placeholder = 'Ghi chú cho cửa hàng (nếu có)';
            note.setAttribute('aria-label','Ghi chú cho ' + shop.shopName);
            note.value = notes.get(shop.shopId) ?? shop.note;
            note.oninput = () => notes.set(shop.shopId,note.value);
            block.append(label,note);
        } else {
            block.append(node('p','Phí giao hàng · ' + money(shop.shippingFee)));
            if (shop.note) block.append(node('p',shop.note,'sh-note'));
        }
        block.append(node('p','Tổng của shop · ' + money(shop.totalAmount),'text-end fw-semibold mt-2'));
        return block;
    }

    function show(data) {
        el('packages').replaceChildren(...data.shops.map(parcel));
        summary(data);
        el('layout').hidden = false;
        el('status').textContent = '';
    }

    if (success) {
        const id = new URLSearchParams(location.search).get('orderId');
        if (!/^[1-9]\d*$/.test(id) || !valid(Number(id))) return empty('Mã đơn không hợp lệ','/account/orders','Đơn hàng của tôi');
        el('status').textContent = 'Đang tải đơn hàng…';
        let order;
        try {
            order = await request('customer/orders/' + id);
        } catch (error) {
            return empty(error.status === 404 ? 'Không tìm thấy đơn hàng của bạn.' : error.message,'/account/orders','Đơn hàng của tôi');
        }
        el('current').textContent = 'Đặt hàng thành công';
        document.title = 'Đặt hàng thành công | UTECommerce';
        el('placed').textContent = 'Đặt lúc ' + new Date(order.createdAt).toLocaleString('vi-VN');
        el('order-code').textContent = order.orderCode;
        el('recipient').textContent = receiver(order.delivery);
        el('destination').textContent = addressText(order.delivery);
        const states = {PENDING:'Chờ thanh toán',SUCCESS:'Đã thanh toán',FAILED:'Thất bại',
            CANCELLED:'Đã hủy',REFUNDED:'Đã hoàn tiền',PARTIALLY_REFUNDED:'Đã hoàn một phần'};
        el('payment-name').textContent = order.paymentMethod + ' · ' + (states[order.paymentStatus] || order.paymentStatus);
        el('detail').href = '/account/orders/' + id;
        el('copy-code').onclick = async () => {
            try {
                await navigator.clipboard.writeText(order.orderCode);
                el('copied').textContent = 'Đã sao chép mã đơn hàng.';
            } catch { el('copied').textContent = 'Hãy chọn mã để sao chép thủ công.'; }
        };
        show(order);
        el('receipt').hidden = el('success').hidden = false;
        return;
    }

    const ids = JSON.parse(sessionStorage.getItem(selection) || '[]');
    let pending = JSON.parse(sessionStorage.getItem(pendingKey) || 'null');
    const submit = el('submit');
    const editor = el('address-form');
    const panel = el('checkout');
    let preview;
    let editing;
    let busy = false;
    el('heading').hidden = false;
    el('heading').textContent = 'Thanh toán đơn hàng';

    function controls() {
        panel.inert = busy || !!pending;
        el('addresses').inert = !editor.hidden;
        el('add').disabled = !editor.hidden;
        el('edit').disabled = !editor.hidden || !preview?.address;
        submit.disabled = busy || !pending && (!preview?.canPlaceOrder || !editor.hidden);
        submit.textContent = busy ? 'Đang xử lý…' : pending ? 'Gửi lại yêu cầu trước' : 'Đặt hàng COD';
    }

    function edit(address) {
        editing = address?.id;
        editor.reset();
        for (const name of ['receiverName','receiverPhone','province','district','ward','addressDetail']) {
            editor.elements[name].value = address?.[name] || '';
        }
        editor.elements.isDefault.checked = !!address?.isDefault;
        el('address-error').textContent = '';
        editor.hidden = false;
        controls();
        editor.elements.receiverName.focus();
    }

    function displayAddresses() {
        const list = el('addresses');
        list.replaceChildren();
        if (!preview.addresses.length) list.append(node('p','Hãy thêm địa chỉ để đặt hàng.'));
        for (const address of preview.addresses) {
            const label = node('label','','sh-choice');
            const option = node('input');
            option.type = 'radio';
            option.name = 'address';
            option.checked = address.id === preview.address?.id;
            option.onchange = () => refresh(address.id);
            const text = node('span',receiver(address) + (address.isDefault ? ' · Mặc định' : ''));
            text.append(node('small',addressText(address),'sh-note'));
            label.append(option,text);
            list.append(label);
        }
        el('edit').hidden = !preview.address;
    }

    el('add').onclick = () => edit();
    el('edit').onclick = () => edit(preview.address);
    el('cancel').onclick = () => { editor.hidden = true; controls(); };
    editor.onsubmit = async event => {
        event.preventDefault();
        if (busy) return;
        busy = true;
        controls();
        try {
            const body = Object.fromEntries(new FormData(editor));
            body.isDefault = editor.elements.isDefault.checked;
            const address = await request('customer/addresses' + (editing ? '/' + editing : ''),editing ? 'PUT' : 'POST',body);
            editor.hidden = true;
            await refresh(address.id);
        } catch (error) {
            el('address-error').textContent = error.status === 400 ? 'Vui lòng kiểm tra các trường địa chỉ.' : error.message;
        } finally { busy = false; controls(); }
    };

    async function refresh(addressId, message = '') {
        busy = true;
        controls();
        el('status').textContent = 'Đang kiểm tra giá và tồn kho…';
        try {
            preview = await request('customer/checkout/preview','POST',{cartItemIds:ids,addressId,paymentMethod:'COD'});
            show(preview);
            displayAddresses();
            el('error').textContent = message;
        } catch (error) {
            preview = null;
            el('status').textContent = '';
            const problem = error.status === 404 ? 'Địa chỉ hoặc sản phẩm đã thay đổi. Vui lòng chọn lại.' : error.message;
            if (el('layout').hidden) return empty(problem,'/cart','Quay lại giỏ hàng');
            el('error').textContent = problem;
            const retry = node('button','Tải lại báo giá','sh-button');
            retry.onclick = () => refresh(addressId);
            el('error').append(retry);
        } finally { busy = false; controls(); }
    }

    function unresolved() {
        el('layout').hidden = false;
        el('error').textContent = 'Chưa nhận được kết quả. Kiểm tra Đơn hàng của tôi hoặc gửi lại đúng yêu cầu trước.';
        const history = node('a','Đơn hàng của tôi','sh-button');
        history.href = '/account/orders';
        el('error').append(history);
        if (!preview) {
            panel.hidden = true;
            el('subtotal').closest('dl').hidden = true;
        }
        controls();
    }

    submit.onclick = async () => {
        if (busy || submit.disabled) return;
        if (!confirm(pending ? 'Gửi lại yêu cầu trước với cùng mã để tránh đặt trùng?' :
                'Xác nhận đặt hàng COD với tổng tiền ' + money(preview.totalAmount) + '?')) return;
        busy = true;
        controls();
        try {
            if (!pending) {
                const shops = preview.shops.map(({shopId,shippingMethod}) =>
                    ({shopId,shippingMethod,note:notes.get(shopId) || ''}));
                const body = {cartItemIds:ids,addressId:preview.address.id,paymentMethod:'COD',shops,quote:preview.quote};
                const attempt = {key:crypto.randomUUID(),body};
                sessionStorage.setItem(pendingKey,JSON.stringify(attempt));
                pending = attempt;
            }
            const result = await request('customer/orders','POST',pending.body,pending.key);
            if (!valid(result.orderId)) throw new Error();
            sessionStorage.removeItem(pendingKey);
            if (JSON.stringify(ids) === JSON.stringify(pending.body.cartItemIds)) sessionStorage.removeItem(selection);
            await reloadCart().catch(() => {}); // The receipt page reloads the header independently.
            location.replace('/order-success?orderId=' + result.orderId);
        } catch (error) {
            busy = false;
            if (!pending) {
                el('error').textContent = 'Cần trình duyệt hỗ trợ kết nối an toàn và lưu trữ phiên để đặt hàng.';
            } else if ([400,403,404,409].includes(error.status)) {
                const address = pending.body.addressId;
                sessionStorage.removeItem(pendingKey);
                pending = null;
                if (!preview) return location.replace('/cart');
                await refresh(address,error.message);
            } else {
                unresolved();
            }
            controls();
        }
    };

    if (pending) return unresolved();
    if (!Array.isArray(ids) || !ids.length || !ids.every(valid) || new Set(ids).size !== ids.length) {
        return empty('Chọn sản phẩm trước khi thanh toán','/cart','Quay lại giỏ hàng');
    }
    await cartReady;
    await refresh();
}
