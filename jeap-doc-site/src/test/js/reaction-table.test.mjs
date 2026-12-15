import {test} from 'node:test';
import assert from 'node:assert/strict';
import {nextSort, shownRows} from '../../main/resources/site/src/components/ReactionViewer/reactionTable.mjs';

const row = (id, component, median, trigger = null, answers = []) =>
    ({id, component, median, trigger, answers, searchText: [trigger, component, ...answers].join(' ')});
const rows = [row('a', 'shipping-label-printer', 4, 'OrderEvent'), row('b', 'Shipping-Dispatch', 400, 'OrderEvent', ['Label']),
    row('c', 'shipping-label-printer', 0), row('d', 'billing-item10', 12), row('e', 'billing-item9', 12)];
const ids = list => list.map(each => each.id);
const unsorted = {column: -1, direction: 'none'};

test('the live filter needs every word, case-insensitively; median sorts numerically; others sort by collator', () => {
    assert.deepEqual(ids(shownRows(rows, '', unsorted)), ['a', 'b', 'c', 'd', 'e']);
    assert.deepEqual(ids(shownRows(rows, '  SHIPPING   order ', unsorted)), ['a', 'b']);
    assert.deepEqual(ids(shownRows(rows, 'shipping missing', unsorted)), []);
    assert.deepEqual(ids(shownRows(rows, '', {column: 3, direction: 'descending'})), ['b', 'd', 'e', 'a', 'c']);
    assert.deepEqual(ids(shownRows(rows, 'printer', {column: 3, direction: 'ascending'})), ['c', 'a']);
    assert.deepEqual(ids(shownRows(rows, 'billing', {column: 1, direction: 'ascending'})), ['e', 'd']);
    assert.deepEqual(ids(shownRows(rows, 'shipping', {column: 1, direction: 'ascending'})), ['b', 'a', 'c']);
    assert.deepEqual(ids(shownRows(rows, '', {column: 0, direction: 'descending'})).slice(0, 2), ['a', 'b']);
    assert.deepEqual(ids(rows), ['a', 'b', 'c', 'd', 'e']);
});

test('a header cycles ascending, descending, none, and another column restarts', () => {
    const ascending = nextSort(unsorted, 3);
    assert.deepEqual(ascending, {column: 3, direction: 'ascending'});
    const descending = nextSort(ascending, 3);
    assert.deepEqual(descending, {column: 3, direction: 'descending'});
    assert.deepEqual(nextSort(descending, 3), {column: 3, direction: 'none'});
    assert.deepEqual(nextSort({column: 3, direction: 'none'}, 3), {column: 3, direction: 'ascending'});
    assert.deepEqual(nextSort(descending, 1), {column: 1, direction: 'ascending'});
});
