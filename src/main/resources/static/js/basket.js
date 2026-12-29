// Account data lives in memory for this document. Only the verified profile selects a legacy key.
const token = sessionStorage.getItem('ute-access');
const validId = id => Number.isSafeInteger(id) && id > 0;
const guestKey = list => 'ute-shop:guest:' + list;
let account;
let cart = [];
let wishlist = [];
const changed = () => window.dispatchEvent(new Event('basket-change'));
const warn = message => window.dispatchEvent(new CustomEvent('basket-warning', {detail:message}));

export function storageKey(list) {
    if (!token) return guestKey(list);
    if (!account) throw new Error('Vui lòng đăng nhập lại.');
    return 'ute-shop:' + account.id + ':' + list;
}

export function clearSession() {
    if (token !== sessionStorage.getItem('ute-access')) return;
    const id = sessionStorage.getItem('ute-user-id');
    for (const key of Object.keys(sessionStorage)) {
        if (key.startsWith('ute-shop:' + id + ':')) sessionStorage.removeItem(key);
    }
    sessionStorage.removeItem('ute-access');
    sessionStorage.removeItem('ute-user-id');
    sessionStorage.removeItem('ute-merge');
    cart = [];
    wishlist = [];
    account = null;
    changed();
}

function checkSession() {
    if (sessionStorage.getItem('ute-access') !== token) throw new Error('Phiên đăng nhập đã thay đổi.');
}

export async function request(path, method = 'GET', body, key) {
    checkSession();
    const headers = {Authorization:'Bearer ' + token};
    if (key) headers['Idempotency-Key'] = key;
    if (body) headers['Content-Type'] = 'application/json';
    let response;
    try {
        response = await fetch('/api/' + path, {method, headers, body:JSON.stringify(body), cache:'no-store'});
    } catch {
        throw new Error('Không thể kết nối. Vui lòng thử lại.');
    }
    checkSession();
    if (response.status === 401) {
        clearSession();
        location.replace('/login?next=' + encodeURIComponent(location.pathname + location.search));
        throw new Error('Phiên đăng nhập đã hết hạn.');
    }
    const result = await response.json().catch(() => null);
    checkSession();
    if (!response.ok || !result) {
        const fallback = response.status === 403 ? 'Chức năng này dành cho khách hàng.' : 'Không thể tải dữ liệu mua sắm.';
        const error = new Error(response.status < 500 && result?.message || fallback);
        error.status = response.status;
        throw error;
    }
    return result;
}

export const profile = token ? request('account').then(user => {
    account = user;
    sessionStorage.setItem('ute-user-id',String(user.id));
    // Revalidate an idle page when the login lifetime elapses. Only the server decides on 401.
    const remaining = Number(sessionStorage.getItem(storageKey('expires'))) - Date.now();
    if (remaining > 0 && remaining < 2147482000) {
        setTimeout(() => request('account').catch(() => {}),remaining + 1000);
    }
    return user;
}) : Promise.resolve(null);

function read(key) {
    try {
        const rows = JSON.parse(localStorage.getItem(key));
        return Array.isArray(rows) ? rows : [];
    } catch {
        return [];
    }
}

function write(key, items) {
    try {
        if (items.length) localStorage.setItem(key, JSON.stringify(items));
        else {
            localStorage.removeItem(key);
            if (key.startsWith('ute-shop:guest:')) localStorage.removeItem(key + ':owner');
        }
    } catch {
        throw new Error('Không thể lưu. Vui lòng cho phép trình duyệt lưu dữ liệu.');
    }
}

function snapshot({id,name,price,originalPrice,imageUrl,variantId,shopName,variantCount,availableQuantity}) {
    return {
        id, name:String(name || ''), price:Number(price) || 0, originalPrice:Number(originalPrice) || null,
        imageUrl:typeof imageUrl === 'string' && /^https:\/\//i.test(imageUrl) ? imageUrl : null,
        variantId:validId(variantId) ? variantId : null, shopName:String(shopName || ''),
        variantCount, availableQuantity
    };
}

