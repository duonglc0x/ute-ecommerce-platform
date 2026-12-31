import test from 'node:test';
import assert from 'node:assert/strict';
import {landingPage, consoleLinks, portalRequest} from '../../main/resources/static/js/portal.js';
import {slugPreview, shopSubmission, showShop} from '../../main/resources/static/js/shop-form.js';
import {actions, decision, productState, timeline} from '../../main/resources/static/js/manager-details.js';

test('role landing pages and links respect multiple grants', () => {
    assert.equal(landingPage(['CUSTOMER']), '/');
    assert.equal(landingPage(['CUSTOMER','SELLER']), '/manage');
    assert.equal(landingPage(['CUSTOMER','SELLER','MANAGER']), '/manager');
    assert.equal(landingPage(['MANAGER','ADMIN']), '/admin');
    const links = roles => consoleLinks(roles).map(link => link[2]);
    assert.deepEqual(links(['MANAGER']), ['/manager']);
    assert.ok(links(['ADMIN']).includes('/manager'));
    assert.ok(links(['SELLER']).includes('/manage#shopProfile'));
    assert.ok(!links(['CUSTOMER','SELLER']).includes('/manager'));
});

test('shop name preview handles Vietnamese Đ and combining marks', () => {
    assert.equal(slugPreview('  Điện Máy Dưỡng Store!!  '), 'dien-may-duong-store');
    assert.equal(slugPreview('Đèn -   đỏ'.normalize('NFD')), 'den-do');
    assert.equal(slugPreview('x'.repeat(300)).length,255);
});

test('resubmission updates the current application without creating another shop', () => {
    assert.deepEqual(shopSubmission(false,false,false),['customer/shop-applications','POST']);
    assert.deepEqual(shopSubmission(false,true,true),['customer/shop-applications/me','PUT']);
    assert.deepEqual(shopSubmission(false,true,false),['customer/shop-applications/me/resubmit','POST']);
    assert.deepEqual(shopSubmission(true,false,false),['seller/shop','PUT']);
});

test('shop controls only offer legal transitions and require reasons', () => {
    assert.deepEqual(actions('shops',{status:'PENDING'}),['approve','reject']);
    assert.deepEqual(actions('shops',{status:'REJECTED'}),[]);
    assert.deepEqual(actions('shops',{status:'SUSPENDED'}),['reactivate']);
    const active = {status:'ACTIVE',id:31};
    assert.throws(() => decision('shops',active,'approve'));
    assert.throws(() => decision('shops',active,'suspend','   '));
    assert.deepEqual(decision('shops',active,'suspend','  Vi phạm '),['manager/shops/31/suspend','POST',{reason:'Vi phạm'}]);
});

test('product moderation sends the current revision and never restores seller-paused items', () => {
    const item = {id:25, status:'ACTIVE',approvalStatus:'PENDING',updatedAt:'2026-12-31T15:00:00'};
    assert.deepEqual(decision('products',item,'approve'),['manager/products/25/approve','POST',{updatedAt:item.updatedAt}]);
    assert.throws(() => decision('products',item,'reject',' '));
    item.approvalStatus = 'APPROVED';
    assert.deepEqual(actions('products',item),['hide']);
    item.status = 'INACTIVE';
    assert.deepEqual(actions('products',item),[]);
    item.rejectionReason = 'Ảnh vi phạm';
    assert.equal(productState(item),'HIDDEN');
    assert.deepEqual(actions('products',item),['restore']);
});

test('reviews only change visibility, and activity text is escaped', () => {
    const review = {id:7,status:'VISIBLE',rating:1,comment:'Ý kiến'};
    assert.throws(() => decision('reviews',review,'hide'));
    assert.deepEqual(decision('reviews',review,'hide','Lặp nội dung'),
        ['manager/reviews/7/visibility','PATCH',{visible:false,reason:'Lặp nội dung'}]);
    assert.deepEqual(decision('reviews',{...review,status:'HIDDEN'},'restore'),
        ['manager/reviews/7/visibility','PATCH',{visible:true}]);
    const html = timeline([{entityId:7,action:'REVIEW_HIDDEN',actorName:'<script>',reason:'<img>',createdAt:'2026-12-31T14:00:00'}]);
    assert.doesNotMatch(html,/<script>|<img>/);
    assert.match(html,/&lt;img&gt;/);
});

test('portal requests preserve multipart boundaries, JSON and 204, and reject stale sessions', async t => {
    const original = globalThis.fetch;
    const priorSession = Object.getOwnPropertyDescriptor(globalThis,'sessionStorage');
    t.after(() => {
        globalThis.fetch = original;
        if (priorSession) Object.defineProperty(globalThis,'sessionStorage',priorSession);
        else delete globalThis.sessionStorage;
    });
    let token = 'first';
    Object.defineProperty(globalThis,'sessionStorage',{configurable:true,value:{getItem:() => token}});
    const sent = [];
    globalThis.fetch = async (url, request) => {
        sent.push({url,...request});
        return new Response(null,{status:204});
    };
    const body = new FormData();
    body.set('name','Cửa hàng Việt');
    await portalRequest('seller/shop','PUT',body);
    await portalRequest('manager/reviews/5/visibility','PATCH',{visible:true});
    assert.equal(sent[0].headers.Authorization,'Bearer first');
    assert.equal(sent[0].headers['Content-Type'],undefined);
    assert.equal(sent[0].url,'/api/seller/shop');
    assert.equal(sent[0].body,body);
    assert.equal(sent[1].headers['Content-Type'],'application/json');
    assert.equal(sent[1].body,'{"visible":true}');

    const panel = {isConnected:true};
    globalThis.fetch = async () => Response.json({status:'SUSPENDED',name:'A',rejectionReason:'Lý do riêng'});
    await showShop(panel,false);
    assert.match(panel.innerHTML,/Lý do riêng/);
    assert.doesNotMatch(panel.innerHTML,/<form/);
    globalThis.fetch = async () => Response.json({message:'Hồ sơ đã thay đổi'},{status:409});
    await assert.rejects(portalRequest('seller/shop'),/Hồ sơ đã thay đổi/);
    globalThis.fetch = async () => { token = 'other'; return Response.json({name:'A'}); };
    await assert.rejects(portalRequest('seller/shop'),/đã thay đổi/);
});
