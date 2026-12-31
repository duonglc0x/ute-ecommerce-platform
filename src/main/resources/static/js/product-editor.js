import {byId, esc, number, money, field, area, select, titleFields, autoSlug, modal, button, image} from './manage-ui.js';

const url = 'type="url" maxlength="500" pattern="https://.+" placeholder="https://…"';
const price = 'type="number" min="0" max="9999999999999.99" step="0.01"';
const integer = 'type="number" min="0" max="2147483647" step="1"';
const remove = button('remove','Bỏ','danger');
const photoLine = (item = {}) => `<div class="line"><span>${image(item.imageUrl,'photo')}</span>
    ${field('photo','URL ảnh', item.imageUrl, url + ' required')}${remove}</div>`;
const specLine = (item = {}) => `<div class="line">${field('spec','Thông số',item.name,'required maxlength="255"')}
    ${field('value','Giá trị',item.value,'required maxlength="10000"')}${remove}</div>`;

function skuFields(item, attributes) {
    const options = attributes.filter(a => a.values.length).map(a => {
        const selected = a.values.find(v => item.attributeValueIds?.includes(v.id));
        return select('attribute', a.name, [['','Không áp dụng'],...a.values.map(v => [v.id,v.value])], selected?.id);
    }).join('');
    return `<section class="stack block" data-id="${item.id || ''}">
        <div class="between"><h3>${esc(item.sku || 'Biến thể mới')}</h3>
        ${item.id ? `<span class="sub">Khả dụng · ${item.availableQuantity}</span>` : remove}</div>
        <div class="series">
        ${field('sku','Mã SKU',item.sku,'required maxlength="100"')}
        ${field('variantName','Tên biến thể',item.name,'maxlength="255"')}
        ${select('variantStatus','Trạng thái',[['ACTIVE','Đang bán'],['INACTIVE','Ngừng bán']],item.status)}
        ${field('price','Giá bán (₫)',item.price,price + ' required')}
        ${field('originalPrice','Giá gốc (₫)',item.originalPrice,price)}
        ${field('weightGram','Khối lượng (g)',item.weightGram,integer)}
        ${item.id ? '' : field('initialStock','Tồn đầu kỳ',0,integer + ' required')}
        ${options}</div>${field('variantImage','URL ảnh biến thể',item.imageUrl,url)}
    </section>`;
}

function readSku(row) {
    const value = name => row.querySelector(`[name="${name}"]`).value.trim();
    return {
        id: number(row.dataset.id), sku: value('sku'), name: value('variantName'),
        price: value('price'), originalPrice: value('originalPrice') || null, imageUrl: value('variantImage'),
        weightGram: number(value('weightGram')), status: value('variantStatus'),
        initialStock: row.dataset.id ? null : number(value('initialStock')),
        attributeValueIds: [...row.querySelectorAll('[name="attribute"]')].map(el => number(el.value)).filter(Boolean)
    };
}

