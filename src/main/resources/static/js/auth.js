import {landingPage} from './portal.js';

const get = id => document.getElementById(id);
const mode = location.pathname.slice(1);
const screens = {
    login: ['Nâng tầm trải nghiệm mua sắm.', 'Khám phá phong cách của bạn.', 'Đăng nhập', 'Đăng nhập vào tài khoản của bạn', 'Đăng nhập'],
    register: ['Bắt đầu hành trình mua sắm tinh tế.', 'Tạo tài khoản để trải nghiệm mua sắm dễ dàng.', 'Tạo tài khoản mới', 'Điền thông tin để đăng ký tài khoản UTECommerce', 'Đăng ký'],
    'forgot-password': ['Khôi phục quyền truy cập nhanh chóng.', 'Chúng tôi sẽ gửi hướng dẫn đặt lại mật khẩu qua email của bạn.', 'Quên mật khẩu?', 'Nhập địa chỉ email đã đăng ký để nhận mã đặt lại mật khẩu.', 'Gửi yêu cầu đặt lại'],
    'reset-password': ['Bảo vệ tài khoản của bạn.', 'Thiết lập mật khẩu mới an toàn và dễ nhớ.', 'Đặt lại mật khẩu', 'Nhập mã OTP từ email và chọn mật khẩu mới.', 'Cập nhật mật khẩu'],
    verify: ['Chỉ một bước nữa để hoàn tất.', 'Xác thực email giúp bảo vệ tài khoản và đơn hàng của bạn.', 'Xác thực tài khoản', 'Nhập mã OTP đã gửi đến email của bạn. Mã có hiệu lực trong 10 phút.', 'Xác nhận']
};
const form = get('auth-form');
const feedback = get('feedback');
const resend = get('resend');
const password = get('password');
const confirm = get('confirm-password');
const query = new URLSearchParams(location.search);
const next = query.get('next');
const destination = next && /^\/(?![\/\\])/.test(next) && new URL(next, location.origin).origin === location.origin ? next : '/';

function url(path) {
    return destination === '/' ? path : path + '?next=' + encodeURIComponent(destination);
}

for (const el of document.querySelectorAll('[data-mode]')) {
    el.hidden = !el.dataset.mode.split(' ').includes(mode);
    el.querySelectorAll('input,button').forEach(input => input.disabled = el.hidden);
}
document.querySelectorAll('#auth-form a').forEach(a => a.href = url(a.pathname));
['headline','caption','title','hint','submit'].forEach((id, i) => get(id).textContent = screens[mode][i]);
document.title = get('title').textContent + ' | UTECommerce';
form.hidden = false;
const email = form.elements.email;
email.value = sessionStorage.getItem('ute-pending-email') || '';
if (mode === 'login') {
    const notice = sessionStorage.getItem('ute-auth-notice');
    if (notice) {
        feedback.textContent = notice;
        feedback.className = 'ac-ok';
        sessionStorage.removeItem('ute-auth-notice');
    }
}
if (mode !== 'login') {
    password.autocomplete = 'new-password';
    password.minLength = 10;
    password.placeholder = 'Tối thiểu 10 ký tự';
    if (mode === 'reset-password') get('password-label').textContent = 'Mật khẩu mới';
}
for (const btn of form.querySelectorAll('button[data-toggle]')) {
    btn.onclick = () => {
        const input = get(btn.dataset.toggle);
        input.type = input.type === 'password' ? 'text' : 'password';
        btn.textContent = input.type === 'password' ? 'Hiện' : 'Ẩn';
        btn.setAttribute('aria-pressed', String(input.type !== 'password'));
    };
}

