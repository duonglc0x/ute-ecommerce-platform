import {announce} from './site.js';
import {productCard, getJson} from './cards.js';

const byId = id => document.getElementById(id);
const deals = location.pathname === '/promotions';

function tile(label, url, photo, path) {
    const a = document.createElement('a');
    a.className = 'panel';
    a.href = url;
    const text = document.createElement('span');
    text.textContent = label;
    const svg = document.createElementNS('http://www.w3.org/2000/svg','svg');
    const symbol = document.createElementNS(svg.namespaceURI,'path');
    symbol.setAttribute('d',path);
    svg.setAttribute('viewBox','0 0 24 24');
    svg.setAttribute('aria-hidden','true');
    svg.append(symbol);
    if (photo && /^https:\/\//i.test(photo)) {
        const img = new Image();
        img.alt = '';
        img.referrerPolicy = 'no-referrer';
        img.onerror = () => img.replaceWith(svg);
        img.src = photo;
        a.append(img);
    } else a.append(svg);
    a.append(text);
    return a;
}

function categoryIcon(name) {
    if (/tai nghe|âm thanh/i.test(name)) return 'M3 16v-5a9 9 0 0 1 18 0v5 M3 12h4v9H5a2 2 0 0 1-2-2z M21 12h-4v9h2a2 2 0 0 0 2-2z';
    if (/đồng hồ/i.test(name)) return 'M19 12a7 7 0 1 1-14 0 7 7 0 1 1 14 0 M8 6l1-4h6l1 4 M8 18l1 4h6l1-4 M12 8v4l3 2';
    if (/game|trò chơi/i.test(name)) return 'M8 6h8q4 0 5 5l1 6q0 5-6-1H8q-6 6-6 1l1-6q1-5 5-5z M6 11h4m-2-2v4 M15 12h.1 M18 10h.1';
    if (/điện thoại/i.test(name)) return 'M6 2h12v20H6z M11 19h2';
    if (/máy tính|laptop|công nghệ|điện tử/i.test(name)) return 'M3 4h18v13H3z M1 20h22';
    if (/nhà cửa|gia dụng|nội thất/i.test(name)) return 'M2 11l10-9 10 9 M5 9v12h14V9 M10 21v-7h4v7';
    if (/thời trang|quần áo/i.test(name)) return 'M9 3a3 3 0 0 0 6 0l7 4-3 5-2-1v10H7V11l-2 1-3-5z';
    if (/làm đẹp|mỹ phẩm/i.test(name)) return 'M8 10h8v12H8z M9 10V5l6-3v8 M8 14h8';
    if (/phụ kiện/i.test(name)) return 'M3 3h9l10 10-9 9L3 12z M8 7a1 1 0 1 0 .01 0';
    return 'M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z';
}

function departments(categories) {
    const main = categories.filter(c => !c.parentId).slice(0,8);
    byId('departments').hidden = !main.length;
    main.forEach(c => byId('category-strip').append(tile(c.name,'/products?categoryId='+c.id,c.imageUrl,categoryIcon(c.name))));
}

function shops(items) {
    const shops = new Map(items.map(p => [p.shopSlug, p.shopName]));
    byId('shops').hidden = !shops.size;
    [...shops].slice(0,3).forEach(([slug, name]) => byId('shop-list').append(tile(name, '/shops/' + encodeURIComponent(slug), null,
        'M4 10v11h16V10M2 8l2-5h16l2 5v1a2.5 2.5 0 0 1-5 0 2.5 2.5 0 0 1-5 0 2.5 2.5 0 0 1-5 0 2.5 2.5 0 0 1-5 0ZM9 21v-6h6v6')));
}

async function render() {
    const {items} = await getJson('/api/catalog/products' + (deals ? '?discounted=true' : ''));
    byId('loading').textContent = items.length ? '' : deals ? 'Chưa có sản phẩm giảm giá.' : 'Chưa có sản phẩm được đăng bán.';
    byId('fresh').append(...items.slice(0,4).map(productCard));
    if (items.length > 4) {
        byId('also').hidden = false;
        byId('more-items').append(...items.slice(4,deals ? 12 : 8).map(productCard));
    }
    if (!deals) shops(items);
}

if (!deals) getJson('/api/catalog/options').then(data => departments(data.categories))
    .catch(() => announce('Không thể tải danh mục.'));
render().catch(() => { byId('loading').textContent = 'Không thể tải danh sách sản phẩm. Vui lòng thử lại.'; });

const track = document.querySelector('.banner-track');
if (track) {
    document.querySelectorAll('.banner-tools button').forEach((button, index) => {
        button.onclick = () => {
            const count = track.children.length;
            const current = Math.round(track.scrollLeft / track.clientWidth);
            track.scrollLeft = ((current + (index ? 1 : -1) + count) % count) * track.clientWidth;
        };
    });
}
