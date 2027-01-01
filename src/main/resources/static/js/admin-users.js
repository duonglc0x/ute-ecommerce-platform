import {portalRequest, table, icon} from './portal.js';
import {byId, esc, money, field, select, area, modal} from './manage-ui.js';

const base = 'admin/console/users';
const roles = ['CUSTOMER','SELLER','MANAGER','ADMIN'];
const statuses = ['ACTIVE','BANNED','PENDING','INACTIVE'];
const actions = {
    ban:'Khóa tài khoản', unban:'Mở khóa tài khoản',
    'grant-manager':'Cấp quyền quản lý', 'revoke-manager':'Thu hồi quyền quản lý'
};
const historyLabels = {
    USER_BANNED:actions.ban, USER_UNBANNED:actions.unban,
    MANAGER_GRANTED:actions['grant-manager'], MANAGER_REVOKED:actions['revoke-manager'],
    CHANGE_ROLES:'Thay đổi vai trò', CHANGE_STATUS:'Thay đổi trạng thái'
};
const shopLabels = {PENDING:'Chờ duyệt', ACTIVE:'Hoạt động', SUSPENDED:'Tạm ngưng', REJECTED:'Bị từ chối'};
const calendar = new Intl.DateTimeFormat('vi-VN', {
    timeZone:'Asia/Ho_Chi_Minh', day:'2-digit', month:'2-digit', year:'numeric'
});
const clock = new Intl.DateTimeFormat('vi-VN', {
    timeZone:'Asia/Ho_Chi_Minh', hour:'2-digit', minute:'2-digit', hourCycle:'h23'
});
const date = value => calendar.format(new Date(value));

function identity(user) {
    const image = /^https:\/\//i.test(user.avatarUrl)
        ? `<img class="person-avatar" src="${esc(user.avatarUrl)}" alt="" referrerpolicy="no-referrer" loading="lazy">`
        : `<span class="person-avatar" aria-hidden="true">${esc(user.name.trim().slice(0,1).toUpperCase())}</span>`;
    return `<div class="person-id">${image}<div><b>${esc(user.name)}</b><small>#${user.id}</small></div></div>`;
}

function filters({input, term, labels}) {
    const options = keys => [['','Tất cả'], ...keys.map(k => [k,labels[k]])];
    return `<form class="filters people-filters" role="search">
        ${field('q','Tên, email hoặc số điện thoại',term,'type="search" maxlength="255"')}
        ${select('role','Vai trò',options(roles),input.get('role'))}
        ${select('status','Trạng thái',options(statuses),input.get('status'))}
        ${field('from','Đăng ký từ',input.get('from'),'type="date"')}
        ${field('to','Đến ngày',input.get('to'),'type="date"')}
        ${select('sort','Sắp xếp',[['newest','Mới nhất'],['oldest','Cũ nhất'],['name','Họ tên A–Z']],input.get('sort'))}
        <div class="tools"><button class="gold">${icon('search')}Tìm kiếm</button>
        <a href="/admin/users" class="link">Bỏ lọc</a></div></form>`;
}

function contact(user) {
    return `${esc(user.email)}<small>${user.verified ? 'Đã xác thực email' : 'Chưa xác thực email'}</small>`;
}

function history(rows) {
    if (!rows.length) return '<p>Chưa có thao tác quản lý tài khoản.</p>';
    return rows.map(row => `<div class="rowline">
        <div><b>${esc(historyLabels[row.action] || 'Thay đổi tài khoản')}</b>
        <small>${esc(row.actorName)} · ${date(row.createdAt)} ${clock.format(new Date(row.createdAt))}</small>
        <p>${esc(row.reason)}</p></div></div>`).join('');
}

export function personDetail({person:u, orders, parcels, recent, shop, history:logs}, {me, pill}) {
    const manager = u.roles.includes('MANAGER');
    const buttons = [u.status === 'BANNED' ? 'unban' : 'ban'];
    if (manager) buttons.push('revoke-manager');
    else if (u.verified && u.status === 'ACTIVE') buttons.push('grant-manager');
    const controls = u.id === me.id ? '<p>Bạn đang xem tài khoản của mình.</p>'
        : buttons.map(action => `<button type="button" data-decision="${action}" class="${action === 'ban' ? 'bad' : ''}">${actions[action]}</button>`).join('');
    return `<section class="panel">
        <div class="between">${identity(u)}${pill(u.status)}</div>
        <div class="rowline"><div>${contact(u)}</div>${esc(u.phone || 'Chưa có số điện thoại')}</div>
        <div class="rowline"><div>${u.roles.map(pill).join('')}</div>Đăng ký ${date(u.createdAt)}</div>
        <div class="tools mt-3">${controls}</div>
        </section>
        ${shop ? `<section class="panel"><div class="between"><h3>${esc(shop.name)}</h3>
        <a href="/manager/shops?q=${shop.id}" class="link">Quản lý cửa hàng</a></div>
        <p>${shopLabels[shop.status]} · ${shop.products} sản phẩm · ${shop.orders} đơn shop</p>
        <div class="rowline">Doanh thu dự kiến<b>${money(shop.sellerRevenue)}</b></div></section>` : ''}
        <section class="panel"><h3>Lịch sử mua hàng · ${orders} đơn</h3>
        <p>Đơn theo cửa hàng · ${parcels.completed} hoàn thành · ${parcels.cancelled} đã hủy</p>
        <div class="rowline">Giá trị đơn shop hoàn thành<b>${money(parcels.completedAmount)}</b></div>
        ${recent.map(row => `<div class="rowline"><div>
            <a class="link" href="/admin/orders/${row.id}">${esc(row.code)}</a>
            <small>${esc(row.parcel)}</small></div>${pill(row.status)}${money(row.total)}</div>`).join('')}
        </section>
        <section class="panel"><h3>Thao tác quản lý gần đây</h3>${history(logs)}</section>`;
}

