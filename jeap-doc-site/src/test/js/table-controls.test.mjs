import {test} from 'node:test';
import assert from 'node:assert/strict';
import {
    CELL_THRESHOLD, FILTER_THRESHOLD, collapsedLabel, compareCells, emptyMessage, isCandidateShape, isNumericColumn,
    markPattern, needsFilter, nextDirection, rowMatches, splitItems, wordsOf,
} from '../../main/resources/site/src/clientModules/tableControls.model.mjs';

const TABLE = {enhanced: false, bodies: 1, headerTexts: ['From', 'To', 'Kind'], mergedBodyCell: false};

test('a table with one body and a header with text gets controls', () => {
    assert.equal(isCandidateShape(TABLE), true);
    assert.equal(isCandidateShape({...TABLE, headerTexts: ['', ' Kind ']}), true);
});

test('a table with merged cells in its body is left alone, so a group is not torn apart', () => {
    assert.equal(isCandidateShape({...TABLE, mergedBodyCell: true}), false);
});

test('a table already enhanced, without a header, with an empty header or several bodies is left alone', () => {
    assert.equal(isCandidateShape({...TABLE, enhanced: true}), false);
    assert.equal(isCandidateShape({...TABLE, headerTexts: null}), false);
    assert.equal(isCandidateShape({...TABLE, headerTexts: [' ', '']}), false);
    assert.equal(isCandidateShape({...TABLE, headerTexts: []}), false);
    assert.equal(isCandidateShape({...TABLE, bodies: 2}), false);
    assert.equal(isCandidateShape({...TABLE, bodies: 0}), false);
});

test('a header sorts ascending, then descending, then as written', () => {
    let sorted = {column: -1, direction: 'none'};
    const directions = [];
    for (let click = 0; click < 4; click++) {
        sorted = {column: 2, direction: nextDirection(sorted, 2)};
        directions.push(sorted.direction);
    }

    assert.deepEqual(directions, ['ascending', 'descending', 'none', 'ascending']);
});

test('sorting another column takes the sort from the first and starts ascending', () => {
    assert.equal(nextDirection({column: 2, direction: 'ascending'}, 3), 'ascending');
    assert.equal(nextDirection({column: 2, direction: 'descending'}, 3), 'ascending');
});

test('cells compare by value: numbers numerically, thousands separators and case ignored', () => {
    const sort = (texts) => [...texts].sort(compareCells);

    assert.deepEqual(sort(["12'408", '987', '96', '2’150', '31', '4']), ['4', '31', '96', '987', '2’150', "12'408"]);
    assert.deepEqual(sort(['1.10', '1.9', '1.0', '1.2']), ['1.0', '1.2', '1.9', '1.10']);
    assert.deepEqual(sort(['shipping', 'Billing', 'orders']), ['Billing', 'orders', 'shipping']);
    assert.equal(compareCells(' Orders ', 'orders'), 0);
});

test('a column of numbers is one where every cell has a digit and nothing but separators beside it', () => {
    assert.equal(isNumericColumn(["12'408", ' 987 ', '2’150', '1.5', '3,25', '1 000']), true);
    assert.equal(isNumericColumn(['12', 'n/a']), false);
    assert.equal(isNumericColumn(['12', '']), false);
    assert.equal(isNumericColumn(['1.2.3-beta']), false);
    assert.equal(isNumericColumn(["'"]), false);
    assert.equal(isNumericColumn([]), false);
});

test('only a table of more than fifteen rows gets a filter', () => {
    assert.equal(FILTER_THRESHOLD, 15);
    assert.equal(needsFilter(15), false);
    assert.equal(needsFilter(16), true);
    assert.equal(needsFilter(0), false);
});

test('a row matches when it contains every word of the filter, whatever their case', () => {
    const row = 'orders-intake publishes orders-order-created-event';

    assert.deepEqual(wordsOf('  orders  PUBLISHES '), ['orders', 'publishes']);
    assert.equal(rowMatches(row, wordsOf('orders PUBLISHES')), true);
    assert.equal(rowMatches(row, wordsOf('publishes orders')), true);
    assert.equal(rowMatches(row, wordsOf('orders calls')), false);
    assert.equal(rowMatches(row, wordsOf('')), true);
});

test('the marks find every word literally and in any case', () => {
    const marked = (text, words) => [...text.matchAll(markPattern(words))].map((match) => match[0]);

    assert.deepEqual(marked('Orders publishes orders', ['orders']), ['Orders', 'orders']);
    assert.deepEqual(marked('a.b axb (c) [d]', ['a.b', '(c)', '[d]']), ['a.b', '(c)', '[d]']);
    assert.deepEqual(marked('price $5 or 5', ['$5']), ['$5']);
});

test('a filter without match says so with the query as text', () => {
    assert.equal(emptyMessage(' <b>nothing</b> '), 'No row contains “<b>nothing</b>”.');
});

const text = (value) => ({nodeType: 3, nodeValue: value});
const element = (name) => ({nodeType: 1, nodeValue: null, name});

test('a cell of counterparts splits at the commas between its children, and a separator goes with the next item', () => {
    const [a, pact, b, c, d] = [element('a'), element('sup'), element('b'), element('c'), element('d')];
    const [first, second, third] = [text(', '), text(','), text(' , ')];

    const items = splitItems([a, pact, first, b, second, c, third, d]);

    assert.deepEqual(items, [[a, pact], [first, b], [second, c], [third, d]]);
    assert.equal(items.length > CELL_THRESHOLD, true);
});

test('a cell of prose is one item however many commas it has', () => {
    assert.equal(splitItems([text('Manages orders, invoices, deliveries, and returns')]).length, 1);
    assert.equal(splitItems([text('orders, '), element('a'), text(' and more')]).length, 1);
    assert.deepEqual(splitItems([]), []);
});

test('three items show without a chip, and a fourth goes behind one', () => {
    assert.equal(CELL_THRESHOLD, 3);
    const cell = (count) => [element('item0'),
        ...Array.from({length: count - 1}, (_, index) => [text(','), element(`item${index + 1}`)]).flat()];

    assert.equal(splitItems(cell(3)).length, 3);
    assert.equal(splitItems(cell(4)).length, 4);
});

test('the chip says how many are behind it, and how to close it again', () => {
    assert.equal(collapsedLabel(false, '2'), '+2 more');
    assert.equal(collapsedLabel(false, 7), '+7 more');
    assert.equal(collapsedLabel(true, '2'), 'show fewer');
});
