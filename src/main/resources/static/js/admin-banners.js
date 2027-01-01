import {portalRequest, table} from './portal.js';
import {byId, esc, field, select, modal} from './manage-ui.js';
import {stamp} from './dashboard.js';

const path = 'admin/banners';
function edit(item, reload) {
    const form = field('title','Tiêu đề và mô tả ảnh',item.title,'required maxlength="255"')+
        field('targetUrl','Liên kết nội bộ',item.targetUrl,'maxlength="500" placeholder="/promotions"')+
        field('sortOrder','Thứ tự hiển thị',item.sortOrder ?? 0,'type="number" min="0" max="2147483647" required')+
        select('active','Trạng thái',[['true','Bật'],['false','Tắt']],String(item.active ?? true))+
        field('startAt','Bắt đầu (giờ Việt Nam)',item.startAt?.slice(0,16),'type="datetime-local"')+
        field('endAt','Kết thúc (giờ Việt Nam)',item.endAt?.slice(0,16),'type="datetime-local"')+
        field('image','Ảnh JPEG, PNG hoặc WebP, tối đa 5 MB','',
            'type="file" accept="image/png,image/jpeg,image/webp" '+(item.id?'':'required'))+
        '<img id="banner-preview" class="img-fluid" alt="Xem trước banner" hidden>';
    modal(item.id?'Sửa banner':'Tạo banner',form,'Lưu banner',async values=>{
        const data = new FormData();
        for (const [key,value] of Object.entries(values)) {
            if (key==='image'?value.size:value!=='') data.set(key,value);
        }
        await portalRequest(item.id?path+'/'+item.id:path,item.id?'PUT':'POST',data);
        await reload();
    },true);
    const preview=byId('banner-preview'), image=byId('edit-form').elements.image;
    let url;
    const update=()=>{
        if (url) URL.revokeObjectURL(url);
        url = image.files[0] && URL.createObjectURL(image.files[0]);
        preview.hidden = !(url || item.imageUrl);
        if (!preview.hidden) preview.src=url || item.imageUrl;
    };
    image.onchange=update;
    byId('editor').addEventListener('close',()=>{if(url) URL.revokeObjectURL(url);},{once:true});
    update();
}

export async function showBanners(root) {
    byId('editor').classList.add('admin-users-dialog');
    byId('actions').innerHTML='<button class="gold">Tạo banner</button>';
    byId('actions').firstChild.onclick=()=>edit({},()=>load(0));
    async function load(page) {
        root.innerHTML='<p role="status">Đang tải…</p>';
        try {
            const {items,totalPages}=await portalRequest(path+'?page='+page);
            const rows=items.map((item,index)=>[
                `<img width="120" class="img-fluid" src="${esc(item.imageUrl)}" alt=""><b> ${esc(item.title)}</b>
                <small>${esc(item.targetUrl)}</small>`,item.sortOrder,stamp(item.startAt),stamp(item.endAt),item.active?'Bật':'Tắt',
                `<div class="tools"><button data-edit="${index}">Sửa</button><button data-toggle="${index}">${item.active?'Tắt':'Bật'}</button></div>`
            ]);
            root.innerHTML=`<section class="panel">${table(['Banner','Thứ tự','Bắt đầu','Kết thúc','Trạng thái','Thao tác'],rows)}
                <nav class="pager"><span>Trang ${page+1}</span><div class="tools">
                ${page?'<button data-page="-1">Trước</button>':''}
                ${page+1<totalPages?'<button data-page="1">Sau</button>':''}</div></nav></section>`;
            root.onclick=async event=>{
                const button=event.target.closest('button');
                if (!button) return;
                const data=button.dataset;
                if (data.page) return load(page+Number(data.page));
                if (data.edit!=null) return edit(items[data.edit],()=>load(page));
                const item=items[data.toggle];
                button.disabled=true;
                try {
                    await portalRequest(path+'/'+item.id+'/status','PATCH',{active:!item.active});
                    await load(page);
                } catch(error) {
                    byId('notice').textContent=error.message;
                    button.disabled=false;
                }
            };
        } catch(error) { root.textContent=error.message; }
    }
    await load(0);
}