export function favorites() {
    if (token) return wishlist;
    return read(guestKey('favorites')).filter(item => validId(item?.id)).map(snapshot);
}

export function isFavorite(id) {
    return favorites().some(item => item.id === Number(id));
}

export function cartRows() {
    if (token) return cart;
    return read(guestKey('cart'))
        .filter(row => validId(row?.id) && validId(row.variantId) && validId(row.quantity))
        .map(row => ({...snapshot(row), quantity:row.quantity, selected:row.selected !== false}));
}

export function cartCount() {
    return cartRows().reduce((count, row) => count + row.quantity, 0);
}

function acceptCart(result) {
    cart = result.shops.flatMap(shop => shop.items.map(item => ({
        ...item, id:item.productId, name:item.productName, shopId:shop.shopId, shopName:shop.shopName,
        variant:[item.sku, item.variantName, ...item.attributes].filter(Boolean).join(' · '),
        available:item.availableStock, unavailable:!item.available, selected:item.available
    })));
    changed();
}

function acceptWishlist(result) {
    wishlist = Array.isArray(result) ? result.map(id => ({id})) :
        result.items.map(item => ({...item, id:item.productId, name:item.productName}));
    changed();
}

// Re-read after each response so a concurrent guest edit is never silently discarded.
async function migrate(key, isCart) {
    const identify = row => isCart ? row?.variantId : row?.id;
    const source = read(key);
    const valid = source.filter(row => validId(identify(row)) &&
        (!isCart || validId(row.quantity) && row.quantity <= 2147483647));
    if (valid.length !== source.length) warn('Có dữ liệu cũ không hợp lệ. Đã giữ lại trên thiết bị.');
    for (let start = 0; start < valid.length; start += 500) {
        const batch = valid.slice(start, start + 500);
        const body = isCart ? {items:batch.map(({variantId,quantity}) => ({variantId,quantity}))}
            : {productIds:batch.map(identify)};
        const result = await request(isCart ? 'customer/cart/merge' : 'customer/wishlist/merge', 'POST', body);
        const rejected = new Map(result.rejected.map(item => [item.id,item.reason]));
        const done = new Set(batch.filter(row => !rejected.has(identify(row))).map(row => JSON.stringify(row)));
        write(key, read(key).filter(row => !done.has(JSON.stringify(row))));
        if (rejected.size) {
            const names = batch.filter(row => rejected.has(identify(row)))
                .map(row => (row.name || '#' + identify(row)) + ' — ' + rejected.get(identify(row)));
            warn('Chưa đồng bộ được ' + names.join(', '));
        }
    }
}

async function initialize(list) {
    const user = await profile;
    if (!user?.roles.includes('CUSTOMER')) return;
    const isCart = list === 'cart';
    const sync = async () => {
        const guest = guestKey(list);
        const pending = guest + ':owner';
        // Only consume a guest snapshot at sign-in. A different tab may be shopping as a guest.
        if (sessionStorage.getItem('ute-merge') === String(user.id) && read(guest).length) {
            const owner = localStorage.getItem(pending);
            if (!owner || owner === String(user.id)) {
                localStorage.setItem(pending, String(user.id));
                await migrate(guest, isCart);
            } else {
                warn('Danh sách khách đang chờ đồng bộ với tài khoản đã đăng nhập trước đó.');
            }
        }
        await migrate(storageKey(list), isCart);
    };
    try {
        if (navigator.locks) await navigator.locks.request('ute-merge-' + list, sync);
        else await sync();
    } catch {
        checkSession();
        warn('Đồng bộ chưa hoàn tất. Dữ liệu vẫn được giữ để thử lại khi đăng nhập.');
    }
    if (isCart) acceptCart(await request('customer/cart'));
    else acceptWishlist(await request(location.pathname === '/account/wishlist' ? 'customer/wishlist' : 'customer/wishlist/ids'));
}

export const cartReady = initialize('cart');
export const wishlistReady = initialize('favorites');
Promise.allSettled([cartReady, wishlistReady]).then(() => {
    if (account && token === sessionStorage.getItem('ute-access')) sessionStorage.removeItem('ute-merge');
});

