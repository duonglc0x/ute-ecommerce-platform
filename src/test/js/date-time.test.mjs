import test from 'node:test';
import assert from 'node:assert/strict';
import {formatDate, formatTime} from '../../main/resources/static/js/date-time.js';

test('Vietnamese calendar keeps local timestamps and converts UTC across midnight', () => {
    assert.equal(formatDate('2027-01-02'), '02/01/2027');
    assert.equal(formatTime('2027-01-02T03:04:00.123456'), '02/01/2027 03:04');
    assert.equal(formatTime('2027-01-01T17:04:00Z'), '02/01/2027 00:04');
    assert.equal(formatTime(null), '—');
    assert.equal(formatTime('invalid'), '—');
});
