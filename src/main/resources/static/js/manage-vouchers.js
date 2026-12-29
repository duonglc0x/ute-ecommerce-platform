import {byId,esc,money,number,field,select,modal,button} from './manage-ui.js';

const date = utc => new Date(utc + 'Z').toLocaleString('vi-VN',{dateStyle:'short',timeStyle:'short'});
const statuses = [['ACTIVE','Hoạt động'],['INACTIVE','Tạm ẩn']];
function localTime(utc) {
    if (!utc) return '';
    const value = new Date(utc + 'Z');
    return new Date(value.getTime() - value.getTimezoneOffset()*60000).toISOString().slice(0,19);
}

export function voucherCells(row,badge,actions) {
    const discount = row.discountType === 'PERCENT' ? row.discountValue + '%' : money(row.discountValue);
    const active = row.status === 'ACTIVE';
    const schedule = Date.parse(row.endAt + 'Z') <= Date.now() ? 'Đã hết hạn' :
        Date.parse(row.startAt + 'Z') > Date.now() ? 'Sắp bắt đầu' : '';
    return [
        `<b>${esc(row.code)}</b><span class="sub">${esc(row.name)}</span>`,
        `<b class="money">${discount}</b><span class="sub">Từ ${money(row.minOrderValue)}</span>`,
        `${row.usedCount} / ${row.usageLimit ?? '∞'}`,
        `${badge(active ? 'ACTIVE' : 'INACTIVE')}<span class="sub">${schedule || 'Đến ' + date(row.endAt)}</span>`,
        actions(button('edit','Chi tiết / Sửa'),button('toggle',active ? 'Tắt' : 'Bật'),button('usages','Lịch sử'))
    ];
}

async function usages({api,path,row,pager,current},page=0) {
    const data = await api(path + '/usages?page=' + page);
    if (!current()) return;
    const labels = {APPLIED:'Đã áp dụng',RELEASED:'Đã hoàn lượt',CANCELLED:'Đã hủy'};
    const cards = data.items.map(entry => `<section class="block">
        <div class="between"><b>${esc(entry.orderCode)}</b><strong>${money(entry.discountAmount)}</strong></div>
        ${entry.shopOrderCode ? '<p>' + esc(entry.shopOrderCode) + '</p>' : ''}
        <span class="sub">${date(entry.usedAt)} · ${esc(labels[entry.status] || entry.status)}</span>
    </section>`).join('');
    modal('Lịch sử sử dụng · ' + row.code,cards ? cards + pager(null,data.totalPages,page) : '<p>Chưa có lượt sử dụng.</p>');
    byId('fields').onclick = event => {
        const action = event.target.dataset.action;
        if (action === 'next' || action === 'prev') {
            usages({api,path,row,pager,current},page + (action === 'next' ? 1 : -1))
                .catch(error => byId('form-error').textContent = error.message);
        }
    };
}

function products(api,base,selected,pager) {
    const search = byId('voucher-search');
    const chips = byId('voucher-selection');
    const list = byId('voucher-results');
    const pages = byId('voucher-pages');
    const labels = new Map();
    let revision = 0;
    let query = '';

    function update() {
        chips.innerHTML = [...selected].map(id =>
            `<button type="button" data-remove="${id}">${esc(labels.get(id) || 'Sản phẩm #' + id)} ×</button>`).join('') ||
            '<span class="sub">Áp dụng cho tất cả sản phẩm.</span>';
    }
    chips.onclick = event => {
        const id = Number(event.target.dataset.remove);
        if (!selected.delete(id)) return;
        const input = list.querySelector('input[value="' + id + '"]');
        if (input) input.checked = false;
        update();
    };
    list.onchange = event => {
        const input = event.target;
        if (input.checked) selected.add(Number(input.value));
        else selected.delete(Number(input.value));
        update();
    };
    async function load(page) {
        const request = ++revision;
        list.textContent = 'Đang tải sản phẩm…';
        pages.replaceChildren();
        try {
            const data = await api(base + '?' + new URLSearchParams({page,q:query}));
            if (request !== revision || !list.isConnected) return;
            list.innerHTML = data.items.map(item => {
                const label = item.name + (item.shopName ? ' · ' + item.shopName : '');
                labels.set(item.id,label);
                return `<label><input type="checkbox" value="${item.id}" ${selected.has(item.id) ? 'checked' : ''}>${esc(label)}</label>`;
            }).join('') || '<p>Không tìm thấy sản phẩm.</p>';
            if (data.totalPages > 1) pages.innerHTML = pager(data.totalElements,data.totalPages,page);
            pages.onclick = event => {
                if (event.target.dataset.action === 'next') load(page + 1);
                if (event.target.dataset.action === 'prev') load(page - 1);
            };
            update();
        } catch (error) {
            list.textContent = error.message;
        }
    }
    byId('voucher-search-button').onclick = () => {
        query = search.value.trim();
        load(0);
    };
    search.onkeydown = event => {
        if (event.key === 'Enter') {
            event.preventDefault();
            byId('voucher-search-button').click();
        }
    };
    update();
    load(0);
}

