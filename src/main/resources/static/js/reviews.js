const levels = [5,4,3,2,1];
const esc = text => String(text ?? '').replace(/[&<>"']/g, c => ({
    '&':'&amp;', '<':'&lt;', '>':'&gt;', '"':'&quot;', "'":'&#39;'
})[c]);
const stamp = value => new Date(value).toLocaleString('vi-VN',{dateStyle:'medium',timeStyle:'short'});
const secure = url => /^https:\/\//i.test(url);
const score = stats => stats.total ? Number(stats.average).toFixed(1) : '—';
const star = '<svg aria-hidden="true" viewBox="0 0 24 24"><path d="M12 2l3 6 7 1-5 5 1 7-6-3-6 3 1-7-5-5 7-1z"/></svg>';

function summary(stats, seller) {
    const total = Number(stats.total);
    return `<div class="rv-summary">
        <div class="rv-score">
            <strong>${star}${score(stats)}<span>/5</span></strong>
            <span>${total.toLocaleString('vi-VN')} đánh giá</span>
            ${seller ? `<span class="tag warn">${Number(stats.unanswered)} chưa phản hồi</span>` : ''}
        </div>
        <div class="rv-bars">${levels.map(n => {
            const count = Number(stats.stars[n] || 0);
            return `<div><span>${n} sao</span>
                <progress aria-label="${n} sao" value="${count}" max="${total || 1}"></progress>
                <span>${count.toLocaleString('vi-VN')}</span></div>`;
        }).join('')}</div>
    </div>`;
}

function reviewCard(row, product = false) {
    const name = row.reviewerName || 'Khách hàng';
    const images = row.images.filter(secure);
    const avatar = secure(row.avatarUrl)
        ? `<img src="${esc(row.avatarUrl)}" alt="" loading="lazy" referrerpolicy="no-referrer">`
        : esc(name.trim().at(0));
    return `<article class="rv-card">
        <div class="rv-avatar" aria-hidden="true">${avatar}</div>
        <div class="rv-body">
            <div class="rv-byline">
                <strong>${esc(name)}</strong>
                <span class="rv-verified">Đã mua hàng</span>
                <time>${stamp(row.createdAt)}</time>
            </div>
            <div class="rv-stars" role="img" aria-label="${Number(row.rating)} trên 5 sao">
                ${levels.map((_,index) => `<span class="${index < row.rating ? 'rv-lit' : ''}">${star}</span>`).join('')}
            </div>
            ${product ? '' : `<strong>${esc(row.productName)}</strong>`}
            <div class="rv-variant">Phân loại · ${esc(row.variantName || row.sku)}</div>
            ${row.comment ? `<p>${esc(row.comment)}</p>` : ''}
            ${images.length ? `<div class="rv-images">${images.map((url,index) =>
                `<button type="button" aria-label="Xem ảnh đánh giá ${index+1}">
                    <img src="${esc(url)}" alt="Ảnh đánh giá ${index+1}" loading="lazy" referrerpolicy="no-referrer">
                </button>`).join('')}</div>` : ''}
            ${row.sellerReply ? `<div class="rv-reply">
                <div class="rv-byline"><strong>Phản hồi của cửa hàng</strong>
                ${row.repliedAt ? `<time>${stamp(row.repliedAt)}</time>` : ''}</div>
                <p>${esc(row.sellerReply)}</p></div>` : ''}
        </div>
    </article>`;
}

function enableGallery(container) {
    for (const button of container.querySelectorAll('.rv-images button')) {
        button.onclick = () => {
            const dialog = document.createElement('dialog');
            dialog.className = 'rv-dialog rv-zoom';
            dialog.setAttribute('aria-label',button.getAttribute('aria-label'));
            dialog.innerHTML = '<form method="dialog"><button>Đóng</button></form>';
            dialog.append(button.querySelector('img').cloneNode());
            dialog.onclose = () => dialog.remove();
            document.body.append(dialog);
            dialog.showModal();
        };
    }
}

export function showReview(container, row) {
    container.innerHTML = reviewCard(row);
    enableGallery(container);
}

function failure(container, text, retry) {
    container.innerHTML = `<div class="rv-state"><span>${esc(text)}</span><button type="button">Thử lại</button></div>`;
    container.querySelector('button').onclick = () => retry();
}

function pager(page, count) {
    if (count < 2) return '';
    return `<nav class="rv-pager" aria-label="Phân trang đánh giá">
        <button type="button" data-page="${page-1}" ${page === 0 ? 'disabled' : ''}>Trước</button>
        <span>Trang ${page+1} / ${count}</span>
        <button type="button" data-page="${page+1}" ${page+1 >= count ? 'disabled' : ''}>Sau</button>
    </nav>`;
}

const productFilters = `<div class="rv-filters" role="group" aria-label="Lọc đánh giá">
    <button type="button" data-query="" aria-pressed="true">Tất cả</button>
    ${levels.map(n => `<button type="button" data-query="rating=${n}" aria-pressed="false">${n} sao</button>`).join('')}
    <button type="button" data-query="hasImages=true" aria-pressed="false">Có hình ảnh</button>
    <button type="button" data-query="hasComment=true" aria-pressed="false">Có bình luận</button>
</div>`;

