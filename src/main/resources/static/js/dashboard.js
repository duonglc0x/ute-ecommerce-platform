import {icon, portalRequest} from './portal.js';
import {esc, money} from './manage-ui.js';
import {statusNames, shipmentNames} from './order-display.js';
import {label, detailButton} from './manager-details.js';

const endpoints = {admin:'admin/console/dashboard', manager:'manager/dashboard/statistics', seller:'seller/dashboard'};
const counts = new Intl.NumberFormat('vi-VN',{maximumFractionDigits:2});
const day = value => value.split('-').reverse().join('/');
export const stamp = value => value ? day(value.slice(0,10)) + ' ' + value.slice(11,16) : '—';
const none = '<p class="db-none">Chưa có dữ liệu.</p>';
const today = () => new Intl.DateTimeFormat('sv-SE',{timeZone:'Asia/Ho_Chi_Minh'}).format(new Date());
export function dates(preset, to = today()) {
    if (preset === 'month') return [to.slice(0,8)+'01', to];
    if (preset === 'year') return [to.slice(0,4)+'-01-01', to];
    const date = new Date(to + 'T00:00:00Z');
    date.setUTCDate(date.getUTCDate() - Number(preset) + 1);
    return [date.toISOString().slice(0,10), to];
}
const currentLabels = {
    users:'Tài khoản', customers:'Khách hàng', shops:'Cửa hàng', activeShops:'Shop hoạt động',
    pendingShops:'Shop chờ duyệt', suspendedShops:'Shop tạm ngưng', products:'Sản phẩm', pendingProducts:'Sản phẩm chờ duyệt',
    totalRevenue:'Doanh thu dự kiến tích lũy', todayRevenue:'Doanh thu dự kiến hôm nay', monthRevenue:'Doanh thu dự kiến tháng này',
    orders:'Tổng đơn shop', pending:'Chờ xác nhận', processing:'Đã xác nhận và chuẩn bị', shipping:'Đang giao',
    completed:'Đã hoàn thành', cancelled:'Đã hủy', pendingCancellations:'Yêu cầu hủy đang chờ',
    activeProducts:'Đang bán', lowStock:'Sắp hết hàng (1–5)', outOfStock:'Hết hàng', rating:'Điểm trung bình',
    reviews:'Lượt đánh giá', unread:'Tin nhắn chưa đọc', visibleReviews:'Đánh giá hiển thị', hiddenReviews:'Đánh giá đã ẩn',
    failed:'Giao thất bại', delivered:'Giao thành công', pendingCod:'Chờ thu COD'
};
const periodLabels = {
    sales:'Tiền hàng sau giảm giá', sellerRevenue:'Doanh thu dự kiến của shop', commission:'Hoa hồng sàn',
    collected:'Tiền đã thu', orders:'Đơn shop mới', completed:'Hoàn thành trong kỳ', cancelled:'Đã hủy trong số đơn mới',
    registrations:'Tài khoản mới', subtotal:'Tiền hàng trước giảm giá', shopDiscount:'Voucher shop',
    platformDiscount:'Voucher toàn sàn', shipping:'Phí vận chuyển', customerDue:'Khách phải trả',
    commissionAfterVoucher:'Hoa hồng trừ voucher sàn', vietqr:'Đã thu VietQR', cod:'Đã thu COD',
    refunded:'Đã hoàn', netCollected:'Đã thu sau hoàn tiền'
};
const links = {
    shops:'shops', pendingShops:'shops?status=PENDING', suspendedShops:'shops?status=SUSPENDED',
    activeShops:'shops?status=ACTIVE', products:'products', pendingProducts:'products?status=PENDING',
    visibleReviews:'reviews?status=VISIBLE', hiddenReviews:'reviews?status=HIDDEN', pending:'orders?status=PENDING',
    shipping:'orders?status=SHIPPING', failed:'shipments?status=FAILED', delivered:'shipments?status=DELIVERED',
    pendingCancellations:'cancellations?status=PENDING', pendingCod:'shipments?status=COD_PENDING', newShops:'shops'
};
const titles = {recentOrders:'Đơn hàng gần đây',newShops:'Cửa hàng mới đăng ký',pendingProducts:'Sản phẩm chờ duyệt',
    audit:'Nhật ký gần đây',lowStock:'Sản phẩm sắp hết hàng',unanswered:'Đánh giá chưa phản hồi',pendingShops:'Hồ sơ chờ duyệt',
    pendingCancellations:'Yêu cầu hủy đang chờ',failed:'Giao thất bại',pendingCod:'Chờ xác nhận thu COD'};