async function openPerson(id, context) {
    const data = await portalRequest(base + '/' + id);
    modal('Chi tiết tài khoản',personDetail(data,context),null,null,true);
    byId('fields').onclick = event => {
        const action = event.target.closest('[data-decision]')?.dataset.decision;
        if (!action) return;
        const prompt = `<div>${identity(data.person)}<p>${esc(data.person.email)}</p></div>
            <p>${action === 'unban' ? 'Tài khoản sẽ trở về trạng thái trước khi khóa. Người dùng cần đăng nhập lại.'
                : 'Thao tác này sẽ kết thúc các phiên đăng nhập của người dùng.'}</p>
            ${action === 'ban' ? area('reason','Lý do khóa (bắt buộc)','',2000) +
                '<small>Lý do được lưu trong nhật ký. Không nhập thông tin bí mật.</small>' : ''}`;
        modal(actions[action], prompt, actions[action], async values => {
            const reason = values.reason?.trim();
            if (action === 'ban' && !reason) throw new Error('Vui lòng nhập lý do khóa.');
            await portalRequest(`${base}/${id}/${action}`, 'POST', reason ? {reason} : undefined);
            try {
                byId('view').innerHTML = await userDirectory(context);
                byId('notice').textContent = 'Đã cập nhật tài khoản ' + data.person.name + '.';
                byId('notice').scrollIntoView({block:'center'});
            } catch {
                byId('notice').textContent = 'Đã lưu thay đổi. Tải lại trang để xem dữ liệu mới.';
            }
        });
        if (action === 'ban') byId('edit-form').elements.reason.required = true;
    };
}

export async function userDirectory(context) {
    const {input, term, page, stats, pill, pager, labels, count} = context;
    const query = new URLSearchParams({q:term,page});
    for (const key of ['role','status','from','to','sort']) {
        if (input.get(key)) query.set(key,input.get(key));
    }
    let data;
    try {
        data = await portalRequest(base + '?' + query);
    } catch (error) {
        return `<section class="panel">${filters(context)}<p role="alert">${esc(error.message)}</p></section>`;
    }
    const {items, hasNext, counts:c} = data;
    const overview = stats([['Tổng tài khoản',count(c.total),'users'],['Đang hoạt động',count(c.active),'done'],
        ['Đã khóa',count(c.banned),'cancellations'],['Đăng ký tháng này',count(c.registeredThisMonth),'add']]);
    const groups = roles.map(role => {
        const total = c[role.toLowerCase() + 's'];
        return `<a href="?role=${role}" ${input.get('role') === role ? 'aria-current="true"' : ''}>
            ${labels[role]} <b>${count(total)}</b></a>`;
    }).join('');
    const rows = items.map(u => [
        identity(u), contact(u) + '<small>' + esc(u.phone || '—') + '</small>', u.roles.map(pill).join(''),
        date(u.createdAt), pill(u.status),
        `<button data-person="${u.id}" aria-label="Chi tiết tài khoản ${esc(u.name)}">Chi tiết</button>`
    ]);
    byId('editor').classList.add('admin-users-dialog');
    byId('view').onclick = async event => {
        const button = event.target.closest('[data-person]');
        if (!button) return;
        button.disabled = true;
        byId('notice').textContent = 'Đang tải hồ sơ…';
        try {
            await openPerson(button.dataset.person,context);
            byId('notice').textContent = '';
        } catch (failure) {
            byId('notice').textContent = failure.message;
        } finally {
            button.disabled = false;
        }
    };
    return overview + `<section class="panel"><nav class="people-groups" aria-label="Tài khoản theo vai trò">${groups}</nav>
        ${filters(context)}
        ${table(['Người dùng','Liên hệ','Vai trò','Đăng ký','Trạng thái','Thao tác'],rows)}
        ${pager({hasNext})}</section>`;
}
