import test from 'node:test';
import assert from 'node:assert/strict';

let version = 0;
function storage(entries = {}) {
    const data = {...entries};
    return Object.defineProperties(data, {
        getItem:{value:key => data[key] ?? null},
        setItem:{value:(key, value) => { data[key] = String(value); }},
        removeItem:{value:key => { delete data[key]; }}
    });
}

// Import once per simulated navigation, preserving only the two browser stores.
async function page(local, session, api) {
    const window = new EventTarget();
    const location = {pathname:'/cart', search:'', replace(url) { this.redirect = url; }};
    const fetch = async (path, options) => {
        const body = options.body && JSON.parse(options.body);
        const result = api(path,options.method,body);
        return result instanceof Response ? result : Response.json(result);
    };
    const globals = {window, location, fetch, localStorage:local, sessionStorage:session};
    for (const [key,value] of Object.entries(globals)) {
        Object.defineProperty(globalThis, key, {value, configurable:true});
    }
    return import('../../main/resources/static/js/basket.js?page=' + (++version));
}

const guest = 'ute-shop:guest:cart';
const first = {id:1, variantId:11, quantity:2};
const second = {id:2, variantId:22, quantity:3};
const signIn = id => storage({'ute-access':'test', 'ute-user-id':String(id), 'ute-merge':String(id)});
const ready = basket => Promise.all([basket.cartReady,basket.wishlistReady]);
const account = id => ({id,roles:['CUSTOMER']});
const cart = {shops:[{shopId:1,items:[{productId:1,variantId:11,quantity:2,available:true,attributes:[]}]}]};

test('guest uses local storage without authenticated requests and checks accumulated stock', async () => {
    const local = storage();
    const calls = [];
    const basket = await page(local,storage(),path => calls.push(path));
    const sku = {id:11,availableQuantity:2,status:'ACTIVE'};
    const product = {id:1,variants:[sku]};
    await basket.addToCart(product,sku,2);
    await assert.rejects(basket.addToCart(product,sku));
    assert.equal(basket.cartCount(),2);
    await basket.editCart(first,1);
    assert.equal(basket.cartCount(),1);
    await basket.editCart(first);
    await basket.toggleFavorite(product);
    assert.equal(basket.isFavorite(1),true);
    assert.equal(basket.cartCount(),0);
    assert.deepEqual(calls,[]);
});

test('partial merge retains rejected rows and reads legacy keys only for the verified account', async () => {
    const local = storage({[guest]:JSON.stringify([first,second]),
        'ute-shop:1:favorites':'[{"id":1}]','ute-shop:2:favorites':'[{"id":2}]'});
    const session = signIn(1);
    session.setItem('ute-user-id','2');
    const merges = [];
    const api = (path, method, body) => {
        if (path === '/api/account') return account(1);
        if (method === 'POST') {
            merges.push(body);
            return {rejected:body.items ? [{id:22,reason:'Hết hàng'}] : []};
        }
        return path.endsWith('/ids') ? [1] : cart;
    };
    const basket = await page(local,session,api);
    await ready(basket);
    assert.equal(basket.cartCount(),2);
    assert.deepEqual(JSON.parse(local.getItem(guest)),[second]);
    assert.equal(local.getItem('ute-shop:1:favorites'),null);
    assert.ok(local.getItem('ute-shop:2:favorites'));
    assert.deepEqual(merges.find(body => body.productIds).productIds,[1]);
    await ready(await page(local,session,api));
    assert.equal(merges.length,2);
});

test('failed merge is retained, never used as account data and cannot transfer on a different login', async () => {
    const local = storage({[guest]:JSON.stringify([first])});
    let attempts = 0;
    const api = id => (path,method) => {
        if (path === '/api/account') return account(id);
        if (method === 'POST') {
            attempts++;
            if (attempts === 1) return new Response(null,{status:503});
            return {rejected:[]};
        }
        return path.endsWith('/ids') ? [] : {shops:[]};
    };
    const basket = await page(local,signIn(1),api(1));
    await ready(basket);
    assert.equal(basket.cartCount(),0);
    assert.ok(local.getItem(guest));
    await ready(await page(local,signIn(2),api(2)));
    assert.equal(attempts,1);
    await ready(await page(local,signIn(1),api(1)));
    assert.equal(attempts,2);
    assert.equal(local.getItem(guest),null);
});

test('failed heart mutation preserves state and 401 clears account cache without creating a guest cart', async () => {
    const session = signIn(1);
    session.setItem('ute-shop:1:checkout','[12]');
    const local = storage();
    const basket = await page(local,session,(path,method) => {
        if (path === '/api/account') return account(1);
        if (method === 'DELETE') return new Response(null,{status:path.includes('wishlist') ? 503 : 401});
        return path.endsWith('/ids') ? [1] : cart;
    });
    await ready(basket);
    await assert.rejects(basket.toggleFavorite({id:1}));
    assert.equal(basket.isFavorite(1),true);
    await assert.rejects(basket.editCart(null));
    assert.equal(session.getItem('ute-access'),null);
    assert.equal(session.getItem('ute-shop:1:checkout'),null);
    assert.equal(basket.cartCount(),0);
    assert.equal(basket.isFavorite(1),false);
    assert.equal(local.getItem(guest),null);
    assert.match(location.redirect,/^\/login/);
});

test('sign-out clears the current checkout draft and preserves the guest basket', async () => {
    const session = signIn(7);
    const local = storage({[guest]:'[]'});
    const basket = await page(local,session,path => path === '/api/account' ? account(7) : path.endsWith('/ids') ? [] : cart);
    await ready(basket);
    session.setItem('ute-shop:7:pending-order','private note');
    session.setItem('ute-shop:7:checkout','selection');
    basket.clearSession();
    for (const key of ['ute-access','ute-user-id','ute-merge','ute-shop:7:pending-order','ute-shop:7:checkout']) {
        assert.equal(session.getItem(key),null);
    }
    assert.equal(local.getItem(guest),'[]');
});
