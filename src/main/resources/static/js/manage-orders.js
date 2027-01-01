import {icon, portalRequest, table} from './portal.js';
import {esc, money, byId, field, select} from './manage-ui.js';
import {statusNames, shipmentNames, requestNames, badge, time, paymentLabel} from './order-display.js';
import {actionButtons, openOrder, runAction} from './manage-order-detail.js';

const statuses = {orders:statusNames, shipments:{...shipmentNames,COD_PENDING:'Đã giao, chờ thu COD'}, cancellations:requestNames};
const statsNames = {
    orders:{TOTAL:'Tổng đơn hàng',...statusNames,PENDING_CANCELLATION:'Yêu cầu hủy đang chờ'},
    shipments:{TOTAL:'Tổng vận đơn',...shipmentNames,COD_PENDING:'Chờ thu COD',COD_COLLECTED:'Đã thu COD'},
    cancellations:{TOTAL:'Tổng yêu cầu',...requestNames}
};
const hints = {
    orders:'Mã đơn hoặc người nhận', shipments:'Mã vận đơn hoặc mã đơn', cancellations:'Mã đơn'
};

function stats(section, counts, manager) {
    const links = Object.entries(statsNames[section]).map(([key,label]) => {
        const value = (counts[key] || 0).toLocaleString('vi-VN');
        const body = `<span>${label}</span><b>${value}</b>`;
        if (key === 'PENDING_CANCELLATION') return `<a href="${manager ? '/manager/cancellations?status=PENDING' : '#cancellations'}">${body}</a>`;
        if (key.startsWith('COD_')) return `<div>${body}</div>`;
        return `<button type="button" data-filter="${key === 'TOTAL' ? '' : key}">${body}</button>`;
    });
    return `<div class="ord-stats" data-section="${section}" aria-label="Thống kê">${links.join('')}</div>`;
}

function filters(section, query, manager) {
    const dropdown = (name,title,options) => select(name,title,[['','Tất cả'],...Object.entries(options)],query.get(name));
    return `<form class="ord-filters" role="search">
        <label class="ord-query">Từ khóa<input name="q" type="search" placeholder="${hints[section]}"
            maxlength="255" value="${esc(query.get('q'))}"></label>
        ${dropdown('status','Trạng thái',statuses[section])}
        ${dropdown('paymentMethod','Thanh toán',{COD:'COD',VIETQR:'VietQR'})}
        ${manager ? `<label>Cửa hàng<input id="shop-id" name="shopId" list="shop-options" autocomplete="off"
            placeholder="Tìm tên hoặc mã" pattern="[1-9][0-9]*" maxlength="255"
            value="${esc(query.get('shopId'))}"><datalist id="shop-options"></datalist></label>` : ''}
        ${field('from','Từ ngày',query.get('from'),'type="date"')}
        ${field('to','Đến ngày',query.get('to'),'type="date"')}
        <div class="ord-tools"><button type="submit" class="gold">${icon('search')}Lọc</button>
        <button type="button" data-reset>Đặt lại</button></div>
    </form>`;
}

const sub = value => `<small>${esc(value)}</small>`;
const codes = p => `<b>${esc(p.shopOrderCode)}</b>${sub(p.orderCode)}`;
const recipient = p => esc(p.receiverName) + sub(p.receiverPhone) + sub(p.address);
const billing = p => `<b>${money(p.totalAmount)}</b>${sub(p.paymentMethod)}${paymentLabel(p.paymentMethod,p.paymentStatus)}`;

export function orderTable(role,section,items) {
    const tools = (p,i) => {
        const request = section === 'cancellations' ? p : null;
        const label = role === 'seller' && p.shipment ? 'Theo dõi vận chuyển' : 'Xem chi tiết';
        const buttons = section === 'orders' && role === 'manager' ? '' : actionButtons(role,p,request);
        return `<div class="ord-tools" data-row="${i}">${buttons}
            <button type="button" data-open>${label}</button></div>`;
    };
    if (section === 'cancellations') {
        return table(['Yêu cầu','Đơn hàng','Khách hàng','Lý do','Trạng thái','Thao tác'],items.map((r,i) => [
            `<b>#${r.id}</b>${sub(time(r.createdAt))}`,codes(r)+sub(r.shopName),esc(r.customerName),esc(r.reason),
            badge(r.status,requestNames)+sub(r.reviewerName)+sub(r.responseNote),tools(r,i)
        ]));
    }
    if (section === 'shipments') {
        return table(['Vận đơn','Đơn cửa hàng','Người nhận','Trạng thái','Thu hộ','Thao tác'],items.map((p,i) => [
            `<b>${esc(p.shipment.trackingNumber)}</b>${sub(p.shipment.carrier)}${sub(time(p.shipment.shippedAt))}`,
            codes(p)+sub(p.shopName),recipient(p),badge(p.shipment.status,shipmentNames),
            p.paymentMethod === 'COD' ? billing(p) : 'VietQR',tools(p,i)
        ]));
    }
    return table(['Đơn hàng','Người nhận','Số lượng','Thanh toán','Trạng thái','Thao tác'],items.map((p,i) => [
        codes(p)+sub(p.shopName)+sub(time(p.createdAt)),recipient(p),p.quantity,billing(p),
        badge(p.status) + (p.hasPendingCancellation ? sub('Chờ duyệt hủy') : '')
            + (p.shipment ? sub(shipmentNames[p.shipment.status]) : ''),tools(p,i)
    ]));
}

