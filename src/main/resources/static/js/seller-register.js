import {profile} from './basket.js';
import {showShop} from './shop-form.js';

const panel = document.getElementById('application');
panel.textContent = 'Đang kiểm tra hồ sơ…';
try {
    const user = await profile;
    if (!user) location.replace('/login?next=/seller/register');
    else if (user.roles.includes('CUSTOMER')) await showShop(panel, false);
    else if (user.roles.includes('SELLER')) location.replace('/manage#shopProfile');
    else panel.textContent = 'Vui lòng sử dụng tài khoản khách hàng để đăng ký bán hàng.';
} catch (error) {
    panel.textContent = error.message;
}
