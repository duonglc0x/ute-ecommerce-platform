import test from 'node:test';
import assert from 'node:assert/strict';
import {personDetail} from '../../main/resources/static/js/admin-users.js';

const detail = {
    person:{id:4, name:'<An>', roles:['CUSTOMER','SELLER'], status:'ACTIVE', verified:true,
        email:'an@example.test', avatarUrl:'javascript:alert(1)', createdAt:'2026-12-31T18:00:00Z'},
    orders:1, parcels:{completed:1, cancelled:0, completedAmount:450000},
    shop:{id:11, name:'<Shop>', status:'SUSPENDED', products:3, orders:1, sellerRevenue:405000},
    recent:[{id:7, code:'A', parcel:'A-1', status:'COMPLETED', total:450000}],
    history:[{action:'USER_UNBANNED', actorName:'<Bình>', reason:'<img>', createdAt:'2027-01-02T00:00:00'}]
};
const context = {me:{id:1}, pill:value => value};

test('admin detail uses Vietnam dates, links to shop and order, escapes user and audit text', () => {
    const html = personDetail(detail,context);
    assert.match(html,/01\/01\/2027/);
    assert.match(html,/href="\/manager\/shops\?q=11"/);
    assert.match(html,/href="\/admin\/orders\/7"/);
    assert.match(html,/405\.000 ₫/);
    assert.match(html,/&lt;img&gt;/);
    assert.doesNotMatch(html,/<An>|<Shop>|<Bình>|<img|javascript:/);
});

test('admin actions never target self or add MANAGER to a banned account', () => {
    const render = props => personDetail({...detail, person:{...detail.person,...props}},context);
    assert.doesNotMatch(render({id:1}),/data-decision=/);
    assert.match(render({}),/data-decision="grant-manager"/);
    assert.doesNotMatch(render({status:'BANNED'}),/data-decision="grant-manager"/);
    assert.match(render({status:'BANNED'}),/data-decision="unban"/);
    assert.match(render({roles:['MANAGER']}),/data-decision="revoke-manager"/);
});
