import {icon, portalRequest} from './portal.js';
import {byId, esc, modal} from './manage-ui.js';
import {productInfo} from './product-editor.js';

export const labels = {
    PENDING:'Chờ duyệt', ACTIVE:'Đang hoạt động', SUSPENDED:'Tạm ngưng', REJECTED:'Đã từ chối',
    APPROVED:'Đã duyệt', HIDDEN:'Đã ẩn', VISIBLE:'Đang hiển thị', INACTIVE:'Ngừng bán', DRAFT:'Bản nháp',
    CONFIRMED:'Đã xác nhận', PROCESSING:'Đang xử lý', SHIPPING:'Đang giao', DELIVERED:'Đã giao',
    COMPLETED:'Hoàn thành', CANCELLED:'Đã hủy', RETURNED:'Đã trả',
    SHOP:'Cửa hàng', PRODUCT:'Sản phẩm', REVIEW:'Đánh giá',
    ARCHIVED:'Đã lưu trữ', USER:'Tài khoản', BANNED:'Đã khóa',
    CHANGE_ROLES:'Thay đổi quyền', CHANGE_STATUS:'Thay đổi trạng thái',
    BANNER:'Banner', BANNER_CREATED:'Tạo banner', BANNER_UPDATED:'Cập nhật banner',
    USER_BANNED:'Khóa tài khoản', USER_UNBANNED:'Mở khóa tài khoản',
    MANAGER_GRANTED:'Cấp quyền quản lý', MANAGER_REVOKED:'Thu hồi quyền quản lý',
    COMMISSION:'Hoa hồng', COMMISSION_CREATED:'Tạo cấu hình hoa hồng',
    COMMISSION_UPDATED:'Thay đổi hoa hồng', COMMISSION_EXPIRED:'Kết thúc hiệu lực hoa hồng',
    SHOP_REGISTERED:'Đăng ký cửa hàng', SHOP_APPROVED:'Duyệt cửa hàng', SHOP_REJECTED:'Từ chối cửa hàng',
    SHOP_RESUBMITTED:'Gửi lại hồ sơ', SHOP_SUSPENDED:'Tạm ngưng cửa hàng', SHOP_REACTIVATED:'Khôi phục cửa hàng',
    SHOP_UPDATED:'Cập nhật cửa hàng', PRODUCT_APPROVED:'Duyệt sản phẩm', PRODUCT_REJECTED:'Từ chối sản phẩm',
    PRODUCT_HIDDEN:'Ẩn sản phẩm', PRODUCT_RESTORED:'Khôi phục sản phẩm', REVIEW_HIDDEN:'Ẩn đánh giá',
    REVIEW_RESTORED:'Hiện lại đánh giá',
    SHIPMENT:'Vận đơn', COD:'Thu COD', CANCELLATION:'Yêu cầu hủy', REFUND:'Hoàn tiền',
    SHIPMENT_TRACKING:'Cập nhật hành trình', SHIPMENT_OUT_FOR_DELIVERY:'Giao đến khách',
    SHIPMENT_DELIVERED:'Giao thành công', SHIPMENT_FAILED:'Giao thất bại', SHIPMENT_RETRY:'Giao lại',
    COD_COLLECTED:'Xác nhận thu COD', CANCELLATION_APPROVED:'Duyệt hủy đơn',
    CANCELLATION_REJECTED:'Từ chối hủy đơn', REFUND_REQUESTED:'Yêu cầu hoàn tiền',
    IN_TRANSIT:'Đang vận chuyển', OUT_FOR_DELIVERY:'Giao đến khách', FAILED:'Thất bại', SUCCESS:'Thành công'
};
export const label = key => esc(Object.hasOwn(labels,key) ? labels[key] : key || '—');
export function auditState(entry, value) {
    if (entry.entityType !== 'USER' || !value) return label(value);
    const roles = {ADMIN:'Quản trị viên', SELLER:'Người bán', CUSTOMER:'Khách hàng', MANAGER:'Quản lý vận hành'};
    return esc(value.replace(/[A-Z_]+/g, word => roles[word] || labels[word] || word));
}
export const time = value => new Date(value).toLocaleString('vi-VN',{dateStyle:'short',timeStyle:'short'});
export function pill(value) {
    const color = ['ACTIVE','APPROVED','VISIBLE','COMPLETED'].includes(value) ? 'ok'
        : ['REJECTED','HIDDEN','CANCELLED'].includes(value) ? 'bad'
        : ['PENDING','PROCESSING'].includes(value) ? 'warn' : '';
    return `<span class="pill ${color}">${label(value)}</span>`;
}

