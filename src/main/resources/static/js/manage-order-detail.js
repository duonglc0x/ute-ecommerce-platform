import {esc, money, byId, modal, image, field, area, select} from './manage-ui.js';
import {portalRequest} from './portal.js';
import {badge, time, paymentLabel, historyTimeline, tracking, requestSummary, refund} from './order-display.js';

const titles = {
    confirm:'Xác nhận đơn', prepare:'Chuẩn bị hàng', ship:'Bàn giao vận chuyển',
    tracking:'Cập nhật hành trình', 'out-for-delivery':'Giao đến khách', deliver:'Xác nhận giao thành công',
    fail:'Ghi nhận giao thất bại', retry:'Giao lại', cod:'Xác nhận thu COD',
    approve:'Chấp nhận hủy', reject:'Từ chối hủy'
};
const success = {
    confirm:'Đã xác nhận đơn hàng.', prepare:'Đã bắt đầu chuẩn bị hàng.', ship:'Đã bàn giao vận chuyển.',
    tracking:'Đã cập nhật hành trình.', 'out-for-delivery':'Đã chuyển sang giao đến khách.',
    deliver:'Đã xác nhận giao thành công.', fail:'Đã ghi nhận giao thất bại.', retry:'Đã chuyển sang giao lại.',
    cod:'Đã ghi nhận tiền COD.', approve:'Đã chấp nhận yêu cầu hủy.', reject:'Đã từ chối yêu cầu hủy.'
};

export function actions(role, parcel) {
    if (parcel.hasPendingCancellation) return [];
    if (role === 'seller') {
        if (parcel.canConfirm) return ['confirm'];
        if (parcel.canPrepare) return ['prepare'];
        if (parcel.canShip) return ['ship'];
    } else if (role === 'manager') {
        if (parcel.canCollectCod) return ['cod'];
        if (!parcel.canUpdateShipment || parcel.status !== 'SHIPPING') return [];
        switch (parcel.shipment?.status) {
            case 'IN_TRANSIT': return ['out-for-delivery','tracking','fail'];
            case 'OUT_FOR_DELIVERY': return ['deliver','tracking','fail'];
            case 'FAILED': return ['retry'];
        }
    }
    return [];
}

export function actionButtons(role, parcel, request) {
    const options = request ? (request.canDecide && request.status === 'PENDING' ? ['approve','reject'] : []) : actions(role,parcel);
    return options.map((action,i) => `<button type="button" data-operation="${action}" class="${i === 0 ? 'gold' : ''}"
        data-parcel-id="${parcel?.id || ''}" data-request-id="${request?.id || ''}">${titles[action]}</button>`).join('');
}

export function operation(role, action, parcel, request, values) {
    const base = role + '/';
    if (action === 'approve' || action === 'reject') {
        const responseNote = values.responseNote.trim();
        if (action === 'reject' && !responseNote) throw new Error('Vui lòng nhập lý do từ chối.');
        if (request?.canDecide && request.status === 'PENDING') return [base + `cancellations/${request.id}/${action}`,'POST',{responseNote}];
    } else if (actions(role,parcel).includes(action)) {
        if (role === 'seller') {
            const path = base + `orders/${parcel.id}/${action}`;
            if (action === 'ship') {
                if (!Number(values.providerId)) throw new Error('Vui lòng chọn đơn vị vận chuyển.');
                return [path,'POST',{providerId:Number(values.providerId),note:values.note.trim()}];
            }
            return [path,'POST'];
        }
        if (action === 'cod') return [base + `orders/${parcel.orderId}/parcels/${parcel.id}/cod`,'POST',{amount:parcel.totalAmount}];
        const location = values.location.trim();
        const description = values.description.trim();
        if (action === 'fail' && !description) throw new Error('Vui lòng nhập lý do giao thất bại.');
        if (action === 'tracking' && !location && !description) throw new Error('Vui lòng nhập vị trí hoặc diễn biến giao hàng.');
        return [base + `shipments/${parcel.shipment.id}/${action}`,'POST',{location,description}];
    }
    throw new Error('Thao tác không còn khả dụng. Vui lòng tải lại dữ liệu.');
}

const receiver = p => `<div><strong>${esc(p.receiverName)} · ${esc(p.receiverPhone)}</strong><p>${esc(p.address)}</p></div>`;
const payment = p => `<p>${esc(p.paymentMethod)} · ${paymentLabel(p.paymentMethod,p.paymentStatus)}</p>`;

function parcelDetail(role, p) {
    const total = (label, amount) => `<div class="ord-between"><span>${label}</span><b>${money(amount)}</b></div>`;
    return `<article class="block ord-detail">
        <div class="ord-between"><h3>${esc(p.shopName)}</h3>${badge(p.status)}</div>
        <div><strong>${esc(p.shopOrderCode)}</strong><p>${esc(p.orderCode)} · ${time(p.createdAt)}</p></div>
        <div class="ord-tools">${actionButtons(role,p)}</div>
        ${p.cancellations.map(r => requestSummary(r) + `<div class="ord-tools">${actionButtons(role,p,r)}</div>`).join('')}
        <div class="ord-columns">
            <div>${receiver(p)}${p.note ? `<p>Ghi chú · ${esc(p.note)}</p>` : ''}</div>
            <div>${payment(p)}${refund(p)}</div>
        </div>
        <div>${p.items.map(item => `<div class="ord-item">
            ${image(item.imageUrl)}
            <div><b>${esc(item.productName)}</b>
                <p>${esc([item.sku,item.variantName].filter(Boolean).join(' · '))}</p>
                <p>${money(item.unitPrice)} × ${item.quantity}</p>
            </div><strong>${money(item.totalPrice)}</strong></div>`).join('')}</div>
        <div class="ord-columns">
            <div>${total('Tiền hàng',p.subtotal)}${total('Giảm giá cửa hàng',p.shopDiscount)}
                ${total('Giảm giá toàn sàn',p.platformDiscount)}${total('Phí vận chuyển',p.shippingFee)}
                ${total('Tổng thanh toán',p.totalAmount)}</div>
            <div>${total('Hoa hồng',p.commissionAmount)}${total('Doanh thu dự kiến',p.sellerRevenue)}</div>
        </div>
        <div class="ord-columns"><div><h3>Lịch sử đơn hàng</h3>${historyTimeline(p.history)}</div>
            ${tracking(p.shipment)}</div>
    </article>`;
}

