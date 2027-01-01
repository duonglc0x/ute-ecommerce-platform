import test from 'node:test';
import assert from 'node:assert/strict';
import {compare, dates, renderDashboard} from '../../main/resources/static/js/dashboard.js';

test('VN calendar ranges include the final day, leap day and year boundary',()=>{
    assert.deepEqual(dates('7','2027-01-02'),['2026-12-27','2027-01-02']);
    assert.deepEqual(dates('month','2024-02-29'),['2024-02-01','2024-02-29']);
    assert.deepEqual(dates('year','2027-12-31'),['2027-01-01','2027-12-31']);
    assert.equal(compare(0,0),'Không đổi');
    assert.equal(compare(12,0),'Kỳ trước bằng 0');
    assert.equal(compare(150,100),'↑ 50%');
});
test('dashboards render empty data and escape ranked rows without invalid chart coordinates',()=>{
    const body={from:'2027-01-01',to:'2027-01-01',series:[{date:'2027-01-01',sales:0,orders:0,registrations:0}],
        current:{users:0},period:{sales:0},previous:{sales:0},statuses:{},tables:{},topShops:[],topProducts:[]};
    const empty=renderDashboard(body,'admin');
    assert.match(empty,/Chưa có dữ liệu/);
    assert.doesNotMatch(empty,/NaN|Infinity|undefined/);
    body.topProducts.push({name:'<img src=x>',units:1,total:123});
    body.statuses.COMPLETED=1;
    body.series[0].orders=1;
    const full=renderDashboard(body,'admin');
    assert.match(full,/&lt;img/);
    assert.match(full,/db-ring/);
    assert.match(full,/db-plot/);
    assert.doesNotMatch(full,/<img|NaN|Infinity|undefined/);
});
