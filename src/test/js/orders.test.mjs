import test from 'node:test';
import assert from 'node:assert/strict';
import {consoleLinks} from '../../main/resources/static/js/portal.js';
import {actions, operation} from '../../main/resources/static/js/manage-order-detail.js';
import {orderTable} from '../../main/resources/static/js/manage-orders.js';
import {buyerActions, buyerCommand, orderTools, parcelTools} from '../../main/resources/static/js/customer-orders.js';
import {historyTimeline, tracking, requestSummary, refund} from '../../main/resources/static/js/order-display.js';

const parcel = {id:42, orderId:7, shopId:81, status:'SHIPPING', totalAmount:275000, paymentMethod:'COD',
    paymentStatus:'PENDING', shipment:{id:63,status:'IN_TRANSIT',trackingNumber:'UTEX123'}, canTrackShipment:true, canUpdateShipment:true};

test('a dual-role user retains independent seller and admin order links', () => {
    const links = roles => consoleLinks(roles).map(entry => entry[2]);
    assert.ok(links(['SELLER','ADMIN']).includes('/manage#orders'));
    assert.ok(links(['SELLER','ADMIN']).includes('/admin/orders'));
    assert.ok(links(['SELLER']).includes('/manage#cancellations'));
    assert.ok(!links(['ADMIN']).includes('/manage#orders'));
});

test('seller follows server eligibility and sends only provider and note during handover', () => {
    const p = {...parcel, status:'PROCESSING', shipment:null, canShip:true};
    assert.deepEqual(actions('seller',{...p,hasPendingCancellation:true}),[]);
    assert.deepEqual(actions('seller',{...p,canShip:false}),[]);
    assert.throws(() => operation('seller','ship',p,null,{providerId:'',note:''}));
    assert.deepEqual(operation('seller','ship',p,null,{providerId:'9',note:'  Dễ vỡ  ',shippingFee:123}),
        ['seller/orders/42/ship','POST',{providerId:9,note:'Dễ vỡ'}]);
    assert.throws(() => operation('seller','deliver',p));
    assert.doesNotMatch(orderTable('seller','orders',[parcel]),/data-operation="(cod|deliver|fail)"/);
});

test('shipment actions use shipment ID, require a tracking update or failure reason, and allow retry', () => {
    const fields = {location:'  Quận 1 ',description:' '};
    assert.deepEqual(actions('manager',parcel),['out-for-delivery','tracking','fail']);
    assert.deepEqual(actions('manager',{...parcel,canUpdateShipment:false}),[]);
    assert.throws(() => operation('manager','deliver',parcel,null,fields));
    assert.throws(() => operation('manager','fail',parcel,null,fields));
    assert.throws(() => operation('manager','tracking',parcel,null,{...fields,location:' '}));
    assert.deepEqual(operation('manager','tracking',parcel,null,fields),
        ['manager/shipments/63/tracking','POST',{location:'Quận 1',description:''}]);
    assert.deepEqual(actions('manager',{...parcel,shipment:{status:'FAILED'}}),['retry']);
    const final = {...parcel,shipment:{id:63,status:'OUT_FOR_DELIVERY'}};
    assert.deepEqual(operation('manager','deliver',final,null,fields),
        ['manager/shipments/63/deliver','POST',{location:'Quận 1',description:''}]);
});

test('delivery does not imply COD collection or permission to confirm receipt', () => {
    const p = {...parcel,status:'DELIVERED',canCollectCod:true};
    assert.deepEqual(actions('manager',p),['cod']);
    assert.deepEqual(operation('manager','cod',p,null,{amount:1}),
        ['manager/orders/7/parcels/42/cod','POST',{amount:275000}]);
    assert.deepEqual(buyerActions({},p),['tracking']);
    assert.deepEqual(actions('manager',{...p,canCollectCod:false}),[]);
    assert.deepEqual(buyerCommand({},{...p,canConfirmReceipt:true},'confirm-receipt'),
        ['/customer/shop-orders/42/confirm-receipt','POST']);
    assert.deepEqual(buyerCommand({},p,'tracking'),['/customer/shop-orders/42/tracking']);
});

test('a pending QR order is cancelled as a whole, while COD uses the parcel ID', () => {
    const order = {id:7,paymentMethod:'VIETQR',paymentStatus:'PENDING',canCancelOrder:true};
    const fields = {reason:'Đặt nhầm sản phẩm',note:' '};
    const p = {...parcel,canCancel:true};
    assert.doesNotMatch(parcelTools(order,p),/data-buyer="cancel"/);
    assert.match(orderTools(order),/data-buyer="cancel-order"/);
    assert.throws(() => buyerCommand(order,p,'cancel',fields));
    assert.deepEqual(buyerCommand(order,null,'cancel-order',fields),
        ['/customer/orders/7/cancel','POST',{reason:fields.reason}]);
    assert.deepEqual(buyerCommand({},p,'cancel',fields),
        ['/customer/shop-orders/42/cancel','POST',{reason:fields.reason}]);
    assert.throws(() => buyerCommand({},p,'cancel',{...fields,reason:'Lý do khác'}));
    assert.throws(() => buyerCommand({},p,'cancel',{...fields,note:'a'.repeat(500)}));
});

test('cancellation decisions use request ID and cannot silently reject or replay', () => {
    const request = {id:85,status:'PENDING',canDecide:true};
    assert.throws(() => operation('manager','approve',parcel,{...request,canDecide:false},{responseNote:'Đồng ý'}));
    assert.throws(() => operation('manager','reject',parcel,request,{responseNote:'  '}));
    assert.deepEqual(operation('seller','approve',parcel,request,{responseNote:'  Đồng ý '}),
        ['seller/cancellations/85/approve','POST',{responseNote:'Đồng ý'}]);
    assert.throws(() => operation('seller','approve',parcel,{...request,status:'APPROVED'},{responseNote:''}));
    assert.deepEqual(buyerActions({},{...parcel,canRequestCancellation:true,hasPendingCancellation:true}),['tracking']);
});

test('timeline shows only actual events and escapes customer, shipping and seller input', () => {
    const unsafe = '<img src=x onerror=run()>';
    const html = historyTimeline([{newStatus:'PENDING',note:unsafe},{newStatus:'CANCELLED',note:unsafe}]);
    assert.match(html,/Đã đặt hàng/);
    assert.match(html,/Đã hủy/);
    assert.doesNotMatch(html,/Đã giao|Hoàn thành|<img/);
    const shipment = tracking({carrier:unsafe,events:[{status:'FAILED',description:unsafe,location:unsafe}]});
    assert.match(shipment,/Giao thất bại/);
    assert.doesNotMatch(shipment + requestSummary({reason:unsafe,responseNote:unsafe})
        + orderTable('manager','shipments',[{...parcel,address:unsafe}]),/<img/);
    assert.match(refund({refundStatus:'PENDING',refundAmount:42000}),/Chờ hoàn tiền/);
});
