import {addToCart, isFavorite, toggleFavorite} from './basket.js';
import {announce} from './site.js';

const byId = id => document.getElementById(id);
const currency = new Intl.NumberFormat('vi-VN', { style:'currency', currency:'VND', maximumFractionDigits:2 });

export function element(tag, text) {
    const node = document.createElement(tag);
    node.textContent = text;
    return node;
}

export function favoriteControl(control, getItem) {
    const update = () => {
        const item = getItem();
        const saved = isFavorite(item.id);
        control.setAttribute('aria-pressed',saved);
        control.setAttribute('aria-label',(saved ? 'Bỏ yêu thích ' : 'Yêu thích ') + item.name);
        if (!control.querySelector('svg')) control.textContent = saved ? 'Đã yêu thích' : 'Yêu thích';
    };
    control.onclick = async () => {
        control.disabled = true;
        try {
            const added = await toggleFavorite(getItem());
            announce(added ? 'Đã lưu sản phẩm vào danh sách yêu thích.' : 'Đã bỏ yêu thích.');
        } catch (error) { announce(error.message); }
        finally { control.disabled = false; update(); }
    };
    window.addEventListener('basket-change',update);
    update();
}

export async function getJson(url) {
    const response = await fetch(url);
    if (!response.ok) throw new Error(response.status);
    return response.json();
}

export function photo(frame, url, alt = '') {
    const fallback = () => frame.replaceChildren(byId('placeholder').content.cloneNode(true));
    if (!/^https:\/\//i.test(url)) return fallback();
    const image = new Image();
    image.alt = alt;
    image.loading = alt ? 'eager' : 'lazy';
    image.referrerPolicy = 'no-referrer';
    image.onerror = () => { if (frame.contains(image)) fallback(); };
    image.src = url;
    frame.replaceChildren(image);
}

export function showPrices(container, { price, originalPrice, variantCount }) {
    const prefix = variantCount > 1 ? 'Từ ' : '';
    container.replaceChildren(element('strong', prefix + currency.format(price)));
    if (originalPrice > price) container.append(element('del', currency.format(originalPrice)));
}

export function showAvailability(container, quantity, exact = false) {
    container.textContent = quantity > 0 ? (exact ? `Còn ${quantity} sản phẩm` : 'Còn hàng') : 'Hết hàng';
    container.classList.toggle('sold-out', quantity <= 0);
}

export function productCard(item) {
    const card = byId('card').content.cloneNode(true);
    card.querySelector('a').href = '/products/' + item.id + '?variant=' + item.variantId;
    photo(card.querySelector('.photo'), item.imageUrl);
    card.querySelector('h3').textContent = item.name;
    card.querySelector('.shop').textContent = item.shopName;
    showPrices(card.querySelector('.prices'), item);
    showAvailability(card.querySelector('.availability'), item.availableQuantity);
    const save = card.querySelector('.heart');
    favoriteControl(save, () => item);
    const add = card.querySelector('.quick-add');
    const url = card.querySelector('a').href;
    card.querySelector('.action').href = url;
    add.disabled = !item.availableQuantity;
    if (item.variantCount > 1) add.textContent = 'Chọn loại';
    add.onclick = async event => {
        if (event.detail > 1) return;
        if (item.variantCount > 1) return location.assign(url);
        add.disabled = true;
        try {
            const product = await getJson('/api/catalog/products/' + item.id);
            if (product.variants.length !== 1) return location.assign(url);
            await addToCart(product,product.variants.find(v => v.id === item.variantId));
            announce('Đã thêm vào giỏ hàng.');
        } catch (error) {
            const unavailable = error instanceof TypeError || /^\d+$/.test(error.message);
            announce(unavailable ? 'Không thể tải sản phẩm. Vui lòng thử lại.' : error.message);
        }
        finally { add.disabled = false; }
    };
    return card;
}