const sellerFilters = `<form class="rv-filters" role="search" aria-label="Lọc đánh giá">
    <label>Sản phẩm<input type="search" name="q" maxlength="255" placeholder="Nhập tên sản phẩm"></label>
    <label>Mức sao<select name="rating"><option value="">Tất cả</option>
        ${levels.map(n => `<option value="${n}">${n} sao</option>`).join('')}
    </select></label>
    <label>Phản hồi<select name="replied"><option value="">Tất cả</option>
        <option value="false">Chưa phản hồi</option><option value="true">Đã phản hồi</option>
    </select></label>
    <button class="primary">Tìm kiếm</button>
</form>`;

function mount(container, {request, seller, onSummary, onReply}) {
    container.innerHTML = `<div class="rv-feed ${seller ? 'rv-seller' : ''}">
        <div class="rv-stats" role="status"></div>
        ${seller ? sellerFilters : productFilters}
        <div class="rv-count" role="status"></div>
        <div class="rv-list" tabindex="-1"></div>
    </div>`;
    const root = container.firstElementChild;
    const stats = root.querySelector('.rv-stats');
    const filters = root.querySelector('.rv-filters');
    const count = root.querySelector('.rv-count');
    const list = root.querySelector('.rv-list');
    let page = 0, revision = 0, summaryRevision = 0;
    let query = new URLSearchParams();

    async function loadStats() {
        const version = ++summaryRevision;
        stats.textContent = 'Đang tải thống kê…';
        try {
            const result = await request('/summary');
            if (version !== summaryRevision) return;
            stats.innerHTML = summary(result,seller);
            onSummary?.(result);
        } catch {
            if (version === summaryRevision) failure(stats,'Không tải được thống kê đánh giá.',loadStats);
        }
    }

    async function loadPage(index, focus = false) {
        const version = ++revision;
        count.textContent = 'Đang tải đánh giá…';
        list.replaceChildren();
        page = index;
        query.set('page',page);
        try {
            const result = await request('?' + query);
            if (version !== revision || !root.isConnected) return;
            const {items, totalPages, totalElements} = result;
            if (page > 0 && !items.length) return loadPage(Math.max(0,totalPages - 1));
            if (!items.length) {
                count.textContent = query.size > 1 ? 'Không có đánh giá phù hợp với bộ lọc.'
                    : seller ? 'Cửa hàng chưa có đánh giá.' : 'Chưa có đánh giá nào cho sản phẩm này';
                return;
            }
            count.textContent = `${totalElements} đánh giá · Mới nhất trước`;
            list.innerHTML = items.map(row => `<div class="rv-entry">
                ${reviewCard(row,!seller)}
                ${seller ? `<div class="rv-actions">
                    ${row.status !== 'VISIBLE' ? '<span class="tag">Đã ẩn</span>' : ''}
                    <span class="tag ${row.sellerReply ? 'ok' : 'warn'}">${row.sellerReply ? 'Đã phản hồi' : 'Chưa phản hồi'}</span>
                    <button type="button">${row.sellerReply ? 'Xem và sửa phản hồi' : 'Xem và phản hồi'}</button>
                </div>` : ''}
            </div>`).join('') + pager(page,totalPages);
            enableGallery(list);
            list.querySelectorAll('.rv-actions button').forEach((button,i) => {
                button.onclick = () => onReply(items[i], () => {
                    if (!root.isConnected) return;
                    loadStats();
                    loadPage(page);
                });
            });
            list.querySelectorAll('[data-page]').forEach(button => {
                button.onclick = () => loadPage(Number(button.dataset.page),true);
            });
            if (focus) list.focus();
        } catch {
            if (version === revision) failure(count,'Không tải được danh sách đánh giá.',() => loadPage(page));
        }
    }

    if (seller) {
        filters.onsubmit = event => {
            event.preventDefault();
            query = new URLSearchParams();
            for (const [key,value] of new FormData(filters)) if (value.trim()) query.set(key,value.trim());
            loadPage(0);
        };
        filters.querySelectorAll('select').forEach(select => select.onchange = () => filters.requestSubmit());
    } else {
        filters.onclick = event => {
            const selected = event.target.closest('button');
            if (!selected) return;
            for (const option of filters.children) option.setAttribute('aria-pressed',option === selected);
            query = new URLSearchParams(selected.dataset.query);
            loadPage(0);
        };
    }
    loadStats();
    loadPage(0);
}

export function showProductReviews(container, link, id, getJson) {
    mount(container,{
        request: suffix => getJson('/api/products/' + id + '/reviews' + suffix),
        onSummary: stats => {
            link.innerHTML = stats.total ? `${star} ${score(stats)}/5 · ${Number(stats.total)} đánh giá` : 'Chưa có đánh giá';
            link.hidden = false;
        }
    });
}

export function showSellerReviews(results, api, modal, notice) {
    mount(results,{
        seller:true,
        request: suffix => api('/seller/reviews' + suffix),
        onReply: (row, reload) => {
            const fields = reviewCard(row) + `<label>Phản hồi của cửa hàng
                <textarea name="reply" maxlength="2000" rows="4" required>${esc(row.sellerReply)}</textarea></label>`;
            modal('Chi tiết đánh giá',fields,row.sellerReply ? 'Lưu thay đổi' : 'Gửi phản hồi',async ({reply}) => {
                if (!reply.trim()) throw new Error('Hãy nhập phản hồi của cửa hàng.');
                await api('/seller/reviews/' + row.id + '/reply','PUT',{reply:reply.trim()});
                notice('Đã lưu phản hồi của cửa hàng.');
                reload();
            });
            enableGallery(document.getElementById('fields'));
        }
    });
}
