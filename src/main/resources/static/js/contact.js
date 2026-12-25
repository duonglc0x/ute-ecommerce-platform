import './site.js';

const form = document.getElementById('support-form');
form.onsubmit = async event => {
    event.preventDefault();
    const data = Object.fromEntries(new FormData(form));
    const status = document.getElementById('mail-status');
    const body = [data.topic, data.fullName, data.email, data.phone, '', data.message].join('\n');
    if (form.dataset.address) {
        location.href = 'mailto:' + encodeURIComponent(form.dataset.address) + '?subject=' +
            encodeURIComponent(data.topic) + '&body=' + encodeURIComponent(body);
        status.textContent = 'Hãy kiểm tra và gửi thư trong ứng dụng email của bạn.';
        return;
    }
    try {
        await navigator.clipboard.writeText(body);
        status.textContent = 'Đã sao chép nội dung. Yêu cầu chưa được gửi.';
    } catch { status.textContent = 'Không thể sao chép tự động. Hãy sao chép nội dung thủ công.'; }
};