async function confirmAction(role, action, parcel, request, updated, active) {
    const title = titles[action];
    const isRequest = action === 'approve' || action === 'reject';
    const item = isRequest ? request : parcel;
    let html = `<strong>${esc(item.shopName)} · ${esc(item.shopOrderCode)}</strong>`;
    if (isRequest) {
        html += requestSummary(request);
        html += area('responseNote',action === 'reject' ? 'Lý do từ chối (bắt buộc)' : 'Phản hồi cho khách hàng','',500);
    } else if (action === 'ship') {
        const providers = await portalRequest('seller/shipping-providers');
        if (!providers.length) throw new Error('Chưa có đơn vị vận chuyển đang hoạt động.');
        html += receiver(parcel) + select('providerId','Đơn vị vận chuyển',
            [['','Chọn đơn vị'],...providers.map(p => [p.id,p.name])],'',true)
            + `<p>Phí vận chuyển · ${money(parcel.shippingFee)}</p>
               <strong>COD cần thu · ${money(parcel.paymentMethod === 'COD' ? parcel.totalAmount : 0)}</strong>`
            + area('note','Ghi chú vận chuyển','',500);
    } else if (action === 'cod') {
        html += receiver(parcel) + `<p>Vận đơn · ${esc(parcel.shipment?.trackingNumber)}</p>
            <strong>Bạn đã thu đủ ${money(parcel.totalAmount)} cho đơn cửa hàng này?</strong>`;
    } else if (role === 'manager') {
        html += receiver(parcel) + `<strong>${esc(parcel.shipment.trackingNumber)}</strong>`
            + field('location','Vị trí hiện tại','','maxlength="255"')
            + area('description',action === 'fail' ? 'Lý do giao thất bại (bắt buộc)' : 'Diễn biến giao hàng','',500);
        if (action === 'deliver' && parcel.paymentMethod === 'COD') {
            html += '<p>Sau khi giao hàng, hãy xác nhận thu COD riêng khi đã nhận đủ tiền.</p>';
        }
    } else {
        html += receiver(parcel) + payment(parcel) + `<strong>Tổng thanh toán · ${money(parcel.totalAmount)}</strong>`;
    }
    if (!active()) return;
    modal(title,html,title,async values => {
        await portalRequest(...operation(role,action,parcel,request,values));
        updated(success[action]);
    });
    byId('cancel').textContent = 'Quay lại';
}

export async function openOrder(role, section, row, updated, active) {
    const orderId = row.orderId;
    const parcelId = section === 'cancellations' ? row.shopOrderId : row.id;
    const path = role === 'seller' ? 'seller/orders/' + parcelId
        : section === 'shipments' ? 'manager/shipments/' + row.shipment.id : 'manager/orders/' + orderId;
    const detail = await portalRequest(path);
    if (!active()) return;
    const parcels = detail.shops || [detail];
    const method = parcels[0]?.paymentMethod;
    const paid = method === 'COD' && detail.paymentStatus === 'PENDING' && detail.collectedAmount > 0
        ? 'Đã thu một phần' : paymentLabel(method,detail.paymentStatus);
    const summary = detail.shops ? `<div class="block">
        <b>${esc(detail.orderCode)} · ${esc(detail.aggregateStatus)}</b>
        <p>Tổng đơn · ${money(detail.totalAmount)} · ${paid}</p>
        <p>Đã thu · ${money(detail.collectedAmount)}</p></div>` : '';
    const sorted = [...parcels].sort((a,b) => Number(b.id === parcelId) - Number(a.id === parcelId));
    modal(section === 'shipments' ? 'Chi tiết vận đơn' : 'Chi tiết đơn hàng',
        summary + sorted.map(p => parcelDetail(role,p)).join(''),null,null,true);
    const fields = byId('fields');
    fields.onclick = event => {
        const trigger = event.target.closest('[data-operation]');
        if (!trigger) return;
        const parcel = parcels.find(p => p.id === Number(trigger.dataset.parcelId));
        const request = parcel.cancellations.find(r => r.id === Number(trigger.dataset.requestId));
        runAction(trigger,role,parcel,request,updated,() => active() && byId('editor').open && trigger.isConnected,byId('form-error'));
    };
}

export async function runAction(trigger,role,parcel,request,updated,active,feedback) {
    if (trigger.disabled) return;
    const group = trigger.closest('#fields, .ord-board');
    const buttons = group.querySelectorAll('button:enabled');
    buttons.forEach(button => button.disabled = true);
    feedback.textContent = 'Đang tải…';
    try {
        await confirmAction(role,trigger.dataset.operation,parcel,request,updated,active);
        feedback.textContent = '';
    } catch (error) {
        feedback.textContent = error.message;
    } finally {
        buttons.forEach(button => button.disabled = false);
    }
}
