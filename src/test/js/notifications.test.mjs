import test from 'node:test';
import assert from 'node:assert/strict';
import {validNoticeTarget, noticeTime} from '../../main/resources/static/js/notifications.js';
import {observeChat, observeNotices, disconnectChat} from '../../main/resources/static/js/chat-socket.js';

test('notification links are internal and restricted to supported pages', () => {
    for (const path of ['/account/orders/5','/admin/orders/7','/manage#orders','/manager/shipments','/admin/audit-logs']) {
        assert.ok(validNoticeTarget(path));
    }
    for (const path of [null,'https://example.org','//example.org','/\\example.org','/%2fexample.org',
        '/account/orders/../password','/admin/orders?next=https://example.org','javascript:alert(1)']) {
        assert.equal(validNoticeTarget(path),false);
    }
    assert.equal(noticeTime('2027-01-02T14:36:12.123456'),'02/01/2027 14:36');
});

test('staff use only their notification queue and chat shares the client on reconnect', () => {
    const clients = [];
    const subscriptions = new Map();
    const received = [];
    globalThis.location = {protocol:'https:',host:'localhost'};
    globalThis.sessionStorage = {getItem:() => 'jwt'};
    globalThis.fetch = async () => Response.json({});
    globalThis.StompJs = {Client:class {
        constructor(config) { this.config = config; clients.push(this); }
        activate() { this.connected = false; }
        deactivate() { this.connected = false; }
        connect() { this.connected = true; this.config.onConnect(); }
        subscribe(queue, callback) {
            assert.equal(subscriptions.has(queue),false);
            subscriptions.set(queue,callback);
        }
    }};
    const stop = observeNotices((type,data) => { if (type === 'notification') received.push(data); });
    const socket = clients[0];
    const queue = '/user/queue/notifications';
    socket.connect();
    assert.deepEqual([...subscriptions.keys()],[queue]);
    const exitChat = observeChat(() => {});
    assert.equal(clients.length,1);
    assert.equal(subscriptions.size,4);
    subscriptions.clear();
    socket.connected = false;
    socket.config.onWebSocketClose();
    socket.connect();
    assert.equal(subscriptions.size,4);
    const send = subscriptions.get(queue);
    send({body:'{"id":1}'});
    disconnectChat();
    send({body:'{"id":2}'});
    assert.equal(socket.connected,false);
    assert.deepEqual(received,[{id:1}]);
    exitChat();
    stop();
});