export function productState(product) {
    if (product.status === 'INACTIVE' && product.approvalStatus === 'APPROVED' && product.rejectionReason) return 'HIDDEN';
    return product.status === 'ACTIVE' ? product.approvalStatus : product.status;
}

export function actions(type, row) {
    if (type === 'shops') {
        if (row.status === 'PENDING') return ['approve','reject'];
        if (row.status === 'ACTIVE') return ['suspend'];
        if (row.status === 'SUSPENDED') return ['reactivate'];
    }
    if (type === 'products') {
        const state = productState(row);
        if (state === 'PENDING') return ['approve','reject'];
        if (state === 'APPROVED') return ['hide'];
        if (state === 'HIDDEN') return ['restore'];
    }
    if (type === 'reviews') {
        if (row.status === 'VISIBLE') return ['hide'];
        if (row.status === 'HIDDEN') return ['restore'];
    }
    return [];
}

const verbs = {approve:'Phê duyệt', reject:'Từ chối', suspend:'Tạm ngưng', reactivate:'Khôi phục',
    hide:'Ẩn', restore:'Hiện lại'};
const titles = {shops:'Cửa hàng', products:'Sản phẩm', reviews:'Đánh giá'};
const reasonRequired = action => ['reject','suspend','hide'].includes(action);

export function decision(type, row, action, reason) {
    if (!actions(type,row).includes(action)) throw new Error('Thao tác không phù hợp với trạng thái hiện tại.');
    const path = 'manager/' + type + '/' + row.id + '/';
    const body = {};
    if (reasonRequired(action)) {
        if (!reason?.trim()) throw new Error('Vui lòng nhập lý do.');
        body.reason = reason.trim();
    }
    if (type === 'reviews') return [path + 'visibility','PATCH',{...body,visible:action === 'restore'}];
    if (type === 'products') body.updatedAt = row.updatedAt;
    return [path + action,'POST',body];
}

export function detailButton(type,id,text = 'Chi tiết') {
    return `<button type="button" data-detail="${type}" data-id="${id}">${text}</button>`;
}

export function logo(url) {
    return /^https:\/\//i.test(url) ? `<img class="ops-logo" src="${esc(url)}" alt="" referrerpolicy="no-referrer">`
        : `<span class="ops-logo">${icon('store')}</span>`;
}

export function timeline(entries) {
    return entries.length ? `<ol class="ops-log">${entries.map(log => `<li>
        <div class="between"><b>${label(log.action)} · #${log.entityId}</b><small>${time(log.createdAt)}</small></div>
        <p>${esc(log.actorName || 'Hệ thống')}${log.reason ? ' · ' + esc(log.reason) : ''}</p></li>`).join('')}</ol>`
        : '<p class="empty">Chưa có hoạt động.</p>';
}