export function compare(value, before) {
    if (!before) return value ? 'Kỳ trước bằng 0' : 'Không đổi';
    const delta = 100 * (value - before) / Math.abs(before);
    return Math.abs(delta) < .005 ? 'Không đổi' : (delta > 0 ? '↑ ' : '↓ ') + counts.format(Math.abs(delta)) + '%';
}

function cards(values, role, previous, show = () => true) {
    const labels = previous ? periodLabels : currentLabels;
    return `<div class="db-cards">${Object.entries(labels).filter(([key]) => Object.hasOwn(values,key) && show(key)).map(([key,title]) => {
        const href = previous || role === 'seller' ? '' : links[key] ? '/manager/'+links[key]
            : key === 'customers' ? '/admin/users?role=CUSTOMER' : key === 'users' ? '/admin/users' : '';
        const cash = previous ? !['orders','completed','cancelled','registrations'].includes(key) : key.endsWith('Revenue');
        const value = values[key];
        const body = `<span>${title}</span><b>${cash ? money(value) : counts.format(value)}</b>
            ${previous ? `<small>${compare(value,previous[key])}</small>` : ''}`;
        return href ? `<a href="${href}">${body}</a>` : `<div>${body}</div>`;
    }).join('')}</div>`;
}
const panel = (title, body) => `<article class="db-panel"><h3>${title}</h3>${body}</article>`;
function plot(title, series, field, bar=false, cash=false) {
    const values = series.map(p => p[field]);
    const max = Math.max(0,...values);
    if (!max) return panel(title,none);
    const step = 480 / values.length;
    const format = value => cash ? money(value) : counts.format(value);
    const points = values.map((v,i) => [step*(i+.5),160-145*v/max]);
    const svg = `<svg class="db-plot" viewBox="0 0 480 168" role="img" aria-label="${title}">
        <path d="M0 15H480M0 87H480M0 160H480" stroke="#dfe5ee"/>
        ${bar ? '' : `<polyline points="${points.map(p=>p.join(',')).join(' ')}" stroke="#126969" stroke-width="3"/>`}
        ${points.map(([x,y],i) => `<g><title>${day(series[i].date)} · ${format(values[i])}</title>${bar
            ? `<rect x="${x-Math.min(20,step*.37)}" y="${y}" width="${Math.min(40,step*.74)}" height="${160-y}" fill="#345586"/>`
            : `<circle cx="${x}" cy="${y}" r="${series.length>60?1:3}" fill="#126969"/>`}</g>`).join('')}</svg>`;
    return panel(title,`<p>Cao nhất · ${format(max)}</p>${svg}
        <div class="db-axis"><span>${day(series[0].date)}</span><span>${day(series.at(-1).date)}</span></div>
        <details><summary>Xem theo ngày</summary><div class="db-scroll">${series.map((p,i)=>
            `<div class="db-axis"><span>${day(p.date)}</span><b>${format(values[i])}</b></div>`).join('')}</div></details>`);
}