export async function voucherActions(context) {
    const {action,row,path,api,persist,pager,current} = context;
    if (action === 'usages') return usages(context);
    if (action === 'toggle') {
        const status = row.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';
        return modal((status === 'ACTIVE' ? 'Bật ' : 'Tắt ') + row.code + '?',
            '<p>Thao tác này giữ nguyên lịch sử của mã giảm giá.</p>','Xác nhận',
            () => persist(path + '/status','PATCH',{status}));
    }

    const data = row ? await api(path) : {};
    if (!current()) return;
    const selected = new Set(data.productIds || []);
    const valueAttrs = 'type="number" step="0.01" max="9999999999999.99"';
    const countAttrs = 'type="number" min="1" max="2147483647" step="1"';
    modal(row ? 'Chỉnh sửa · ' + data.code : 'Tạo mã giảm giá',`
        <section class="block grid">
            ${field('code','Mã giảm giá',data.code,'required maxlength="50"')}
            ${field('name','Tên chương trình',data.name,'required maxlength="255"')}
            ${select('discountType','Hình thức',[['PERCENT','Phần trăm (%)'],['FIXED','Số tiền cố định (₫)']],data.discountType,true)}
            ${field('discountValue','Giá trị giảm',data.discountValue,valueAttrs + ' min="0.01" required')}
            ${field('maxDiscount','Giảm tối đa (₫)',data.maxDiscount ?? '',valueAttrs + ' min="0.01" placeholder="Không giới hạn"')}
            ${field('minOrderValue','Đơn tối thiểu (₫)',data.minOrderValue ?? 0,valueAttrs + ' min="0" required')}
            ${field('usageLimit','Tổng số lượt',data.usageLimit ?? '',countAttrs + ' placeholder="Không giới hạn"')}
            ${field('perUserLimit','Số lượt mỗi khách',data.perUserLimit ?? 1,countAttrs + ' required')}
            ${field('startAt','Bắt đầu',localTime(data.startAt),'type="datetime-local" step="1" required')}
            ${field('endAt','Kết thúc',localTime(data.endAt),'type="datetime-local" step="1" required')}
            ${select('status','Trạng thái',statuses,data.status,true)}
            <p class="sub">Thời gian theo múi giờ thiết bị · ${esc(Intl.DateTimeFormat().resolvedOptions().timeZone)}</p>
        </section>
        <section class="block stack">
            <div class="line">
                <label>Sản phẩm áp dụng<input id="voucher-search" type="search" maxlength="255" placeholder="Tìm theo tên hoặc SKU"></label>
                <button type="button" id="voucher-search-button">Tìm sản phẩm</button>
            </div>
            <div id="voucher-selection" class="chips voucher-selected" aria-live="polite"></div>
            <div id="voucher-results" class="voucher-products" aria-live="polite"></div>
            <div id="voucher-pages"></div>
        </section>`,'Lưu',fields => {
            if (selected.size > 500) throw new Error('Chọn tối đa 500 sản phẩm.');
            fields.code = fields.code.trim().toUpperCase();
            fields.name = fields.name.trim();
            if (!fields.code || !fields.name) throw new Error('Vui lòng nhập mã và tên chương trình.');
            for (const key of ['usageLimit','perUserLimit','discountValue','maxDiscount','minOrderValue']) {
                fields[key] = number(fields[key]);
            }
            for (const key of ['startAt','endAt']) fields[key] = new Date(fields[key]).toISOString().slice(0,-1);
            if (fields.startAt >= fields.endAt) throw new Error('Thời gian kết thúc phải sau thời gian bắt đầu.');
            return persist(path,row ? 'PUT' : 'POST',{...fields,productIds:[...selected]});
        },true);
    const inputs = byId('edit-form').elements;
    inputs.discountType.onchange = () => {
        inputs.discountValue.max = inputs.discountType.value === 'PERCENT' ? '100' : '9999999999999.99';
    };
    inputs.discountType.onchange();
    products(api,path.startsWith('/seller/') ? '/seller/products' : '/admin/products',selected,pager);
}
