// Keep the browser cart and wishlist separate for guests and each signed-in account.
const validId = id => Number.isSafeInteger(id) && id > 0;
const safeUrl = url => typeof url === 'string' && /^https:\/\//i.test(url) ? url : null;
const prefix = 'ute-shop:';

export function storageKey(list) {
    const account = sessionStorage.getItem('ute-access') && Number(sessionStorage.getItem('ute-user-id'));
    return prefix + (validId(account) ? account : 'guest') + ':' + list;
}

function read(list) {
    try {
        const items = JSON.parse(localStorage.getItem(storageKey(list)));
        return Array.isArray(items) ? items : [];
    } catch {
        return [];
    }
}

function write(list, items) {
    try {
        localStorage.setItem(storageKey(list), JSON.stringify(items));
    } catch {
        throw new Error('Không thể lưu. Vui lòng cho phép trình duyệt lưu dữ liệu trên thiết bị này.');
    }
    window.dispatchEvent(new Event('basket-change'));
}

window.addEventListener('storage', event => {
    if (!event.key || event.key.startsWith(prefix)) window.dispatchEvent(new Event('basket-change'));
});

function snapshot({id, name, price, imageUrl, variantId, shopName}) {
    return {
        id, name: String(name || ''), price: Number(price) || 0, imageUrl: safeUrl(imageUrl),
        variantId: validId(variantId) ? variantId : null, shopName: String(shopName || '')
    };
}

export function favorites() {
    return read('favorites').filter(item => validId(item?.id)).map(snapshot);
}

export function isFavorite(id) {
    return favorites().some(item => item.id === Number(id));
}

export function toggleFavorite(item) {
    if (!validId(item?.id)) throw new Error('Sản phẩm không hợp lệ.');
    const before = favorites();
    const after = before.filter(entry => entry.id !== item.id);
    const added = before.length === after.length;
    if (added) after.unshift(snapshot(item));
    write('favorites', after);
    return added;
}

export function cartRows() {
    return read('cart')
        .filter(row => validId(row?.id) && validId(row.variantId) && validId(row.quantity))
        .map(row => ({...snapshot(row), quantity: row.quantity, selected: row.selected !== false}));
}

export function cartCount() {
    return cartRows().reduce((count, row) => count + row.quantity, 0);
}

export function saveCart(rows) {
    write('cart', rows.map(row => ({
        ...snapshot(row), quantity: row.quantity, selected: row.selected
    })));
}

export function addToCart(product, variant, quantity = 1) {
    if (!validId(product?.id) || !validId(variant?.id) || !validId(quantity)) {
        throw new Error('Chọn biến thể và số lượng hợp lệ.');
    }
    const sku = product.variants?.find(v => v.id === variant.id);
    if (!sku || sku.status !== 'ACTIVE' || !validId(sku.availableQuantity)) {
        throw new Error('Biến thể này hiện không có sẵn.');
    }
    const rows = cartRows();
    const current = rows.find(row => row.variantId === sku.id);
    const total = (current?.quantity || 0) + quantity;
    if (total > sku.availableQuantity) {
        throw new Error('Chỉ còn ' + sku.availableQuantity + ' sản phẩm. Trong giỏ đã có ' + (current?.quantity || 0) + '.');
    }
    const row = {
        id: product.id, name: product.name, variantId: sku.id, shopName: product.shopName,
        price: sku.price, imageUrl: sku.imageUrl || product.images?.[0]?.imageUrl,
        quantity: total, selected: true
    };
    if (current) Object.assign(current, row);
    else rows.unshift(row);
    saveCart(rows);
    return total;
}
