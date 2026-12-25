export const byId = id => document.getElementById(id);
export const esc = value => String(value ?? '').replace(/[&<>"']/g, c => ({
    '&':'&amp;', '<':'&lt;', '>':'&gt;', '"':'&quot;', "'":'&#39;'
})[c]);
export const money = value => value == null ? '—' : value.toLocaleString('vi-VN') + ' ₫';
export const number = value => value === '' ? null : Number(value);
export const button = (action, name, kind = '') =>
    `<button type="button" data-action="${action}" class="${kind}">${esc(name)}</button>`;

import {icon} from './portal.js';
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
