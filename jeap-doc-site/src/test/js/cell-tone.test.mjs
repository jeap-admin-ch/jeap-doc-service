// The cell tone directive, on syntax trees as remark-directive parses them - no npm install needed.
import test from 'node:test';
import assert from 'node:assert/strict';
import {createRequire} from 'node:module';

const require = createRequire(import.meta.url);
const remarkCellTone = require('../../main/resources/site/plugins/remark-cell-tone/index.js');

const text = (value) => ({type: 'text', value});
const directive = (tone, ...label) => ({type: 'textDirective', name: 'cell-tone', attributes: {tone}, children: label});
const table = (...cells) => ({
    type: 'root',
    children: [{type: 'table', children: [{type: 'tableRow', children: cells.map((children) => ({type: 'tableCell', children}))}]}],
});
const cellsOf = (root) => root.children[0].children[0].children;
const transformed = (root) => {
    remarkCellTone()(root);
    return root;
};
const plain = (node) => (typeof node.value === 'string' ? node.value : (node.children ?? []).map(plain).join(''));

test('a cell with a tone gets its class, loses the directive and keeps the meaning as hidden text', () => {
    const [cell] = cellsOf(transformed(table([
        directive('caution', text('Higher version than on the next stage')), text(' '), {type: 'inlineCode', value: '1.2.0'},
    ])));

    assert.deepEqual(cell.data.hProperties.className, ['cellTone--caution']);
    assert.equal(cell.children[0].type, 'inlineCode', 'the directive is gone, and so is the space after it');
    const meaning = cell.children.at(-1);
    assert.equal(meaning.data.hName, 'span');
    assert.deepEqual(meaning.data.hProperties, {className: ['cellTone__meaning'], dataPagefindIgnore: true},
        'kept out of the search');
    assert.equal(plain(meaning), ' (Higher version than on the next stage)');
    assert.equal(plain(cell), '1.2.0 (Higher version than on the next stage)', 'the content first, sorted and filtered by it');
});

test('a cell that says its meaning already, as a legend does, gets no hidden copy', () => {
    const [cell] = cellsOf(transformed(table([directive('info', text('Missing on the next stage')), text(' Missing on the next stage')])));

    assert.deepEqual(cell.data.hProperties.className, ['cellTone--info']);
    assert.equal(plain(cell), 'Missing on the next stage');
});

test('each of the three tones is accepted', () => {
    for (const tone of ['positive', 'caution', 'info']) {
        const [cell] = cellsOf(transformed(table([directive(tone, text('meaning')), text(' x')])));
        assert.deepEqual(cell.data.hProperties.className, [`cellTone--${tone}`]);
    }
});

test('an unknown tone is shown as the text it was written as', () => {
    const [cell] = cellsOf(transformed(table([directive('red', text('Bad')), text(' 1.0')])));

    assert.equal(cell.data, undefined);
    assert.equal(plain(cell), ':cell-tone[Bad]{tone=red} 1.0');
    assert.ok(cell.children.every((child) => child.type === 'text'), 'no directive is left for Docusaurus to warn about');
});

test('a tone that does not start the cell, and one outside a table, are text too', () => {
    const [cell] = cellsOf(transformed(table([text('1.0 '), directive('info', text('Missing'))])));
    assert.equal(cell.data, undefined);
    assert.equal(plain(cell), '1.0 :cell-tone[Missing]{tone=info}');

    const paragraph = transformed({type: 'root', children: [{type: 'paragraph', children: [directive('info', text('Missing'))]}]});
    assert.equal(plain(paragraph), ':cell-tone[Missing]{tone=info}');
});

test('a cell without a directive is left alone', () => {
    const [cell] = cellsOf(transformed(table([text('1.0')])));
    assert.equal(cell.data, undefined);
    assert.deepEqual(cell.children, [text('1.0')]);
});

test('the meaning is never markup: what the label holds arrives as text', () => {
    const [cell] = cellsOf(transformed(table([directive('info', text('<img src=x onerror=alert(1)>')), text(' 1.0')])));
    const meaning = cell.children.at(-1);
    assert.deepEqual(meaning.children, [text(' (<img src=x onerror=alert(1)>)')]);
});