export function editProduct(product, data, save) {
    const {categories, brands, attributes} = data;
    if (!categories.length) throw new Error('Cần có danh mục đang hoạt động trước khi thêm sản phẩm.');
    const states = [['DRAFT','Lưu nháp'],['ACTIVE','Gửi duyệt'],['INACTIVE','Ngừng bán']];
    const categoryOptions = categories.map(c => [c.id, c.name]);
    const brandOptions = brands.map(b => [b.id,b.name]);
    const disabledBrand = product.brandId && !brands.some(b => b.id === product.brandId);
    modal(product.id ? 'Sửa sản phẩm' : 'Thêm sản phẩm', `
        ${product.rejectionReason ? `<p class="block bad">Lý do từ chối · ${esc(product.rejectionReason)}</p>` : ''}
        <section class="stack block"><h3>Thông tin cơ bản</h3>
        ${titleFields(product,'Tên sản phẩm')}
        <div class="grid">
            ${select('categoryId','Danh mục',[['','Chọn danh mục'],...categoryOptions],product.categoryId,true)}
            ${select('brandId','Thương hiệu',[
                ...(disabledBrand ? [['','Thương hiệu đã ẩn, chọn lại']] : []),
                ['none','Không có thương hiệu'],...brandOptions
            ],product.brandId, true)}
        </div>
        ${area('shortDescription','Mô tả ngắn',product.shortDescription,1000,2)}
        ${area('description','Mô tả chi tiết',product.description,100000)}</section>
        <section class="stack block">
        <div class="between"><h3>Hình ảnh</h3>${button('add-photo','Thêm ảnh')}</div>
        <p class="sub">Ảnh đầu tiên là ảnh chính. Dùng liên kết HTTPS, tối đa 12 ảnh.</p>
        <div id="photos" class="stack">${(product.images || []).map(photoLine).join('')}</div></section>
        <section class="stack block">
        <div class="between"><h3>Thông số kỹ thuật</h3>${button('add-spec','Thêm thông số')}</div>
        <div id="specs" class="stack">${(product.specifications || []).map(specLine).join('')}</div></section>
        <div class="between"><h3>Biến thể</h3>${button('add-sku','Thêm biến thể')}</div>
        <p class="sub">Mỗi biến thể cần mã SKU và tổ hợp thuộc tính riêng. Điều chỉnh số lượng đã lưu tại Tồn kho.</p>
        <div id="skus" class="stack">${(product.variants || [{}]).map(row => skuFields(row,attributes)).join('')}</div>
        ${select('status','Trạng thái sản phẩm', states, product.status)}
        <p class="sub">Khi gửi duyệt, sản phẩm chỉ hiển thị trên sàn sau khi quản trị viên phê duyệt lại nội dung.</p>`,
        'Lưu sản phẩm', async fields => {
            const variants = [...byId('skus').children].map(readSku);
            if (!variants.length) throw new Error('Cần ít nhất một biến thể.');
            const images = [...byId('photos').children].map(row => ({imageUrl:row.querySelector('input').value.trim()}));
            const specifications = [...byId('specs').children].map(row => ({
                name:row.querySelector('[name="spec"]').value, value:row.querySelector('[name="value"]').value
            }));
            await save({
                name:fields.name, slug:fields.slug, categoryId:number(fields.categoryId),
                brandId:fields.brandId === 'none' ? null : number(fields.brandId),
                status:fields.status, description:fields.description, shortDescription:fields.shortDescription,
                updatedAt:product.updatedAt, images, specifications, variants
            });
        }, true);
    autoSlug();
    byId('photos').onchange = ({target}) => {
        const preview = target.closest('.line').firstElementChild;
        preview.innerHTML = image(target.validity.valid ? target.value : '', 'photo');
    };
    const rows = {
        'add-photo':['photos',photoLine,12],
        'add-spec':['specs',specLine,100],
        'add-sku':['skus',() => skuFields({},attributes),100]
    };
    byId('fields').onclick = event => {
        const target = event.target.closest('[data-action]');
        if (!target) return;
        const action = target.dataset.action;
        if (action === 'remove') {
            const row = target.closest('.line,section');
            const list = row.parentElement;
            row.remove();
            const add = { photos:'add-photo', specs:'add-spec', skus:'add-sku' }[list.id];
            byId('fields').querySelector(`[data-action="${add}"]`).focus();
        } else if (rows[action]) {
            const [id, create, max] = rows[action];
            const list = byId(id);
            if (list.children.length >= max) {
                byId('form-error').textContent = 'Đã đạt giới hạn ' + max + ' dòng.';
                return;
            }
            list.insertAdjacentHTML('beforeend', create());
            list.lastElementChild.querySelector('input').focus();
        }
    };
}

export function productInfo(item, data) {
    const values = new Map(data.attributes.flatMap(a => a.values.map(v => [v.id, a.name + ' · ' + v.value])));
    const category = data.categories.find(c => c.id === item.categoryId);
    const brand = data.brands.find(b => b.id === item.brandId);
    return `<h3>${esc(item.name)}</h3>
        <p>${esc([item.shopName,category?.name,brand?.name].filter(Boolean).join(' · '))}</p>
        <div class="chips">${item.images.map(i => image(i.imageUrl,'photo')).join('')}</div>
        <p>${esc(item.shortDescription)}</p><p>${esc(item.description)}</p>
        ${item.specifications.map(s => `<div><b>${esc(s.name)}</b> · ${esc(s.value)}</div>`).join('')}
        ${item.variants.map(s => `<div class="block">
            ${s.imageUrl ? image(s.imageUrl,'photo') : ''}
            <b>${esc(s.sku)} · ${esc(s.name)}</b> · ${money(s.price)} · ${s.status === 'ACTIVE' ? 'Đang bán' : 'Ngừng bán'}
            <p>${esc(s.attributeValueIds.map(id => values.get(id)).join(' / '))}</p>
            <p>Khả dụng · ${s.availableQuantity} ${s.originalPrice == null ? '' : ' · Giá gốc ' + money(s.originalPrice)}</p>
        </div>`).join('')}`;
}

export function reviewProduct(item, data, save) {
    const pending = item.approvalStatus === 'PENDING';
    modal('Kiểm duyệt sản phẩm', productInfo(item,data) + `${pending ? select('approvalStatus','Quyết định',[['','Chọn quyết định'],['APPROVED','Duyệt sản phẩm'],['REJECTED','Từ chối']], '',true)
            + area('reason','Lý do nếu từ chối','',2000) : `<p>${esc(item.rejectionReason)}</p>`}`,
        pending ? 'Xác nhận' : null, pending ? fields => save({...fields, updatedAt:item.updatedAt}) : null, true);
}
