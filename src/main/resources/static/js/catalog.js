import {formatDate} from './date-time.js';
const byId = id => document.getElementById(id);
const productId = location.pathname.match(/^\/products\/(\d+)\/?$/)?.[1];
const shopPath = location.pathname.startsWith('/shops/') ? location.pathname : '';
const params = new URLSearchParams(location.search);
import {element, getJson, photo, showPrices, showAvailability, productCard, favoriteControl} from './cards.js';
import {addToCart, beginCheckout} from './basket.js';
import {announce} from './site.js';
import {showProductReviews} from './reviews.js';

function link(text, url) {
    const anchor = element('a', text);
    anchor.href = url;
    return anchor;
}

function chatLink(anchor, product, share = false) {
    anchor.href = '/account/messages?shopId=' + product.shopId + (share ? '&productId=' + product.id : '');
    anchor.onclick = event => {
        if (sessionStorage.getItem('ute-access')) return;
        event.preventDefault();
        location.assign('/login?next=' + encodeURIComponent(location.pathname + location.search));
    };
}

function listUrl(query) {
    const search = new URLSearchParams(query);
    for (const key of [...search.keys()]) {
        if (!search.get(key)) search.delete(key);
    }
    return (shopPath || '/products') + (search.size ? '?' + search : '');
}

function categoryPath(category, categories) {
    const trail = [];
    while (category && !trail.includes(category)) {
        trail.unshift(category);
        category = categories.get(category.parentId);
    }
    return trail;
}

function pageHeading(title, parents = []) {
    document.title = title + ' | UTECommerce';
    const path = byId('path');
    for (const category of parents) {
        path.append(link(category.name, listUrl({ categoryId: category.id })));
    }
    path.append(element('span', title));
    path.hidden = false;
}

function filters(query, categories, brands) {
    const panel = byId('filters');
    const desktop = matchMedia('(min-width: 992px)');
    panel.open = desktop.matches;
    desktop.onchange = () => { panel.open = desktop.matches; };

    const form = byId('filter-form');
    const inputs = form.elements;
    const paths = [...categories.values()].map(category => {
        const label = categoryPath(category, categories).map(item => item.name).join(' › ');
        return new Option(label, category.id);
    });
    paths.sort((a, b) => a.text.localeCompare(b.text, 'vi'));
    inputs.categoryId.append(...paths);
    for (const brand of brands) inputs.brandId.add(new Option(brand.name, brand.id));
    for (const key of ['categoryId', 'brandId', 'minPrice', 'maxPrice']) {
        inputs[key].value = query[key] || '';
    }
    inputs.inStock.checked = query.inStock === 'true';
    const activeFilters = ['categoryId', 'brandId', 'minPrice', 'maxPrice'].filter(key => query[key]).length
        + Number(inputs.inStock.checked);
    if (activeFilters) panel.querySelector('summary').append(` (${activeFilters})`);
    byId('clear').href = listUrl({ q: query.q });
    const sort = byId('sort');
    sort.value = query.sort || 'newest';
    sort.onchange = () => location.assign(listUrl({ ...query, sort: sort.value, page: 0 }));
    form.oninput = () => inputs.maxPrice.setCustomValidity('');
    form.onsubmit = event => {
        event.preventDefault();
        if (inputs.minPrice.valueAsNumber > inputs.maxPrice.valueAsNumber) {
            inputs.maxPrice.setCustomValidity('Giá tối đa phải lớn hơn hoặc bằng giá tối thiểu.');
            inputs.maxPrice.reportValidity();
            return;
        }
        location.assign(listUrl({ q: query.q, sort: sort.value, ...Object.fromEntries(new FormData(form)) }));
    };
}

function pagination(query, totalPages) {
    if (totalPages <= 1) return;
    const page = Number(query.page || 0);
    const first = Math.max(0, Math.min(page - 2, totalPages - 5));
    const appendPage = (index, label = index + 1) => {
        const anchor = link(label, listUrl({ ...query, page: index }));
        if (index === page) anchor.setAttribute('aria-current', 'page');
        byId('pages').append(anchor);
    };
    if (page > 0) appendPage(page - 1, 'Trước');
    for (let i = first; i < Math.min(totalPages, first + 5); i++) appendPage(i);
    if (page + 1 < totalPages) appendPage(page + 1, 'Sau');
}

function categoryLinks(query, categories, category) {
    const chips = byId('chips');
    const all = [...categories.values()];
    // Offer children of the current category, or its siblings at a leaf.
    const parentId = category && all.some(item => item.parentId === category.id)
        ? category.id : category?.parentId;
    const siblings = all.filter(item => (item.parentId ?? null) === (parentId ?? null));
    if (!siblings.length) {
        chips.hidden = true;
        return;
    }
    const add = (label, id) => {
        const chip = link(label, listUrl({ ...query, categoryId: id ?? '', page: 0 }));
        if (id === category?.id) chip.setAttribute('aria-current', 'page');
        chips.append(chip);
    };
    add('Tất cả', parentId ?? undefined);
    const shown = siblings.slice(0, 6);
    if (siblings.includes(category) && !shown.includes(category)) shown[shown.length - 1] = category;
    for (const item of shown) add(item.name, item.id);
}

