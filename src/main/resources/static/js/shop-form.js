import {formatDate} from './date-time.js';
import {portalRequest} from './portal.js';
import {esc, field, area} from './manage-ui.js';

const applications = 'customer/shop-applications';
const ownShop = 'seller/shop';
const bankFields = ['bankName','accountNumber','accountHolder'];
const state = {
    PENDING:['Chờ xét duyệt', 'Đã nhận hồ sơ. Bạn có thể quay lại trang này để xem kết quả xét duyệt.'],
    ACTIVE:['Đang hoạt động', ''],
    REJECTED:['Hồ sơ bị từ chối', 'Hãy chỉnh sửa thông tin bên dưới rồi gửi lại hồ sơ.'],
    SUSPENDED:['Tạm ngưng hoạt động', 'Bạn chưa thể bán hàng hoặc chỉnh sửa hồ sơ. Vui lòng liên hệ bộ phận hỗ trợ.']
};

export function slugPreview(name) {
    return name.toLowerCase().normalize('NFD').replace(/\p{M}/gu,'').replaceAll('đ','d')
        .replace(/[^a-z0-9]+/g,'-').slice(0,255).replace(/^-|-$/g,'');
}

export function shopSubmission(seller, rejected, draft) {
    if (seller) return [ownShop,'PUT'];
    if (!rejected) return [applications,'POST'];
    return draft ? [applications + '/me','PUT'] : [applications + '/me/resubmit','POST'];
}

function summary(shop, seller) {
    const [label,description] = state[shop.status];
    const active = shop.status === 'ACTIVE';
    const avg = shop.reviewCount ? Number(shop.averageRating).toLocaleString('vi-VN',{maximumFractionDigits:2}) + '/5' : 'Chưa có';
    return `<section class="sf-card sf-${shop.status}">
        <div class="sf-heading"><h2>${esc(shop.name)}</h2><span>${label}</span></div>
        <p>${description}</p>
        ${shop.rejectionReason ? `<p><strong>Lý do</strong> · ${esc(shop.rejectionReason)}</p>` : ''}
        <div class="sf-row">
            <span>${seller ? 'Tham gia' : 'Ngày đăng ký'} <b>${formatDate(shop.createdAt)}</b></span>
            ${seller ? `<span>Sản phẩm <b>${shop.productCount}</b></span>
                <span>Đánh giá <b>${shop.reviewCount}</b></span>
                <span>Điểm trung bình <b>${avg}</b></span>` : ''}
            ${active ? `<a href="/shops/${encodeURIComponent(shop.slug)}">Xem cửa hàng</a>` : ''}
            ${shop.status === 'SUSPENDED' ? '<a href="/contact">Liên hệ hỗ trợ</a>' : ''}
            ${shop.status === 'PENDING' ? '<a href="/seller/register">Cập nhật trạng thái</a>' : ''}
        </div>
    </section>`;
}

function photoInput(name,title) {
    return `<div class="sf-photo sf-${name}">
        <div class="sf-preview"><img alt="Xem trước ${title.toLowerCase()}" referrerpolicy="no-referrer" hidden><span>${title}</span></div>
        <div>
            <label>${title}<input type="file" name="${name}" accept="image/jpeg,image/png,image/webp"></label>
            <button type="button" hidden>Xóa ảnh</button>
        </div>
    </div>`;
}

function editor(shop, seller) {
    const rejected = shop.status === 'REJECTED';
    return `<form method="post" enctype="multipart/form-data" class="sf-grid">
        <div class="sf-main">
            <section class="sf-card">
                <h2>Thông tin cơ bản</h2>
                ${field('name','Tên cửa hàng',shop.name,'required maxlength="255" autocomplete="organization" placeholder="Ví dụ Điện Máy Dưỡng Store"')}
                <div class="sf-url">Đường dẫn ${shop.slug ? '' : 'dự kiến'} <output for="sf-name"></output></div>
                ${area('description','Mô tả cửa hàng',shop.description,5000,4)}
                ${field('phone','Số điện thoại',shop.phone,'type="tel" required maxlength="12" pattern="(0|[+]84)[1-9][0-9]{8}" placeholder="0901234567" title="Số điện thoại Việt Nam bắt đầu bằng 0 hoặc +84, tiếp theo là 9 chữ số" autocomplete="tel"')}
                ${field('address','Địa chỉ',shop.address,'required minlength="5" maxlength="500" autocomplete="street-address"')}
            </section>
            <section class="sf-card">
                <h2>Thông tin ngân hàng</h2>
                <p>${shop.accountNumber ? 'Nhập đầy đủ ba trường để cập nhật.' : 'Có thể bổ sung sau khi được duyệt.'} Thông tin này chỉ hiển thị cho chủ cửa hàng.</p>
                ${field('bankName','Tên ngân hàng',shop.bankName,'maxlength="150"')}
                ${field('accountNumber','Số tài khoản',shop.accountNumber,'inputmode="numeric" pattern="[0-9]{6,30}" maxlength="30" autocomplete="off" title="Nhập từ 6 đến 30 chữ số"')}
                ${field('accountHolder','Tên chủ tài khoản',shop.accountHolder,'maxlength="255" autocomplete="off"')}
            </section>
        </div>
        <div class="sf-card">
            <h2>Hình ảnh cửa hàng</h2>
            <p>Ảnh JPG, PNG hoặc WebP, tối đa 5 MB mỗi ảnh. Bạn có thể thêm ảnh sau.</p>
            ${photoInput('logo','Logo cửa hàng')}
            ${photoInput('banner','Ảnh bìa')}
        </div>
        <div class="sf-card sf-save">
            ${seller ? '' : `<details>
                <summary>Điều khoản bán hàng</summary>
                <p>Người bán chịu trách nhiệm về tính chính xác của thông tin đã khai, nguồn gốc hàng hóa và việc thực hiện đơn hàng. Cửa hàng và sản phẩm cần được xét duyệt trước khi bán.</p>
            </details>
            <label class="sf-check"><input type="checkbox" name="termsAccepted" value="true" required>Tôi đồng ý với điều khoản bán hàng.</label>`}
            <div class="sf-row">
                <p role="alert"></p>
                ${rejected ? '<button type="submit" value="draft" formnovalidate>Lưu chỉnh sửa</button>' : ''}
                <button type="submit" class="gold ac-gold">${seller ? 'Lưu thay đổi' : rejected ? 'Gửi lại hồ sơ' : 'Gửi hồ sơ xét duyệt'}</button>
            </div>
        </div>
    </form>`;
}

