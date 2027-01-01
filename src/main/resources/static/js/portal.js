const paths = {
    store:'M2 8l2-5h16l2 5v1a2.5 2.5 0 0 1-5 0 2.5 2.5 0 0 1-5 0 2.5 2.5 0 0 1-5 0 2.5 2.5 0 0 1-5 0Zm2 4v9h16v-9M9 21v-6h6v6',
    dashboard:'M3 3h7v10H3z M14 3h7v6h-7z M3 17h7v4H3z M14 13h7v8h-7z',
    products:'M3 7l9-5 9 5v10l-9 5-9-5z M3 7l9 5 9-5 M12 12v10 M7.5 4.5l9 5',
    categories:'M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z',
    orders:'M4 6h16l1 15H3z M9 9V5a3 3 0 1 1 6 0v4',
    shipments:'M3 17H1V5h13v12H8m6 0h2m5 0h2v-6l-4-4h-5m0 4h9M8 17a2.5 2.5 0 1 0-5 0 2.5 2.5 0 1 0 5 0m13 0a2.5 2.5 0 1 0-5 0 2.5 2.5 0 1 0 5 0',
    cancellations:'M4 6h16l1 15H3z M9 9V5a3 3 0 1 1 6 0v4M10 12l4 4m-4 0 4-4',
    done:'M21 12a9 9 0 1 1-9-9 9 9 0 0 1 9 9ZM8 12l3 3 5-6',
    users:'M11 8a4 4 0 1 1-8 0 4 4 0 1 1 8 0 M1 20v-2c0-5 12-5 12 0v2 M15 5a4 4 0 0 1 0 7 M17 15c3 0 5 2 5 5',
    inventory:'M2 21V8l10-5 10 5v13H2Z M6 21V11h12v10 M6 15h12 M6 18h12',
    promotions:'M3 3h9l10 10-9 9L3 12z M8 7a1 1 0 1 0 .01 0',
    reviews:'M12 2l3 6 7 1-5 5 1 7-6-3-6 3 1-7-5-5 7-1z',
    chat:'M3 4h18v13H8l-5 4zM7 9h10M7 13h6',
    reports:'M4 20v-8h3v8z M10 20V4h3v16z M16 20V9h3v11z',
    menu:'M3 6h18M3 12h18M3 18h18',
    search:'M17 10a7 7 0 1 0-14 0 7 7 0 0 0 14 0M15 15l6 6',
    alerts:'M3 18h18l-2-4V9a7 7 0 0 0-14 0v5zM10 21h4',
    logout:'M10 3H4v18h6M10 12h12M17 7l5 5-5 5',
    review:'M9 4H5v17h14V4h-4 M9 2h6v4H9z M8 13l3 3 5-6',
    attributes:'M3 6h12m4 0h2M3 12h2m4 0h12M3 18h10m4 0h4 M15 4h4v4h-4zM5 10h4v4H5zM13 16h4v4h-4z',
    brands:'M3 3h9l10 10-9 9L3 12z M8 7a1 1 0 1 0 .01 0',
    add:'M5 12h14 M12 5v14',
    print:'M6 9V3h12v6 M6 17H3V9h18v8h-3 M6 14h12v7H6z'
};
paths.vouchers = paths.shopVouchers = paths.promotions;
paths.messages = paths.chat;
paths.shopProfile = paths.store;
paths.manager = paths.review;
paths.banners = paths.products;
paths.commissions = paths.promotions;
paths['audit-logs'] = paths.review;
paths.shopReviews = paths.reviews;
export const icon = key => `<svg aria-hidden="true" viewBox="0 0 24 24"><path d="${paths[key]}"/></svg>`;

export function landingPage(roles) {
    if (roles.includes('ADMIN')) return '/admin';
    if (roles.includes('MANAGER')) return '/manager';
    if (roles.includes('SELLER')) return '/manage';
    return '/';
}