function pager(page,pages,total) {
    return `<nav class="pager" aria-label="Phân trang">
        <span>${total.toLocaleString('vi-VN')} kết quả ${pages ? `· Trang ${page + 1} / ${pages}` : ''}</span>
        <div class="ord-tools">
            <button type="button" data-reload>Tải lại danh sách</button>
            ${page ? `<button type="button" data-page="${page - 1}">Trước</button>` : ''}
            ${page + 1 < pages ? `<button type="button" data-page="${page + 1}">Sau</button>` : ''}
        </div></nav>`;
}

let timer;
function toast(text) {
    byId('ops-toast').textContent = text;
    clearTimeout(timer);
    timer = setTimeout(() => byId('ops-toast').textContent = '',4000);
}

export function showOrders(container,role,section,wireShopFilter) {
    const manager = role === 'manager';
    const board = document.createElement('div');
    board.className = 'ord-board';
    container.replaceChildren(board);
    const active = () => board.isConnected;
    let query = new URLSearchParams();
    if (manager) {
        const input = new URLSearchParams(location.search);
        for (const key of ['page','q','shopId','status','paymentMethod','from','to']) {
            if (input.get(key)) query.set(key,input.get(key));
        }
    }
    let rows = [];
    function updated(text) {
        if (!active()) return;
        toast(text);
        load();
    }
    async function load() {
        board.setAttribute('aria-busy','true');
        board.innerHTML = '<p role="status">Đang tải…</p>';
        if (manager) history.replaceState(null,'',location.pathname + (query.size ? '?' + query : ''));
        try {
            const page = Number(query.get('page') || 0);
            const data = await portalRequest(role + '/' + section + '?' + query);
            if (!active()) return;
            if (page > 0 && page >= data.totalPages) {
                query.set('page',Math.max(0,data.totalPages - 1));
                return await load();
            }
            rows = data.items;
            board.innerHTML = stats(section,data.stats,manager) + `<section class="panel sheet">
                ${filters(section,query,manager)}<p role="status"></p>
                ${orderTable(role,section,rows)}${pager(page,data.totalPages,data.totalElements)}</section>`;
            for (const tab of board.querySelectorAll('[data-filter]')) {
                if (tab.dataset.filter === (query.get('status') || '')) tab.setAttribute('aria-current','true');
            }
            wireShopFilter?.();
            board.querySelector('form').onsubmit = event => {
                event.preventDefault();
                query = new URLSearchParams();
                for (const [key,value] of new FormData(event.currentTarget)) if (value.trim()) query.set(key,value.trim());
                load();
            };
        } catch (error) {
            board.innerHTML = `<p role="alert">${esc(error.message)}</p>
                <div class="ord-tools"><button type="button" data-reload>Thử lại</button>
                <button type="button" data-reset>Đặt lại bộ lọc</button>
                ${manager ? '' : '<a href="/manage#shopProfile">Kiểm tra cửa hàng</a>'}</div>`;
        } finally {
            board.removeAttribute('aria-busy');
        }
    }

    board.onclick = async event => {
        const button = event.target.closest('button[type=button]');
        if (!button || button.disabled || board.hasAttribute('aria-busy')) return;
        const {reset,reload,page,filter,operation} = button.dataset;
        if (reset != null) query = new URLSearchParams();
        else if (page != null) query.set('page',page);
        else if (filter != null) {
            query.delete('page');
            if (filter) query.set('status',filter);
            else query.delete('status');
        } else if (reload == null) {
            const row = rows[button.closest('[data-row]').dataset.row];
            const feedback = board.querySelector('[role=status]');
            if (operation) return runAction(button,role,row,row,updated,active,feedback);
            const panel = board.querySelector('section');
            panel.inert = true;
            feedback.textContent = 'Đang tải chi tiết…';
            try {
                await openOrder(role,section,row,updated,active);
                feedback.textContent = '';
            } catch (error) {
                feedback.textContent = error.message;
            } finally {
                panel.inert = false;
            }
            return;
        }
        load();
        if (page != null) board.scrollIntoView({block:'start'});
    };
    load();
}