function wirePhoto(form, name, original) {
    const input = form.elements[name];
    const group = input.closest('.sf-photo');
    const preview = group.querySelector('img');
    const remove = group.querySelector('button');
    const previous = /^https:\/\//i.test(original) ? original : null;
    let removed = false;
    function draw(url) {
        preview.hidden = !url;
        remove.hidden = !url && !previous;
        remove.textContent = input.files.length ? 'Bỏ ảnh đã chọn' : removed ? 'Hoàn tác xóa' : 'Xóa ảnh';
        if (url) preview.src = url;
        else preview.removeAttribute('src');
    }
    preview.onerror = () => { preview.hidden = true; };
    draw(previous);
    remove.onclick = () => {
        if (input.files.length) input.value = '';
        else removed = !removed;
        draw(removed ? null : previous);
    };
    input.onchange = () => {
        const file = input.files[0];
        const error = form.querySelector('[role="alert"]');
        error.textContent = '';
        if (!file || !file.size || file.size > 5 * 1024 * 1024 || !/^image\/(png|jpeg|webp)$/.test(file.type)) {
            if (file) error.textContent = 'Vui lòng chọn ảnh JPG, PNG hoặc WebP không quá 5 MB.';
            input.value = '';
            return draw(removed ? null : previous);
        }
        const reader = new FileReader();
        reader.onload = () => { if (input.files[0] === file) draw(reader.result); };
        reader.readAsDataURL(file);
    };
    return data => {
        if (input.files.length) return;
        data.delete(name);
        if (removed) data.set(name === 'logo' ? 'removeLogo' : 'removeBanner','true');
    };
}

function render(panel, seller, shop, message = '') {
    if (!seller && shop.status === 'ACTIVE') return location.replace('/manage');
    const editable = seller ? shop.status === 'ACTIVE' : !shop.status || shop.status === 'REJECTED';
    panel.className = 'sf-panel';
    panel.innerHTML = `<p class="sf-success" role="status">${esc(message)}</p>
        ${shop.status ? summary(shop,seller) : '<p>Điền thông tin để gửi hồ sơ. Sau khi được duyệt, bạn có thể đăng sản phẩm trong Kênh người bán.</p>'}
        ${editable ? editor(shop,seller) : ''}`;
    if (!editable) return;
    const form = panel.querySelector('form');
    const fields = form.elements;
    const name = fields.namedItem('name');
    name.id = 'sf-name';
    name.oninput = () => {
        form.querySelector('output').textContent = '/shops/' + (shop.slug || slugPreview(name.value));
    };
    name.oninput();
    const photos = [wirePhoto(form,'logo',shop.logoUrl),wirePhoto(form,'banner',shop.bannerUrl)];
    function validateBank() {
        const required = !!shop.accountNumber || bankFields.some(key => fields[key].value.trim());
        bankFields.forEach(key => fields[key].required = required);
    }
    bankFields.forEach(key => fields[key].oninput = validateBank);
    validateBank();
    form.onsubmit = async event => {
        event.preventDefault();
        if (form.inert) return;
        const draft = event.submitter?.value === 'draft';
        if (draft) {
            fields.termsAccepted.required = false;
            const valid = form.reportValidity();
            fields.termsAccepted.required = true;
            if (!valid) return;
        }
        const data = new FormData(form);
        photos.forEach(sync => sync(data));
        const [path,method] = shopSubmission(seller,shop.status === 'REJECTED',draft);
        const feedback = form.querySelector('[role="alert"]');
        feedback.textContent = 'Đang lưu…';
        form.inert = true;
        try {
            const result = await portalRequest(path,method,data);
            if (!panel.isConnected) return;
            render(panel,seller,result,seller || draft ? 'Đã lưu thay đổi.' : 'Đã gửi hồ sơ thành công.');
            panel.scrollIntoView({block:'start'});
        } catch (error) {
            feedback.textContent = error.message;
        } finally {
            form.inert = false;
        }
    };
}

export async function showShop(panel, seller) {
    panel.textContent = 'Đang tải thông tin cửa hàng…';
    try {
        const shop = await portalRequest(seller ? ownShop : applications + '/me');
        if (panel.isConnected) render(panel,seller,shop ?? {});
    } catch (error) {
        panel.replaceChildren(error.message + ' ');
        const retry = document.createElement('button');
        retry.textContent = 'Thử lại';
        retry.onclick = () => showShop(panel,seller);
        panel.append(retry);
    }
}