// Session storage remains the same source as the account, catalog and admin clients.
export async function portalRequest(path, method = 'GET', body) {
    const token = sessionStorage.getItem('ute-access');
    function login() {
        location.replace('/login?next=' + encodeURIComponent(location.pathname + location.search + location.hash));
        throw new Error('Vui lòng đăng nhập để tiếp tục.');
    }
    if (!token) login();
    const headers = {Authorization:'Bearer ' + token};
    if (body && !(body instanceof FormData)) {
        headers['Content-Type'] = 'application/json';
        body = JSON.stringify(body);
    }
    let response;
    try {
        response = await fetch('/api/' + path, {method,headers,body,cache:'no-store'});
    } catch {
        throw new Error('Không thể kết nối. Vui lòng thử lại.');
    }
    const result = await response.json().catch(() => null);
    if (token !== sessionStorage.getItem('ute-access')) throw new Error('Phiên đăng nhập đã thay đổi.');
    if (response.status === 401) {
        sessionStorage.removeItem('ute-access');
        sessionStorage.removeItem('ute-user-id');
        login();
    }
    if (!response.ok) {
        const errors = {
            400:'Vui lòng kiểm tra lại thông tin.',
            403:'Tài khoản không có quyền thực hiện thao tác này.',
            404:'Không tìm thấy dữ liệu.',
            409:'Dữ liệu đã thay đổi. Vui lòng tải lại trang.',
            413:'Ảnh quá lớn. Vui lòng chọn ảnh nhỏ hơn.'
        };
        throw new Error(result?.message || errors[response.status] || 'Không thể hoàn tất yêu cầu. Vui lòng thử lại.');
    }
    return result;
}

export function consoleLinks(roles) {
    const admin = roles.includes('ADMIN');
    const pages = [];
    if (admin) pages.push(['dashboard','Tổng quan','/admin']);
    if (admin || roles.includes('MANAGER')) pages.push(['manager','Trung tâm vận hành','/manager']);
    if (roles.includes('SELLER')) pages.push(
        ['dashboard','Tổng quan cửa hàng','/manage#dashboard'],
        ['shopProfile','Thông tin cửa hàng','/manage#shopProfile'],
        ['orders','Quản lý đơn hàng','/manage#orders'], ['cancellations','Yêu cầu hủy đơn','/manage#cancellations'],
        ['products','Sản phẩm','/manage#products'], ['inventory','Tồn kho','/manage#inventory'],
        ['shopVouchers','Mã giảm giá shop','/manage#shopVouchers'],
        ['shopReviews','Đánh giá sản phẩm','/manage#shopReviews'],
        ['messages','Tin nhắn khách hàng','/manage#messages']
    );
    if (admin) pages.push(
        ['review','Duyệt sản phẩm','/manage#review'], ['categories','Danh mục','/manage#categories'],
        ['brands','Thương hiệu','/manage#brands'], ['attributes','Thuộc tính','/manage#attributes'],
        ['orders','Đơn hàng','/admin/orders'], ['users','Người dùng','/admin/users'],
        ['promotions','Khuyến mãi','/admin/promotions'], ['vouchers','Mã giảm giá sàn','/manage#vouchers'],
        ['reviews','Đánh giá','/admin/reviews'], ['banners','Banner','/admin/banners'], ['commissions','Hoa hồng','/admin/commissions'],
        ['audit-logs','Nhật ký hệ thống','/admin/audit-logs'],
        ['chat','Chat hỗ trợ','/admin/chat'], ['reports','Báo cáo','/admin/reports']
    );
    return pages;
}

export function mountDrawer() {
    const el = id => document.getElementById(id);
    function drawer(open) {
        el('sidebar').classList.toggle('open',open);
        el('shade').hidden = !open;
        el('menu').setAttribute('aria-expanded', String(open));
        document.querySelector('header').inert = open;
        el('content').inert = open;
        if (open) el('sidebar').querySelector('a').focus();
        else el('menu').focus();
    }
    el('menu').onclick = () => drawer(true);
    el('shade').onclick = () => drawer(false);
    document.addEventListener('keydown', e => { if (e.key === 'Escape' && !el('shade').hidden) drawer(false); });
    matchMedia('(min-width:1024px)').onchange = () => drawer(false);
}

export function table(headers, rows) {
    if (!rows.length) return '<p class="empty">Chưa có dữ liệu phù hợp.</p>';
    return `<div class="scroller" tabindex="0"><table><thead><tr>${headers.map(h => `<th scope="col">${h}</th>`).join('')}</tr></thead>
        <tbody>${rows.map(row => '<tr>' + row.map((cell,i) => `<td data-label="${headers[i]}"><div>${cell}</div></td>`).join('') + '</tr>').join('')}</tbody></table></div>`;
}