function renderStorefront(shop) {
    pageHeading(shop.name);
    const image = (id, url) => {
        if (!url?.startsWith('https://')) return;
        const node = byId(id);
        const img = node instanceof HTMLImageElement ? node : new Image();
        img.alt = '';
        img.referrerPolicy = 'no-referrer';
        img.onload = () => {
            if (node === img) node.hidden = false;
            else node.replaceChildren(img);
        };
        img.src = url;
    };
    byId('store-logo').textContent = [...shop.name][0]?.toUpperCase();
    image('store-logo', shop.logoUrl);
    image('store-banner', shop.bannerUrl);
    byId('store-name').textContent = shop.name;
    if (shop.description) {
        byId('store-description').textContent = shop.description;
        byId('store-description').hidden = false;
    }
    const rating = shop.reviewCount
        ? shop.averageRating.toLocaleString('vi-VN', {maximumFractionDigits: 1}) + '/5 (' + shop.reviewCount + ' đánh giá)'
        : 'Chưa có đánh giá';
    const joined = formatDate(shop.createdAt);
    byId('store-stats').append(element('li', rating), element('li', shop.productCount + ' sản phẩm'),
        element('li', 'Tham gia ' + joined));
    chatLink(byId('shop-chat'), {shopId: shop.id});
    byId('storefront').hidden = false;
    const keyword = byId('keyword');
    keyword.form.action = shopPath;
    keyword.placeholder = 'Tìm trong cửa hàng';
    keyword.setAttribute('aria-label', keyword.placeholder);
    byId('empty').querySelector('a').href = shopPath;
    byId('title').parentElement.hidden = true;
}

function renderList({ items, totalElements, totalPages }, query, categories, brands) {
    const category = categories.get(Number(query.categoryId));
    const title = category?.name || (query.q ? 'Kết quả tìm kiếm' : 'Tất cả sản phẩm');
    if (!shopPath && (category || query.q)) pageHeading(title, categoryPath(category, categories).slice(0, -1));
    byId('title').textContent = title;
    if (category?.description) {
        byId('intro').textContent = category.description;
        byId('intro').hidden = false;
    }
    categoryLinks(query, categories, category);
    filters(query, categories, brands);
    byId('keyword').value = query.q || '';
    byId('results').textContent = `${totalElements} sản phẩm` + (query.q ? ` cho “${query.q}”` : '');
    byId('products').append(...items.map(productCard));
    if (!items.length) {
        const empty = byId('empty');
        if (Object.keys(query).some(key => key !== 'sort' && query[key])) {
            empty.querySelector('h3').textContent = 'Không tìm thấy sản phẩm phù hợp.';
            empty.querySelector('a').hidden = false;
        }
        empty.hidden = false;
    }
    pagination(query, totalPages);
    byId('catalog').hidden = false;
}

function gallery(product) {
    const urls = [...new Set([...product.images, ...product.variants].map(item => item.imageUrl).filter(Boolean))];
    const thumbnails = byId('thumbnails');
    function display(url = urls[0]) {
        photo(byId('main-photo'), url, product.name);
        Array.from(thumbnails.children).forEach((button, index) => {
            button.setAttribute('aria-pressed', urls[index] === url);
        });
    }
    if (urls.length > 1) {
        urls.forEach((url, index) => {
            const button = document.createElement('button');
            button.className = 'photo';
            button.setAttribute('aria-label', 'Xem ảnh ' + (index + 1));
            button.onclick = () => display(url);
            photo(button, url);
            thumbnails.append(button);
        });
    }
    return display;
}