async function post(endpoint, body) {
    const response = await fetch('/api/auth/' + endpoint, {
        method:'POST', headers:{'Content-Type':'application/json'}, body:JSON.stringify(body)
    });
    if (!response.ok) {
        const failure = {
            400: body.otp ? 'Mã OTP không đúng hoặc đã hết hạn.' : 'Vui lòng kiểm tra thông tin đã nhập.',
            401: 'Email hoặc mật khẩu không đúng. Hãy kiểm tra trạng thái xác thực của tài khoản.',
            403: 'Tài khoản không có quyền truy cập.',
            409: 'Email đã được đăng ký. Hãy đăng nhập hoặc xác thực tài khoản.'
        };
        throw new Error(failure[response.status] || 'Không thể hoàn tất yêu cầu. Vui lòng thử lại sau.');
    }
    return response;
}

function waitToResend() {
    const key = 'ute-resend-' + mode;
    const seconds = Math.ceil((Number(sessionStorage.getItem(key)) - Date.now()) / 1000);
    resend.disabled = seconds > 0;
    resend.textContent = seconds > 0 ? 'Gửi lại mã (' + seconds + 's)' : 'Gửi lại mã';
    if (seconds > 0) setTimeout(waitToResend,1000);
}

function cooldown(step) {
    sessionStorage.setItem('ute-resend-' + step, String(Date.now()+60000));
}

if (mode === 'verify' || mode === 'reset-password') {
    waitToResend();
    resend.onclick = async () => {
        if (!email.reportValidity()) return;
        resend.disabled = true;
        try {
            await post(mode === 'verify' ? 'resend' : 'forgot-password', {email:email.value.trim()});
            cooldown(mode);
            waitToResend();
            feedback.className = 'ac-ok';
            feedback.textContent = 'Nếu email hợp lệ, bạn sẽ nhận được mã OTP. Hãy kiểm tra cả thư rác.';
        } catch (error) {
            resend.disabled = false;
            feedback.className = '';
            feedback.textContent = error.message;
        }
    };
}
form.onsubmit = async event => {
    event.preventDefault();
    if (get('submit').disabled) return;
    get('submit').disabled = true;
    feedback.textContent = '';
    feedback.className = '';
    try {
        if (!confirm.disabled && confirm.value !== password.value) throw new Error('Hai mật khẩu không khớp.');
        if (!password.disabled && new TextEncoder().encode(password.value).length > 72) {
            throw new Error('Mật khẩu vượt quá giới hạn 72 byte. Hãy giảm số ký tự.');
        }
        const body = Object.fromEntries(new FormData(form));
        body.email = body.email.trim();
        if (mode === 'reset-password') {
            body.newPassword = body.password;
            delete body.password;
        }
        const response = await post(mode,body);
        if (mode === 'login') {
            const {accessToken,expiresIn} = await response.json();
            const profile = await fetch('/api/account',{headers:{Authorization:'Bearer ' + accessToken}});
            if (!profile.ok) throw new Error('Không tải được tài khoản. Vui lòng đăng nhập lại.');
            const {id,roles} = await profile.json();
            sessionStorage.setItem('ute-access',accessToken);
            sessionStorage.setItem('ute-user-id',String(id));
            sessionStorage.setItem('ute-merge',String(id));
            sessionStorage.setItem('ute-shop:' + id + ':expires',String(Date.now() + expiresIn * 1000));
            sessionStorage.removeItem('ute-pending-email');
            location.replace(next ? destination : landingPage(roles));
            return;
        }
        sessionStorage.setItem('ute-pending-email',body.email);
        if (mode === 'register' || mode === 'forgot-password') {
            const step = mode === 'register' ? 'verify' : 'reset-password';
            cooldown(step);
            location.assign(url('/' + step));
            return;
        }
        sessionStorage.setItem('ute-auth-notice',mode === 'verify' ? 'Xác thực thành công. Bạn có thể đăng nhập.' : 'Đã đặt lại mật khẩu. Hãy đăng nhập bằng mật khẩu mới.');
        location.replace(url('/login'));
    } catch (error) {
        get('submit').disabled = false;
        feedback.textContent = error instanceof TypeError ? 'Không thể kết nối đến máy chủ.' : error.message;
    }
};
