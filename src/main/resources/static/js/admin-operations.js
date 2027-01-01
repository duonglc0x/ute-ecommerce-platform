import {portalRequest, table} from './portal.js';
import {esc, byId, field, modal} from './manage-ui.js';
import {label, auditState, labels} from './manager-details.js';
import {stamp} from './dashboard.js';

const states = {ACTIVE:'Đang áp dụng',UPCOMING:'Sắp áp dụng',EXPIRED:'Đã kết thúc'};
const ratePath = 'admin/commissions';
const line = (name, value) => `<div class="rowline"><span>${name}</span><b>${value}</b></div>`;
const scope = item => [item.shopName || 'Tất cả cửa hàng',item.categoryName || 'Tất cả danh mục'].map(esc).join(' · ');
const rate = item => item.rate.toLocaleString('vi-VN')+'%';

function editCommission(item, saved) {
    const planned = item?.state==='UPCOMING';
    const html = (item ? `<p>${scope(item)} · ${rate(item)}</p>` :
        field('shopId','ID cửa hàng','', 'type="number" min="1" placeholder="Tất cả cửa hàng"') +
        field('categoryId','ID danh mục','','type="number" min="1" placeholder="Tất cả danh mục"')) +
        field('rate','Tỷ lệ (%)',item?.rate ?? '','type="number" required min="0" max="100" step="0.01"') +
        field('effectiveFrom','Bắt đầu',planned?item.effectiveFrom.slice(0,16):'','type="datetime-local"') +
        field('effectiveTo','Kết thúc',item?.effectiveTo?.slice(0,16) || '','type="datetime-local"') +
        '<p>Bỏ trống ngày bắt đầu để áp dụng ngay. Bỏ trống ngày kết thúc để áp dụng vô thời hạn.</p>';
    modal(!item?'Tạo cấu hình':planned?'Sửa lịch áp dụng':'Thay thế cấu hình', html, 'Lưu cấu hình', async values=>{
        const input = {
            shopId:item?.shopId ?? (Number(values.shopId)||null),categoryId:item?.categoryId ?? (Number(values.categoryId)||null),
            rate:values.rate,effectiveFrom:values.effectiveFrom || null,effectiveTo:values.effectiveTo || null
        };
        await portalRequest(item?ratePath+'/'+item.id:ratePath,item?'PUT':'POST',input);
        await saved();
    });
}
function select(name, title, options) {
    return `<label>${title}<select name="${name}"><option value="">Tất cả</option>${Object.entries(options)
        .map(([key,text])=>`<option value="${key}">${esc(text)}</option>`).join('')}</select></label>`;
}
function filters(commission) {
    if (commission) return select('state','Hiệu lực',states);
    const types = ['USER','BANNER','COMMISSION','SHOP','PRODUCT','REVIEW','COD','SHIPMENT','CANCELLATION','REFUND'];
    return field('q','Tìm kiếm','','type="search" maxlength="100" placeholder="Người thực hiện, thao tác"') +
        field('actorId','ID người thực hiện','','type="number" min="1"')+
        select('action','Thao tác',Object.fromEntries(Object.entries(labels).filter(([key])=>
            key.includes('_') && !['IN_TRANSIT','OUT_FOR_DELIVERY'].includes(key))))+
        select('entityType','Đối tượng',Object.fromEntries(types.map(k=>[k,labels[k]])))+
        field('entityId','ID đối tượng','','type="number" min="1"')+
        field('from','Từ ngày','','type="date"')+field('to','Đến ngày','','type="date"');
}
const op = (action,title,id) => `<button data-op="${action}" data-id="${id}">${title}</button>`;
function commissionRows(items) {
    return table(['Phạm vi','Tỷ lệ','Áp dụng từ','Kết thúc','Trạng thái','Thao tác'],items.map(item=>[
        `<b>#${item.id}</b> ${scope(item)}`,rate(item),stamp(item.effectiveFrom),stamp(item.effectiveTo),
        states[item.state],item.state==='EXPIRED'?'—':`<div class="tools">${op('edit',item.state==='ACTIVE'?'Thay thế':'Sửa',item.id)}
        ${item.state==='ACTIVE'?op('expire','Kết thúc',item.id):''}</div>`
    ]));
}
function auditRows(items) {
    return table(['Thời gian','Người thực hiện','Thao tác','Đối tượng','Lý do','Chi tiết'],items.map(item=>[
        stamp(item.createdAt),esc(item.actorName),label(item.action),label(item.entityType)+' #'+(item.entityId??'—'),
        esc(item.reason||'—'),op('detail','Xem',item.id)
    ]));
}
function auditDetail(entry) {
    modal('Nhật ký #'+entry.id,line('Thời gian',stamp(entry.createdAt))+
        line('Người thực hiện',esc(entry.actorName)+(entry.actorId?' #'+entry.actorId:''))+
        line('Thao tác',label(entry.action))+line('Đối tượng',label(entry.entityType)+' #'+(entry.entityId??'—'))+
        line('Trước',auditState(entry,entry.before))+line('Sau',auditState(entry,entry.after))+
        line('Lý do',esc(entry.reason || '—')),null,null,true);
}