function renderDetail(product, categories, brands, attributes) {
    pageHeading(product.name, categoryPath(categories.get(product.categoryId), categories));
    const maker = brands.find(brand => brand.id === product.brandId);
    if (maker) {
        byId('maker').textContent = maker.name;
        byId('maker').href = listUrl({ brandId: maker.id });
        byId('maker').hidden = false;
    }
    byId('name').textContent = product.name;
    byId('shop-name').textContent = product.shopName;
    byId('shop').href = '/shops/' + encodeURIComponent(product.shopSlug);
    chatLink(byId('chat-now'), product, true);
    if (product.shortDescription) {
        byId('summary').textContent = product.shortDescription;
        byId('summary').hidden = false;
    }
    if (product.description) {
        byId('description').querySelector('p').textContent = product.description;
        byId('description').hidden = false;
    }
    if (product.specifications.length) {
        const list = byId('specs').querySelector('dl');
        for (const spec of product.specifications) {
            list.append(element('dt', spec.name), element('dd', spec.value));
        }
        byId('specs').hidden = false;
    }

    const display = gallery(product);
    const values = new Map();
    for (const attribute of attributes) {
        for (const value of attribute.values) values.set(value.id, { name: attribute.name, value: value.value });
    }
    const variants = byId('variants');
    const selected = product.variants.find(item => item.id === Number(params.get('variant')))
        || product.variants.find(item => item.availableQuantity > 0) || product.variants[0];
    let current = selected;
    const quantity = byId('quantity');
    const message = byId('order-message');
    favoriteControl(byId('save-item'), () => ({
        id:product.id, name:product.name, shopName:product.shopName, variantId:current.id,
        variantCount:product.variants.length, availableQuantity:current.availableQuantity, originalPrice:current.originalPrice,
        price:current.price, imageUrl:current.imageUrl || product.images[0]?.imageUrl
    }));
    byId('less').onclick = () => quantity.stepDown();
    byId('more').onclick = () => quantity.stepUp();
    let purchasing = false;
    async function purchase(immediate) {
        if (purchasing || !quantity.reportValidity()) return;
        purchasing = true;
        byId('add').disabled = byId('buy').disabled = true;
        try {
            const row = await addToCart(product,current,quantity.valueAsNumber);
            message.textContent = '';
            if (immediate) beginCheckout([row]);
            else announce('Đã thêm vào giỏ hàng.');
        } catch (error) { message.textContent = error.message; }
        finally {
            purchasing = false;
            byId('add').disabled = byId('buy').disabled = !current.availableQuantity;
        }
    }
    byId('add').onclick = event => { if (event.detail <= 1) purchase(false); };
    byId('buy').onclick = event => { if (event.detail <= 1) purchase(true); };
    for (const variant of product.variants) {
        const attrs = variant.attributeValueIds.map(id => values.get(id)).filter(Boolean);
        const label = variant.name || attrs.map(item => item.value).join(' / ') || variant.sku;
        const button = element('button', label);
        if (variant.name && product.variants.some(other => other !== variant && other.name === variant.name)) {
            button.append(' · ' + variant.sku);
        }
        const choose = () => {
            current = variant;
            message.textContent = '';
            quantity.value = variant.availableQuantity ? 1 : 0;
            quantity.max = variant.availableQuantity;
            for (const id of ['add','buy','quantity','more','less']) byId(id).disabled = !variant.availableQuantity;
            history.replaceState(null,'','/products/' + product.id + '?variant=' + variant.id);
            for (const option of variants.children) option.setAttribute('aria-pressed', option === button);
            showPrices(byId('price'), variant);
            const summary = attrs.map(item => item.name + ' ' + item.value);
            if (variant.weightGram != null) summary.push(variant.weightGram + ' g');
            byId('attributes').textContent = summary.join(' · ');
            byId('sku').textContent = 'SKU ' + variant.sku;
            showAvailability(byId('availability'), variant.availableQuantity, true);
            display(variant.imageUrl || undefined);
        };
        button.setAttribute('aria-pressed', 'false');
        button.onclick = choose;
        variants.append(button);
        if (variant === selected) choose();
    }
    byId('detail').hidden = false;
    showProductReviews(byId('review-feed'), byId('review-link'), product.id, getJson);
}

async function load() {
    const query = {};
    for (const key of ['q', 'categoryId', 'brandId', 'minPrice', 'maxPrice', 'inStock', 'sort', 'page']) {
        const value = params.get(key)?.trim();
        if (value) query[key] = value;
    }
    const path = productId ? '/products/' + productId : listUrl(query);
    const [options, result, shop] = await Promise.all([
        getJson('/api/catalog/options'),
        getJson(shopPath ? '/api' + shopPath + '/products' + path.slice(shopPath.length) : '/api/catalog' + path),
        shopPath ? getJson('/api' + shopPath) : null
    ]);
    if (shop) renderStorefront(shop);
    const categories = new Map(options.categories.map(item => [item.id, item]));
    if (productId) renderDetail(result, categories, options.brands, options.attributes);
    else renderList(result, query, categories, options.brands);
    byId('feedback').hidden = true;
}

load().catch(error => {
    const messages = {
        '400': 'Bộ lọc chưa hợp lệ. Hãy chọn lại khoảng giá hoặc danh mục.',
        '404': shopPath ? 'Cửa hàng này hiện không hoạt động.' : 'Sản phẩm này hiện không có trên sàn.'
    };
    byId('message').textContent = messages[error.message] || 'Không thể tải sản phẩm. Vui lòng thử lại sau.';
    byId('feedback').querySelector('a').hidden = false;
});
