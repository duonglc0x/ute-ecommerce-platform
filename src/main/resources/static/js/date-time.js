const calendar = new Intl.DateTimeFormat('vi-VN', {
    timeZone:'Asia/Ho_Chi_Minh', day:'2-digit', month:'2-digit', year:'numeric'
});
const clock = new Intl.DateTimeFormat('vi-VN', {
    timeZone:'Asia/Ho_Chi_Minh', hour:'2-digit', minute:'2-digit', hourCycle:'h23'
});

// MVC LocalDateTime fields are local. UTC payment and voucher fields carry an explicit Z at the call site.
function instant(value) {
    if (!value) return null;
    const input = /^\d{4}-\d\d-\d\dT[\d:.]+$/.test(value) ? value + '+07:00' : value;
    const result = new Date(input);
    return Number.isFinite(result.getTime()) ? result : null;
}

export function formatDate(value) {
    const date = instant(value);
    return date ? calendar.format(date) : '—';
}

export function formatTime(value) {
    const date = instant(value);
    return date ? calendar.format(date) + ' ' + clock.format(date) : '—';
}