export async function adminOperations(root, section) {
    const commission = section==='commissions', path='admin/'+section;
    byId('editor').classList.add('admin-users-dialog');
    root.innerHTML = `<section class="panel"><form class="db-controls">${filters(commission)}
        <button class="gold">Lọc</button><a class="btn-link" href="/admin/${section}">Đặt lại</a></form>
        <p role="status"></p><div data-rows></div></section>`;
    const form = root.querySelector('form'), output=root.querySelector('[data-rows]'), message=form.nextElementSibling;
    let query = new URLSearchParams(location.search), version = 0;
    for (const input of form.elements) if (input.name && query.has(input.name)) input.value=query.get(input.name);
    async function load(page=0) {
        const current = ++version;
        query.set('page',page);
        history.replaceState(null,'','?'+query);
        message.textContent='Đang tải…';
        output.replaceChildren();
        try {
            const data = await portalRequest(path+'?'+query);
            if (version!==current) return;
            if (page && page>=data.totalPages) return load(Math.max(0,data.totalPages-1));
            message.textContent='';
            output.innerHTML = (commission?commissionRows:auditRows)(data.items)+
                `<nav class="pager" aria-label="Phân trang"><span>${data.totalElements} kết quả · Trang ${page+1}</span>
                <div class="tools">${page?op('page','Trước',page-1):''}${page+1<data.totalPages?op('page','Sau',page+1):''}</div></nav>`;
        } catch(error) {
            if (version===current) message.textContent=error.message;
        }
    }
    form.onsubmit = e=>{
        e.preventDefault();
        query=new URLSearchParams([...new FormData(form)].filter(([,value])=>value));
        load();
    };
    async function saved() {
        form.reset();
        query=new URLSearchParams();
        await load();
        if (!message.textContent) message.textContent='Đã lưu cấu hình hoa hồng.';
    }
    if (commission) {
        byId('actions').innerHTML='<button class="gold">Tạo cấu hình</button>';
        byId('actions').firstChild.onclick=()=>editCommission(null,saved);
    }
    output.onclick=async e=>{
        const button=e.target.closest('[data-op]');
        if (!button) return;
        const {op:action,id}=button.dataset;
        if (action==='page') return load(Number(id));
        button.disabled=true;
        try {
            const item=await portalRequest(path+'/'+id);
            if (action==='detail') auditDetail(item);
            if (action==='edit') editCommission(item,saved);
            if (action==='expire') modal('Kết thúc hiệu lực',`<p>${scope(item)} · ${rate(item)}</p>
                <p>Đơn mới sẽ dùng cấu hình có hiệu lực kế tiếp theo thứ tự ưu tiên.</p>`,'Kết thúc ngay',async()=>{
                await portalRequest(path+'/'+id+'/expire','POST');
                await saved();
            });
        } catch(error) { message.textContent=error.message; }
        finally { button.disabled=false; }
    };
    await load(/^\d{1,6}$/.test(query.get('page'))?Number(query.get('page')):0);
}
