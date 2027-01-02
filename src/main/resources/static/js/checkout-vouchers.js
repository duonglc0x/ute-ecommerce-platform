import {formatTime} from './date-time.js';
import {request} from './basket.js';

export function voucherPicker({el,node,money,apply}) {
    const dialog = el('offers');
    let revision = 0;
    dialog.onclose = () => { revision++; };

    async function choose(shop, input) {
        const ticket = ++revision;
        const list = el('options');
        el('offers-title').textContent = 'Mã giảm giá · ' + (shop?.shopName || 'Toàn sàn');
        list.textContent = 'Đang tìm mã giảm giá…';
        dialog.showModal();
        try {
            const result = await request('customer/vouchers/available' + (shop ? '?shopId=' + shop.shopId : ''));
            if (ticket !== revision) return;
            list.textContent = result.length ? '' : 'Hiện chưa có mã giảm giá khả dụng.';
            for (const voucher of result) {
                const card = node('article');
                const value = voucher.discountType === 'PERCENT' ? voucher.discountValue + '%' : money(voucher.discountValue);
                const cap = voucher.maxDiscount == null ? '' : ', tối đa ' + money(voucher.maxDiscount);
                const products = voucher.productIds?.length ? ' · Chỉ áp dụng cho sản phẩm chỉ định' : '';
                const expiry = formatTime(voucher.endAt + 'Z');
                const select = node('button','Chọn mã','sh-button sh-navy');
                select.onclick = () => {
                    dialog.close();
                    input.value = voucher.code;
                    input.form.requestSubmit();
                };
                card.append(node('h3',voucher.code + ' · ' + voucher.name),
                    node('p','Giảm ' + value + cap),
                    node('p','Từ ' + money(voucher.minOrderValue) + products,'sh-note'),
                    node('p','Hạn dùng · ' + expiry,'sh-note'),select);
                list.append(card);
            }
        } catch (error) {
            if (ticket === revision) list.textContent = error.message;
        }
    }

    return (shop, applied, draft) => {
        const label = shop ? 'Mã của cửa hàng' : 'Mã toàn sàn';
        const form = node('form','','sh-voucher');
        const header = node('div');
        const row = node('div');
        const name = node('label',label,'fw-semibold');
        const input = node('input');
        name.htmlFor = input.id = 'sh-code-' + (shop?.shopId || 'platform');
        input.maxLength = 50;
        input.autocomplete = 'off';
        input.placeholder = 'Nhập mã giảm giá';
        input.value = applied?.code || draft || '';
        input.readOnly = !!applied;
        input.required = !applied;
        input.name = 'voucher';
        input.dataset.scope = shop?.shopId || '';
        const browse = node('button','Chọn mã','sh-link');
        browse.type = 'button';
        browse.onclick = () => choose(shop,input);
        if (!shop) name.className = 'visually-hidden';
        header.append(name,browse);
        browse.hidden = !!applied;
        row.append(input,node('button',applied ? 'Gỡ mã' : 'Áp dụng','sh-button sh-navy'));
        form.append(header,row);
        if (applied) form.append(node('p','Đã giảm ' + money(applied.discountAmount),'sh-note sh-saving'));
        const error = node('p','','text-danger mt-1');
        error.setAttribute('role','alert');
        form.append(error);
        form.onsubmit = event => {
            event.preventDefault();
            const code = input.value.trim().toUpperCase();
            if (!applied && !code) {
                error.textContent = 'Vui lòng nhập mã giảm giá.';
                input.focus();
                return;
            }
            error.textContent = '';
            apply(shop?.shopId,applied ? null : code,error);
        };
        return form;
    };
}