function shopDetail(shop) {
    const products = shop.products.map(p => `<div class="rowline">
        <div>${esc(p.name)} ${pill(productState(p))}</div>${detailButton('products',p.id)}</div>`).join('');
    return `${/^https:\/\//i.test(shop.bannerUrl) ? `<img class="ops-banner" src="${esc(shop.bannerUrl)}" alt="Ảnh bìa cửa hàng" referrerpolicy="no-referrer">` : ''}
        <div class="tools">${logo(shop.logoUrl)}<h3>${esc(shop.name)}</h3>${pill(shop.status)}</div>
        <p>${esc(shop.description)}</p>
        <section class="block"><h3>Thông tin đăng ký</h3>
            <p>Chủ cửa hàng · ${esc(shop.ownerName)} (#${shop.ownerId})</p>
            <p>Email · ${esc(shop.ownerEmail)}</p>
            <p>Điện thoại · ${esc(shop.phone || 'Chưa cập nhật')}</p>
            <p>Địa chỉ · ${esc(shop.address || 'Chưa cập nhật')}</p>
            <p>Ngày đăng ký · ${time(shop.createdAt)}</p>
            ${shop.status === 'ACTIVE' ? `<a class="link" href="/shops/${encodeURIComponent(shop.slug)}">Xem cửa hàng</a>` : ''}
        </section>
        ${shop.productCount ? `<section class="block"><div class="between"><h3>Sản phẩm gần đây</h3>
            <a class="link" href="/manager/products?shopId=${shop.id}">Tất cả sản phẩm (${shop.productCount})</a></div>${products}</section>` : ''}
        <section class="block"><div class="between"><h3>Lịch sử hồ sơ</h3>
            <a class="link" href="/manager/audit-logs?entityType=SHOP&amp;entityId=${shop.id}">Xem toàn bộ</a></div>
            ${timeline(shop.history)}</section>`;
}

function reviewDetail(r) {
    return `<div class="between"><h3>${esc(r.productName)}</h3>${pill(r.status)}</div>
        <p>${esc(r.shopName)} · ${time(r.createdAt)}</p>
        <div class="block"><b>${esc(r.reviewerName)}</b> · <span class="star">${r.rating} ★</span>
            <p>${esc(r.comment || 'Không có nhận xét.')}</p></div>
        <div class="chips">${r.images.filter(url => /^https:\/\//i.test(url)).map(url =>
            `<a href="${esc(url)}" target="_blank" rel="noreferrer"><img class="photo" alt="Ảnh đánh giá" src="${esc(url)}" referrerpolicy="no-referrer"></a>`).join('')}</div>
        <section class="block"><h3>Phản hồi của cửa hàng</h3><p>${esc(r.sellerReply || 'Chưa có phản hồi.')}</p></section>`;
}

export async function showDetail(type, id, updated) {
    const [row,options] = await Promise.all([
        portalRequest('manager/' + type + '/' + id),
        type === 'products' ? portalRequest('catalog/options') : null
    ]);
    const text = type === 'shops' ? shopDetail(row) : type === 'reviews' ? reviewDetail(row)
        : `<div>${pill(productState(row))}</div>` + productInfo(row,options);
    const buttons = actions(type,row).map(action => `<button type="button" data-decision="${action}"
        class="${reasonRequired(action) ? 'ops-danger' : 'gold'}">${verbs[action]} ${titles[type].toLowerCase()}</button>`);
    const reason = row.rejectionReason ? `<p class="ops-reason">Lý do · ${esc(row.rejectionReason)}</p>` : '';
    modal(titles[type] + ' #' + id, text + reason + `<div class="tools">${buttons.join('')}</div>`,null,null,true);
    byId('fields').querySelectorAll('[data-decision]').forEach(button => {
        button.onclick = () => {
            const action = button.dataset.decision;
            const title = button.textContent.trim();
            const subject = row.name || (row.productName + ' · ' + row.reviewerName);
            const prompt = `<p>${esc(subject)} (#${id})</p>` + (reasonRequired(action)
                ? '<label>Lý do (bắt buộc)<textarea name="reason" required rows="4" maxlength="2000"></textarea></label>' : '');
            modal(title + '?',prompt,'Xác nhận', async data => {
                await portalRequest(...decision(type,row,action,data.reason));
                updated(title + ' thành công.');
            });
        };
    });
}