function requireCustomer() {
    checkSession();
    if (token && !account?.roles.includes('CUSTOMER')) throw new Error('Chức năng này dành cho khách hàng.');
}

let pendingWishlist = Promise.resolve();
export function toggleFavorite(item) {
    const update = async () => {
        await wishlistReady;
        requireCustomer();
        if (!validId(item?.id)) throw new Error('Sản phẩm không hợp lệ.');
        const added = !isFavorite(item.id);
        if (token) {
            acceptWishlist(await request('customer/wishlist/' + item.id, added ? 'PUT' : 'DELETE'));
        } else {
            const next = favorites().filter(entry => entry.id !== item.id);
            if (added) next.unshift(snapshot(item));
            write(guestKey('favorites'), next);
            changed();
        }
        return added;
    };
    pendingWishlist = pendingWishlist.then(update, update);
    return pendingWishlist;
}

function saveGuest(rows) {
    write(guestKey('cart'), rows.map(row => ({...snapshot(row), quantity:row.quantity, selected:row.selected})));
    changed();
}

// Apply responses in click order when different cards are used in quick succession.
let pendingAdd = Promise.resolve();
export function addToCart(product, variant, quantity = 1) {
    const update = () => add(product, variant, quantity);
    pendingAdd = pendingAdd.then(update, update);
    return pendingAdd;
}

async function add(product, variant, quantity) {
    await cartReady;
    requireCustomer();
    if (!validId(product?.id) || !validId(variant?.id) || !validId(quantity)) {
        throw new Error('Chọn biến thể và số lượng hợp lệ.');
    }
    const sku = product.variants?.find(v => v.id === variant.id);
    if (!sku || sku.status !== 'ACTIVE' || !validId(sku.availableQuantity) || quantity > sku.availableQuantity) {
        throw new Error('Biến thể này không có đủ hàng.');
    }
    if (token) {
        acceptCart(await request('customer/cart/items','POST',{variantId:sku.id,quantity}));
        return cart.find(row => row.variantId === sku.id);
    }
    const rows = cartRows();
    const current = rows.find(row => row.variantId === sku.id);
    const total = (current?.quantity || 0) + quantity;
    if (total > sku.availableQuantity) throw new Error('Chỉ còn ' + sku.availableQuantity + ' sản phẩm.');
    const row = {id:product.id, name:product.name, variantId:sku.id, shopName:product.shopName,
        price:sku.price, imageUrl:sku.imageUrl || product.images?.[0]?.imageUrl, quantity:total, selected:true};
    if (current) Object.assign(current, row);
    else rows.unshift(row);
    saveGuest(rows);
    return row;
}

export async function editCart(row, quantity) {
    requireCustomer();
    if (token) {
        const path = 'customer/cart' + (row ? '/items/' + row.cartItemId : '');
        acceptCart(await request(path, quantity == null ? 'DELETE' : 'PUT', quantity == null ? undefined : {quantity}));
    } else if (!row) {
        saveGuest([]);
    } else {
        const next = cartRows().filter(item => item.variantId !== row.variantId || quantity != null);
        if (quantity != null) next.find(item => item.variantId === row.variantId).quantity = quantity;
        saveGuest(next);
    }
}

export async function reloadCart() {
    requireCustomer();
    if (token) acceptCart(await request('customer/cart'));
}

export function beginCheckout(rows) {
    requireCustomer();
    if (!token) {
        sessionStorage.setItem(guestKey('selection'), JSON.stringify(rows.map(r => r.variantId)));
        location.assign('/login?next=/cart');
        return;
    }
    if (!rows.length || rows.some(row => row.unavailable || !validId(row.cartItemId))) {
        throw new Error('Vui lòng chọn sản phẩm còn hàng.');
    }
    sessionStorage.setItem(storageKey('checkout'),JSON.stringify(rows.map(row => row.cartItemId)));
    location.assign('/checkout');
}

window.addEventListener('storage', event => {
    if (!token && (!event.key || event.key.startsWith('ute-shop:guest:'))) changed();
});
window.addEventListener('pageshow', event => { if (event.persisted) location.reload(); });
