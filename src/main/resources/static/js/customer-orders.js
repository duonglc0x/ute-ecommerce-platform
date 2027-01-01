import {byId, esc, select, area, modal} from './manage-ui.js';
import {tracking} from './order-display.js';

const titles = {
    cancel:'Hủy đơn hàng', 'cancel-request':'Yêu cầu hủy',
    'cancel-order':'Hủy toàn bộ đơn VietQR', 'confirm-receipt':'Đã nhận được hàng',
    tracking:'Theo dõi vận chuyển', payment:'Kiểm tra thanh toán QR'
};
const reasons = ['Muốn thay đổi địa chỉ','Muốn thay đổi sản phẩm','Muốn thay đổi phương thức thanh toán',
    'Đặt nhầm sản phẩm','Không còn nhu cầu','Lý do khác'];

export function buyerActions(order, parcel) {
    const actions = [];
    if (parcel.canTrackShipment) actions.push('tracking');
    if (!parcel.hasPendingCancellation) {
        if (parcel.canCancel && !order.canCancelOrder) actions.push('cancel');
        if (parcel.canRequestCancellation) actions.push('cancel-request');
        if (parcel.canConfirmReceipt) actions.push('confirm-receipt');
    }
    return actions;
}

function button(action, order, parcel) {
    const kind = action === 'confirm-receipt' ? 'ac-gold' : action.startsWith('cancel') ? 'ac-danger' : '';
    return `<button type="button" class="${kind}" data-order="${order.id}" data-parcel="${parcel?.id || ''}"
        data-buyer="${action}">${titles[action]}</button>`;
}

export function parcelTools(order, parcel) {
    return `<div class="ac-tools">
        <a class="ac-btn" href="/account/messages?shopId=${parcel.shopId}">Chat với shop</a>
        ${buyerActions(order,parcel).map(action => button(action,order,parcel)).join('')}
    </div>`;
}

export function orderTools(order, detail = false) {
    const pendingQr = order.paymentMethod === 'VIETQR' && order.paymentStatus === 'PENDING';
    return `<div class="ac-tools">${order.canCancelOrder ? button('cancel-order',order) : ''}
        ${!detail && pendingQr ? button('payment',order) : ''}</div>`;
}

export function buyerCommand(order, parcel, action, fields) {
    const whole = action === 'cancel-order';
    if (whole ? !order.canCancelOrder : !buyerActions(order,parcel).includes(action)) {
        throw new Error('Thao tác không còn khả dụng. Vui lòng tải lại đơn hàng.');
    }
    const path = whole ? `/customer/orders/${order.id}/cancel` : `/customer/shop-orders/${parcel.id}/${action}`;
    if (action === 'confirm-receipt') return [path,'POST'];
    if (action === 'tracking') return [path];
    const note = fields.note.trim();
    if (!reasons.includes(fields.reason) || (fields.reason === 'Lý do khác' && !note)) {
        throw new Error('Vui lòng chọn hoặc mô tả lý do hủy.');
    }
    const reason = [fields.reason,note].filter(Boolean).join(' – ');
    if (reason.length > 500) throw new Error('Lý do và ghi chú không được vượt quá 500 ký tự.');
    return [path,'POST',{reason}];
}

export function bindBuyerActions(content, orders, api, handle, updated) {
    content.querySelectorAll('[data-buyer]').forEach(trigger => handle(trigger,async () => {
        const {order:id,parcel:key,buyer:action} = trigger.dataset;
        const order = orders.find(o => o.id === Number(id));
        const parcel = order.shops.find(p => p.id === Number(key));
        if (action === 'payment') {
            const info = await api(`/customer/orders/${order.id}/payment`);
            if (!info.canPay) throw new Error('Phiên QR đã đóng hoặc đã thanh toán. Vui lòng xem chi tiết đơn hàng.');
            location.assign('/payment?paymentCode=' + encodeURIComponent(info.paymentCode));
            return;
        }
        if (action === 'tracking') {
            const data = await api(...buyerCommand(order,parcel,action));
            modal(titles[action],tracking(data));
            return;
        }
        const receipt = action === 'confirm-receipt';
        const summary = action === 'cancel-order'
            ? `<strong>${esc(order.orderCode)}</strong><p>Tất cả cửa hàng trong đơn sẽ bị hủy và mã QR sẽ hết hiệu lực.</p>`
            : `<strong>${esc(parcel.shopName)} · ${esc(parcel.shopOrderCode)}</strong>`;
        const hint = action === 'cancel-request' ? 'Cửa hàng hoặc quản lý sẽ xem xét yêu cầu của bạn.'
            : order.paymentMethod === 'VIETQR' && order.paymentStatus === 'SUCCESS'
                ? 'Sau khi hủy, khoản hoàn tiền sẽ chờ xử lý.' : '';
        const form = receipt ? '<p>Bạn xác nhận đã nhận đủ sản phẩm của cửa hàng này?</p>'
            : `<p>${hint}</p>` + select('reason','Lý do hủy',[['','Chọn lý do'], ...reasons.map(r => [r,r])],'',true)
                + area('note','Thông tin bổ sung (bắt buộc nếu chọn lý do khác)','',500);
        modal(titles[action],summary + form,receipt ? 'Xác nhận đã nhận hàng' : titles[action], async fields => {
            await api(...buyerCommand(order,parcel,action,fields));
            updated(receipt ? 'Đã xác nhận nhận hàng.' : action === 'cancel-request' ? 'Đã gửi yêu cầu hủy.' : 'Đã hủy đơn hàng.');
        });
        byId('cancel').textContent = 'Quay lại';
    },true));
}
