import test from 'node:test';
import assert from 'node:assert/strict';
import {mergeMessages} from '../../main/resources/static/js/chat.js';
import {chatApi, observeChat, publishChat, disconnectChat, watchChatBadge} from '../../main/resources/static/js/chat-socket.js';

test('a reconnect page, a live echo and a previous page merge once in stable order', () => {
    const message = id => ({id, content:'Nội dung ' + id, createdAt:'2026-08-10T15:04:25.000123'});
    const initial = [message(2), message(3)];
    const live = mergeMessages(initial, [message(5)]);
    const restored = mergeMessages(live, [message(4), message(5)]);
    const history = mergeMessages(restored, [{...message(7), createdAt:'2026-08-10T15:04:25.000122'}, message(2)]);
    assert.deepEqual(history.map(m => m.id), [7,2,3,4,5]);
    assert.deepEqual(initial.map(m => m.id), [2,3]);
    const second = {...message(6), createdAt:'2026-08-10T15:04:25Z'};
    const later = {...message(7), createdAt:'2026-08-10T15:04:25.000001Z'};
    assert.deepEqual(mergeMessages([later],[second]).map(m => m.id), [6,7]);
});

test('header and inbox share one authenticated socket then resubscribe once per reconnect', async () => {
    const clients = [];
    const queues = new Map();
    const sent = [];
    let access = 'test-token';
    globalThis.location = {protocol:'https:', host:'unit.test'};
    globalThis.sessionStorage = {getItem:key => key === 'ute-access' ? access : null};
    globalThis.fetch = async () => Response.json({unreadCount:2});
    globalThis.StompJs = {Client:class {
        constructor(config) { this.config = config; clients.push(this); }
        activate() { this.active = true; }
        deactivate() { this.active = this.connected = false; }
        connect() { this.connected = true; this.config.onConnect(); }
        drop() { this.connected = false; queues.clear(); this.config.onWebSocketClose(); }
        publish(packet) { sent.push(packet); }
        subscribe(name, listener) {
            assert.ok(!queues.has(name), 'duplicate subscription on ' + name);
            queues.set(name, listener);
        }
    }};
    watchChatBadge('CUSTOMER');
    const received = [];
    const stop = observeChat((type, data) => received.push([type, data]));
    assert.equal(clients.length, 1);
    const client = clients[0];
    assert.equal(client.config.brokerURL, 'wss://unit.test/ws');
    assert.equal(client.config.connectHeaders.Authorization, 'Bearer test-token');
    client.connect();
    const names = ['/user/queue/messages', '/user/queue/chat-events', '/user/queue/chat-errors'];
    assert.deepEqual([...queues.keys()], names);
    client.drop();
    assert.throws(() => publishChat('send', {}));
    client.connect();
    assert.deepEqual([...queues.keys()], names);
    const data = {conversationId:7, content:'Xin chào', messageType:'TEXT'};
    publishChat('send', data);
    publishChat('read', {conversationId:7, messageId:42});
    assert.deepEqual(sent.map(item => item.destination), ['/app/chat.send', '/app/chat.read']);
    assert.deepEqual(JSON.parse(sent[0].body), data);
    queues.get(names[0])({body:JSON.stringify({...data,id:42})});
    assert.deepEqual(received.at(-1), ['message', {...data,id:42}]);
    assert.deepEqual(received.filter(([type]) => type === 'connection').map(([,state]) => state),
        ['connecting','connected','reconnecting','connected']);
    access = null;
    assert.throws(() => publishChat('send', data));
    stop();
    disconnectChat();
    assert.equal(client.active, false);
    assert.equal(sent.length, 2);
});

test('an expired session deactivates the socket and blocks further sends', async () => {
    let client;
    globalThis.location = {protocol:'http:', host:'localhost'};
    globalThis.sessionStorage = {getItem:() => 'expired'};
    globalThis.fetch = async () => new Response(null, {status:401});
    globalThis.StompJs = {Client:class {
        constructor() { client = this; }
        activate() { this.active = true; }
        deactivate() { this.active = false; }
    }};
    const events = [];
    const stop = observeChat((type, data) => events.push([type, data]));
    await assert.rejects(chatApi('chat/conversations'), /hết hạn/);
    assert.equal(client.active, false);
    assert.deepEqual(events.at(-1), ['connection','expired']);
    assert.throws(() => publishChat('read', {conversationId:1, messageId:1}));
    stop();
});
