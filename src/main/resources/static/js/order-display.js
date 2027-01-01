import {esc, money} from './manage-ui.js';
import {icon} from './portal.js';

export const statusNames = {
    PENDING:'Chờ xác nhận', CONFIRMED:'Đã xác nhận', PROCESSING:'Đang chuẩn bị',
    SHIPPING:'Đang giao', DELIVERED:'Đã giao', COMPLETED:'Hoàn thành',
    CANCELLED:'Đã hủy', RETURNED:'Đã trả hàng'
};
export const shipmentNames = {
    PENDING:'Chờ gửi', IN_TRANSIT:'Đang vận chuyển', OUT_FOR_DELIVERY:'Đang giao đến khách',
    DELIVERED:'Giao thành công', FAILED:'Giao thất bại', CANCELLED:'Đã hủy'
};
export const requestNames = {PENDING:'Chờ duyệt', APPROVED:'Đã duyệt', REJECTED:'Đã từ chối', CANCELLED:'Đã rút'};
export const paymentNames = {
    PENDING:'Chờ thanh toán', SUCCESS:'Đã thanh toán', PAID:'Đã thanh toán', FAILED:'Thanh toán thất bại',
    CANCELLED:'Đã hủy', PARTIALLY_REFUNDED:'Hoàn tiền một phần', REFUNDED:'Đã hoàn tiền'
};

export const time = value => value ? new Date(value).toLocaleString('vi-VN',{dateStyle:'short',timeStyle:'short'}) : '—';
export const badge = (status, labels = statusNames) =>
    `<span class="ord-badge" data-status="${esc(status)}">${esc(labels[status] || status)}</span>`;

export function paymentLabel(method, status) {
    if (method === 'COD' && status === 'SUCCESS') return 'Đã thu COD';
    if (method === 'COD' && status === 'PENDING') return 'Chưa thu COD';
    return esc(paymentNames[status] || status);
}

export function refund(parcel) {
    if (!parcel.refundStatus) return '';
    const states = {PENDING:'Chờ hoàn tiền', SUCCESS:'Đã hoàn tiền', FAILED:'Hoàn tiền thất bại', CANCELLED:'Đã hủy hoàn tiền'};
    return `<p><strong>${esc(states[parcel.refundStatus] || parcel.refundStatus)}</strong> · ${money(parcel.refundAmount)}</p>`;
}

const symbols = {PENDING:'orders', CONFIRMED:'review', PROCESSING:'products', SHIPPING:'shipments',
    DELIVERED:'store', COMPLETED:'done', CANCELLED:'cancellations', RETURNED:'inventory'};

export function historyTimeline(history) {
    if (!history?.length) return '<p>Chưa có lịch sử đơn hàng.</p>';
    return `<ol class="ord-events" aria-label="Tiến trình đơn hàng">${history.map(event => `<li>
        <span class="ord-marker">${icon(symbols[event.newStatus] || 'orders')}</span>
        <div><b>${esc(event.newStatus === 'PENDING' ? 'Đã đặt hàng' : statusNames[event.newStatus] || event.newStatus)}</b>
        <time>${time(event.createdAt)}</time><p>${esc(event.note)}</p></div></li>`).join('')}</ol>`;
}

export function tracking(shipment) {
    if (!shipment) return '';
    const events = shipment.events || [];
    const last = events.findLast(e => e.location);
    return `<section class="ord-tracking">
        <div class="ord-between"><strong>${esc(shipment.carrier)} · ${esc(shipment.trackingNumber)}</strong>
            ${badge(shipment.status,shipmentNames)}</div>
        ${shipment.shippedAt ? `<p>Ngày gửi · ${time(shipment.shippedAt)}</p>` : ''}
        ${last ? `<p>Vị trí gần nhất · ${esc(last.location)}</p>` : ''}
        ${shipment.deliveredAt ? `<p>Đã giao lúc ${time(shipment.deliveredAt)}</p>` : ''}
        <ol class="ord-events" aria-label="Lịch sử vận chuyển">${events.map(e => `<li>
            <span class="ord-marker">${icon(e.status === 'DELIVERED' ? 'done' : 'shipments')}</span>
            <div><b>${esc(shipmentNames[e.status] || e.status)}</b><time>${time(e.eventAt)}</time>
            <p>${esc([e.location,e.description].filter(Boolean).join(' · '))}</p></div>
        </li>`).join('')}</ol></section>`;
}

export function requestSummary(row) {
    return `<section class="ord-request">
        <div class="ord-between"><strong>Yêu cầu hủy #${row.id}</strong>${badge(row.status,requestNames)}</div>
        <p>${esc(row.customerName)} · ${time(row.createdAt)}</p>
        <p>Lý do · ${esc(row.reason)}</p>
        ${row.reviewedAt ? `<p>Xử lý bởi ${esc(row.reviewerName)} · ${time(row.reviewedAt)}</p>` : ''}
        ${row.responseNote ? `<p>Phản hồi · ${esc(row.responseNote)}</p>` : ''}
    </section>`;
}