function ring(title, values, labels) {
    const palette = ['#29436e','#d4a62a','#147672','#ab534b','#764d95','#607383','#b37339','#38582a'];
    const rows = Object.entries(values).filter(([,v])=>v>0);
    const total = rows.reduce((sum,[,n])=>sum+n,0);
    if (!total) return panel(title,none);
    let offset = 0;
    const stops = rows.map(([,n],i) => {
        const start = offset;
        offset += n/total*100;
        return `${palette[i]} ${start}% ${offset}%`;
    });
    return panel(title,`<div class="db-share"><div class="db-ring" style="background:conic-gradient(${stops})"><b>${counts.format(total)}</b></div>
        <div>${rows.map(([k,n],i)=>`<p><i style="background:${palette[i]}"></i>${esc(labels[k] || k)} · ${n} (${counts.format(100*n/total)}%)</p>`).join('')}</div></div>`);
}
function ranking(rows, shops=false) {
    const max = Math.max(1,...rows.map(r=>shops?r.total:r.units));
    return panel(shops?'Cửa hàng dẫn đầu theo tiền hàng sau giảm giá':'Sản phẩm bán chạy · trước giảm giá',
        rows.map(r=>`<div class="db-rank"><div class="db-axis"><span>${esc(r.name)}</span><b>${r.units} ${shops?'đơn':'sp'} · ${money(r.total)}</b></div>
            <div style="width:${100*(shops?r.total:r.units)/max}%"></div></div>`).join('') || none);
}
function queue(key, rows, role) {
    const href = ({recentOrders:role==='seller'?'#orders':'/admin/orders',audit:'/admin/audit-logs',
        lowStock:'#inventory',unanswered:'#shopReviews'})[key] || '/manager/'+links[key];
    const body = rows.map(row=>{
        const hrefRow = key==='recentOrders' && role==='admin' ? href+'/'+row.id : href;
        const status = key==='lowStock' ? 'Còn '+esc(row.detail) : key==='unanswered' ? esc(row.status)+' sao'
            : key==='recentOrders' ? esc(statusNames[row.status] || row.status) : label(row.status);
        const quick = role==='manager' && ['pendingProducts','pendingShops'].includes(key);
        const start = quick ? '<div' : `<a href="${hrefRow}"`;
        const end = quick ? detailButton(key==='pendingProducts'?'products':'shops',row.id)+'</div>' : '</a>';
        return `${start} class="db-axis db-row"><span><b>${key==='audit'?label(row.name):esc(row.name)}</b>
            <small>${key==='lowStock'?'':esc(row.detail)}</small></span><span>${status}<small>${esc(stamp(row.createdAt))}</small></span>${end}`;
    }).join('');
    return panel(`<a href="${href}">${titles[key]} →</a>`,body || none);
}
export function renderDashboard(data, role) {
    const {current, period, previous, series, statuses, shipments, tables, topShops, topProducts} = data;
    const manager = role === 'manager', seller = role === 'seller';
    const charts = manager ? [
        ring('Trạng thái đơn shop',statuses,statusNames), ring('Trạng thái vận đơn',shipments,shipmentNames),
        plot('Hồ sơ cửa hàng mới',series,'shops',true),plot('Lượt duyệt sản phẩm',series,'approvals',true)
    ] : [
        plot(seller?'Doanh thu dự kiến theo ngày':'Tiền hàng sau giảm giá theo ngày',series,seller?'sellerRevenue':'sales',false,true),
        plot('Đơn shop mới theo ngày',series,'orders',true),ring('Trạng thái đơn tạo trong kỳ',statuses,statusNames),
        ...(seller?[]:[plot('Đăng ký mới theo ngày',series,'registrations'),ranking(topShops,true)]), ranking(topProducts)
    ];
    const headline = seller ? ['sales','sellerRevenue','orders','completed'] : ['sales','commission','collected','sellerRevenue'];
    const snapshot = `<h2>${icon('dashboard')} Hiện tại</h2>${cards(current,role)}`;
    return `${manager?snapshot:''}<h2>${icon('reports')} ${day(data.from)} – ${day(data.to)}</h2>
        ${manager?'':`<p>So với kỳ liền trước cùng số ngày. Tiền hàng và hoa hồng theo ngày hoàn thành. ${seller?'Chưa bao gồm việc chi trả cho shop.':'Tiền thu và hoàn theo ngày giao dịch.'}</p>
            ${cards(period,role,previous,key=>headline.includes(key))}`}
        <div class="db-grid">${charts.join('')}</div>
        ${manager?'':`<h2>${icon('orders')} Chi tiết trong kỳ</h2>
        <div class="db-ledger">${cards(period,role,previous,key=>!headline.includes(key))}</div>${snapshot}`}
        <h2>${icon('orders')} ${manager?'Công việc cần xử lý':'Hoạt động gần đây'}</h2>
        <div class="db-grid">${Object.keys(titles).filter(k=>tables[k]).map(k=>queue(k,tables[k],role)).join('')}</div>`;
}

export function dashboard(root, role, request=portalRequest) {
    root.innerHTML = `<div class="db-board"><form class="db-controls">
        <label>Thời gian<select name="preset"><option value="1">Hôm nay</option><option value="7">7 ngày qua</option>
        <option value="30" selected>30 ngày qua</option><option value="month">Tháng này</option>
        <option value="year">Năm nay</option><option value="custom">Tùy chọn</option></select></label>
        <label>Từ ngày<input type="date" name="from" required></label>
        <label>Đến ngày<input type="date" name="to" required></label><button class="gold">Cập nhật</button>
        </form><div role="status"></div><div data-report></div></div>`;
    const form = root.querySelector('form.db-controls'), {preset,from,to} = form.elements;
    const output = root.querySelector('[data-report]'), status = form.nextElementSibling;
    let serial = 0;
    async function load() {
        const id = ++serial;
        status.textContent = 'Đang tải thống kê…';
        output.setAttribute('aria-busy','true');
        try {
            const data = await request(endpoints[role]+'?'+new URLSearchParams({from:from.value,to:to.value}));
            if (id !== serial) return;
            output.innerHTML = renderDashboard(data,role);
            status.textContent = '';
        } catch (error) {
            if (id !== serial) return;
            output.replaceChildren();
            status.textContent = error.message;
        } finally {
            if (id === serial) output.removeAttribute('aria-busy');
        }
    }
    from.onchange = to.onchange = () => { preset.value='custom'; };
    form.onsubmit = e=>{ e.preventDefault(); load(); };
    preset.onchange = () => {
        if (preset.value==='custom') return from.focus();
        [from.value,to.value] = dates(preset.value);
        load();
    };
    preset.onchange();
}
