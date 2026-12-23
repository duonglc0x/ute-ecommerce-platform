export const byId = id => document.getElementById(id);
export const esc = value => String(value ?? '').replace(/[&<>"']/g, c => ({
    '&':'&amp;', '<':'&lt;', '>':'&gt;', '"':'&quot;', "'":'&#39;'
})[c]);
export const money = value => value == null ? '—' : value.toLocaleString('vi-VN') + ' ₫';
export const number = value => value === '' ? null : Number(value);
export const button = (action, name, kind = '') =>
    `<button type="button" data-action="${action}" class="${kind}">${esc(name)}</button>`;

const paths = {
    products: 'M3 7l9-5 9 5v10l-9 5-9-5z M3 7l9 5 9-5 M12 12v10 M7.5 4.5l9 5',
    inventory: 'M2 21V8l10-5 10 5v13H2Z M6 21V11h12v10 M6 15h12 M6 18h12',
    categories: 'M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z',
    brands: 'M3 3h9l10 10-9 9L3 12z M8 7a1 1 0 1 0 .01 0',
    attributes: 'M3 6h12m4 0h2M3 12h2m4 0h12M3 18h10m4 0h4 M15 4h4v4h-4zM5 10h4v4H5zM13 16h4v4h-4z',
    review: 'M9 4H5v17h14V4h-4 M9 2h6v4H9z M8 13l3 3 5-6',
    add: 'M5 12h14 M12 5v14'
};
export const icon = key => `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="${paths[key]}"/></svg>`;
export const image = (url, kind='thumb') => /^https:\/\//i.test(url)
    ? `<img class="${kind}" src="${esc(url)}" alt="" referrerpolicy="no-referrer">`
    : `<span class="thumb">${icon('products')}</span>`;

export function field(name, title, value = '', attrs = '') {
    return `<label>${esc(title)}<input name="${name}" value="${esc(value)}" ${attrs}></label>`;
}

export function area(name, title, value, max, rows = 3) {
    return `<label>${esc(title)}<textarea name="${name}" maxlength="${max}" rows="${rows}">${esc(value)}</textarea></label>`;
}

export function choices(options, selected) {
    return options.map(([id, text]) => `<option value="${esc(id)}" ${String(id) === String(selected) ? 'selected' : ''}>${esc(text)}</option>`).join('');
}

export function select(name, title, options, selected, required = false) {
    return `<label>${esc(title)}<select name="${name}" ${required ? 'required' : ''}>${choices(options, selected)}</select></label>`;
}

export function titleFields(item, label) {
    return `<div class="grid">${field('name', label, item.name, 'required maxlength="255"')}
        ${field('slug','Đường dẫn',item.slug, 'required maxlength="255" pattern="[a-z0-9]+(-[a-z0-9]+)*" title="Dùng chữ thường không dấu, số và gạch ngang"')}</div>`;
}

export function autoSlug() {
    const { name, slug } = byId('edit-form').elements;
    let touched = !!slug.value;
    slug.oninput = () => { touched = !!slug.value; };
    name.oninput = () => {
        if (!touched) slug.value = name.value.toLowerCase().normalize('NFD')
            .replace(/\p{M}/gu,'').replaceAll('đ','d').replace(/[^a-z0-9]+/g,'-').replace(/^-|-$/g,'');
    };
}

export function modal(title, html, action, onSave, wide = false) {
    const dialog = byId('editor');
    const form = byId('edit-form');
    const submit = byId('save');
    const error = byId('form-error');
    byId('fields').onclick = null;
    byId('editor-title').textContent = title;
    byId('fields').innerHTML = html;
    error.textContent = '';
    submit.hidden = !action;
    submit.textContent = action || '';
    byId('cancel').textContent = action ? 'Hủy' : 'Đóng';
    dialog.classList.toggle('wide', wide);
    form.onsubmit = async event => {
        event.preventDefault();
        if (!onSave || submit.disabled) return;
        submit.disabled = true;
        error.textContent = '';
        try {
            await onSave(Object.fromEntries(new FormData(form)));
            dialog.close();
        } catch (failure) {
            error.textContent = failure.message;
        } finally {
            submit.disabled = false;
        }
    };
    dialog.oncancel = event => { if (submit.disabled) event.preventDefault(); };
    dialog.querySelectorAll('.close').forEach(b => b.onclick = () => { if (!submit.disabled) dialog.close(); });
    if (!dialog.open) dialog.showModal();
    dialog.scrollTop = 0;
    (form.querySelector('#fields input, #fields select, #fields textarea') || byId('cancel')).focus({preventScroll:true});
}
