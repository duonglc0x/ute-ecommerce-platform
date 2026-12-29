import {request} from './basket.js';

export async function openPayment({el,node,money,empty}) {
    const code = new URLSearchParams(location.search).get('paymentCode');
    if (!code || !/^[a-zA-Z0-9_-]{1,100}$/.test(code)) {
        return empty('Mã thanh toán không hợp lệ','/account/orders','Đơn hàng của tôi');
    }
    const path = 'customer/payments/' + encodeURIComponent(code);
    const check = el('check-payment');
    let timer;
    let poll;
    let busy = false;
    let stopped = false;
    let deadline;

    function stop() {
        clearInterval(timer);
        clearTimeout(poll);
        stopped = true;
        check.hidden = el('bank').hidden = el('qr').hidden = el('countdown').hidden = true;
        el('qr-error').textContent = el('error').textContent = '';
    }

    function field(label, text, value = text) {
        const line = node('div');
        const copy = node('button','Sao chép');
        copy.setAttribute('aria-label','Sao chép ' + label.toLowerCase());
        copy.onclick = async () => {
            try {
                await navigator.clipboard.writeText(String(value));
                el('copied').textContent = 'Đã sao chép ' + label.toLowerCase() + '.';
            } catch {
                el('copied').textContent = 'Hãy chọn nội dung để sao chép thủ công.';
            }
        };
        const info = node('dd');
        info.append(node('strong',text),copy);
        line.append(node('dt',label),info);
        el('bank-fields').append(line);
    }

    function showBank(payment) {
        el('bank').hidden = el('countdown').hidden = false;
        el('qr').onerror = () => {
            el('qr').hidden = true;
            el('qr-error').textContent = 'Mã QR chưa tải được. Bạn có thể dùng thông tin chuyển khoản.';
        };
        el('qr').hidden = false;
        el('qr').src = payment.qrUrl;
        field('Ngân hàng',payment.bankName);
        field('Chủ tài khoản',payment.accountName);
        field('Số tài khoản',payment.accountNo);
        field('Số tiền',money(payment.amount),payment.amount);
        field('Nội dung',payment.description);
    }

    function tick() {
        const remaining = Math.ceil((deadline - Date.now()) / 1000);
        if (remaining > 0) {
            el('clock').textContent = [Math.floor(remaining / 60),remaining % 60]
                .map(n => String(n).padStart(2,'0')).join(':');
        } else {
            clearInterval(timer);
            clearTimeout(poll);
            el('bank').hidden = el('qr').hidden = el('countdown').hidden = true;
            el('transfer-state').textContent = 'Hết thời gian chuyển khoản. Đang kiểm tra kết quả…';
            if (!busy) verify();
        }
    }

    async function verify(initial = false) {
        if (busy || stopped) return;
        check.disabled = busy = true;
        clearTimeout(poll);
        try {
            const payment = await request(path + (initial ? '/qr' : '/status'));
            if (stopped) return;
            el('status').textContent = el('error').textContent = '';
            el('transfer-order').textContent = 'Đơn hàng · ' + payment.orderCode;
            el('to-order').href = '/account/orders/' + payment.orderId;
            el('layout').hidden = false;
            if (payment.status === 'SUCCESS') {
                stop();
                el('transfer-state').textContent = 'Đã thanh toán. Đang chuyển đến đơn hàng…';
                return location.replace('/order-success?orderId=' + payment.orderId);
            }
            deadline = Date.parse(payment.expiresAt + 'Z');
            if (!payment.canPay || !Number.isFinite(deadline) || deadline <= Date.now()) {
                stop();
                el('transfer-state').textContent = 'Phiên đã kết thúc. Vui lòng không chuyển tiền. Nếu đã chuyển, hãy liên hệ hỗ trợ kèm mã đơn hàng.';
                return;
            }
            if (initial) {
                showBank(payment);
                tick();
                timer = setInterval(tick,1000);
            }
            el('transfer-state').textContent = 'Chờ thanh toán · Tự động kiểm tra mỗi 4 giây';
        } catch (error) {
            if (initial || [401,403,404].includes(error.status)) {
                stop();
                return empty(error.message,'/account/orders','Đơn hàng của tôi');
            }
            el('error').textContent = error.message;
        } finally {
            check.disabled = busy = false;
            if (!stopped && deadline > Date.now()) poll = setTimeout(verify,4000);
        }
    }

    window.addEventListener('pagehide',stop,{once:true});
    window.addEventListener('pageshow',event => { if (event.persisted) location.reload(); });
    check.onclick = () => verify();
    el('status').textContent = 'Đang tải phiên thanh toán…';
    await verify(true);
}
