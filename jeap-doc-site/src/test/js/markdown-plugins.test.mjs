// The remark plugins that build elements or escape raw HTML, on syntax trees as remark and remark-directive
// parse them - no npm install needed. What a browser does with the result is in the browser tests of jeap-doc-web.
import test from 'node:test';
import assert from 'node:assert/strict';
import {createRequire} from 'node:module';

const require = createRequire(import.meta.url);
const plugin = (name) => require(`../../main/resources/site/plugins/${name}/index.js`);
const remarkEscapeRawHtml = plugin('remark-escape-raw-html');
const remarkDetails = plugin('remark-details');
const remarkGroupedTable = plugin('remark-grouped-table');
const remarkCellList = plugin('remark-cell-list');

const text = (value) => ({type: 'text', value});
const html = (value) => ({type: 'html', value});
const paragraph = (...children) => ({type: 'paragraph', children});
const root = (...children) => ({type: 'root', children});
/** A container directive's label, which remark-directive parses into a first paragraph marked as the label. */
const label = (...children) => ({type: 'paragraph', data: {directiveLabel: true}, children});
const container = (name, children, attributes = {}) => ({type: 'containerDirective', name, attributes, children});
const textDirective = (name, children, attributes = {}) => ({type: 'textDirective', name, attributes, children});

const run = (tree, ...plugins) => {
    for (const each of plugins) {
        each()(tree);
    }
    return tree;
};

/** Every node of a tree, depth first. */
const nodesOf = (node) => [node, ...(node.children ?? []).flatMap(nodesOf)];
const plain = (node) => (typeof node.value === 'string' ? node.value : (node.children ?? []).map(plain).join(''));
const hNameOf = (node) => node.data?.hName;

test('raw HTML in a paragraph becomes the text it was written as', () => {
    const tree = run(root(paragraph(text('Before '), html('<script>window.MARKER_SCRIPT = 1</script>'), text(' after'))),
        remarkEscapeRawHtml);

    assert.deepEqual(tree.children[0].children,
        [text('Before '), text('<script>window.MARKER_SCRIPT = 1</script>'), text(' after')]);
});

test('a raw HTML block becomes a paragraph of text, where text could not stand on its own', () => {
    const tree = run(root(html('<style>body { outline: 7px solid red }</style>'),
        {type: 'blockquote', children: [html('<iframe id="injected-frame" src="/"></iframe>')]},
        {type: 'list', children: [{type: 'listItem', children: [html('<b>bold</b>')]}]}), remarkEscapeRawHtml);

    assert.deepEqual(tree.children[0], paragraph(text('<style>body { outline: 7px solid red }</style>')));
    assert.deepEqual(tree.children[1].children[0], paragraph(text('<iframe id="injected-frame" src="/"></iframe>')));
    assert.deepEqual(tree.children[2].children[0].children[0], paragraph(text('<b>bold</b>')));
    assert.ok(nodesOf(tree).every((node) => node.type !== 'html'), 'no raw HTML is left anywhere');
});

test('raw HTML inside every kind of phrasing parent stays inline text', () => {
    for (const type of ['heading', 'emphasis', 'strong', 'delete', 'link', 'tableCell']) {
        const tree = run(root({type, children: [html('<img src=x onerror=alert(1)>')]}), remarkEscapeRawHtml);
        assert.deepEqual(tree.children[0].children, [text('<img src=x onerror=alert(1)>')], type);
    }
});

test('what is not raw HTML is left as it was, also code that looks like markup', () => {
    const code = {type: 'code', lang: 'html', value: '<script>1</script>'};
    const inline = {type: 'inlineCode', value: '<b>'};
    const tree = run(root(code, paragraph(inline, text('<not html>'))), remarkEscapeRawHtml);

    assert.deepEqual(tree, root(code, paragraph(inline, text('<not html>'))));
});

test('a details directive becomes a details element with its label as the summary', () => {
    const tree = run(root(container('details', [label(text('Version 1.0.0')), paragraph(text('Folded.'))],
        {open: 'true', class: 'x', onclick: 'alert(1)'})), remarkDetails);

    const [details] = tree.children;
    assert.equal(hNameOf(details), 'details');
    assert.deepEqual(details.data.hProperties, {}, 'no attribute of the page reaches the element');
    assert.deepEqual(details.attributes, {});
    const [summary, body] = details.children;
    assert.equal(hNameOf(summary), 'summary');
    assert.deepEqual(summary.children, [text('Version 1.0.0')]);
    assert.deepEqual(body, paragraph(text('Folded.')));
    assert.equal(details.children.length, 2, 'the label is the summary, not also the first paragraph');
});

test('a details directive without a label is summarized as Details and keeps all of its content', () => {
    const tree = run(root(container('details', [paragraph(text('First.')), paragraph(text('Second.'))])),
        remarkDetails);

    const [summary, ...body] = tree.children[0].children;
    assert.equal(hNameOf(summary), 'summary');
    assert.deepEqual(summary.children, [text('Details')]);
    assert.deepEqual(body, [paragraph(text('First.')), paragraph(text('Second.'))]);
});

test('a details directive inside another one is a fold of its own, and other directives are left alone', () => {
    const inner = container('details', [label(text('Inner')), paragraph(text('Deep.'))]);
    const other = container('note', [paragraph(text('Not a fold.'))]);
    const tree = run(root(container('details', [label(text('Outer')), inner, other])), remarkDetails);

    const [, folded, untouched] = tree.children[0].children;
    assert.equal(hNameOf(folded), 'details');
    assert.deepEqual(folded.children[0].children, [text('Inner')]);
    assert.equal(untouched.data, undefined);
});

test('raw HTML in the summary of a fold is text once the escape has run first, as the site configures it', () => {
    const tree = run(root(container('details', [
        label(html('<script>window.MARKER_FOLD = 1</script>')),
        paragraph(text('Uploaded '), html('<b>'), text('fold'), html('</b>')),
    ])), remarkEscapeRawHtml, remarkDetails);

    const [summary, body] = tree.children[0].children;
    assert.equal(hNameOf(summary), 'summary');
    assert.deepEqual(summary.children, [text('<script>window.MARKER_FOLD = 1</script>')]);
    assert.equal(plain(body), 'Uploaded <b>fold</b>');
    assert.ok(nodesOf(tree).every((node) => node.type !== 'html'), 'no raw HTML is left anywhere');
});

/** The directive the generator writes for the versions of a message, as remark-directive parses it. */
const versions = () => container('grouped-table', [
    container('column', [label(text('Version'))]),
    container('column', [label(text('Schema'))]),
    container('column', [label(text('Definition'))]),
    container('group', [label(text('1.0.0')),
        container('row', [label(text('Value')), paragraph(text('value of 1.0.0'))]),
    ]),
    container('group', [label(text('2.0.0')),
        container('row', [label(text('Key')), paragraph(text('key of 2.0.0'))]),
        paragraph(text('Not a row, and left out.')),
        container('row', [label(text('Value')), container('details', [label(text('Schema'))]),
            paragraph(text('Avro Schema Compatibility with Version 1.0.0: BACKWARD'))]),
    ], {class: 'x'}),
    paragraph(text('Neither a column nor a group, and left out.')),
], {style: 'color: red'});

const cellsOf = (row) => row.children.map((cell) => ({rowSpan: cell.data.hProperties.rowSpan, text: plain(cell)}));

test('a grouped table is a table with a header per column and a row per row of each group', () => {
    const [table] = run(root(versions()), remarkGroupedTable).children;

    assert.equal(hNameOf(table), 'table');
    assert.deepEqual(table.data.hProperties, {className: ['groupedTable']}, 'no attribute of the page reaches it');
    const [head, body] = table.children;
    assert.equal(hNameOf(head), 'thead');
    assert.deepEqual(head.children[0].children.map((th) => [hNameOf(th), plain(th)]),
        [['th', 'Version'], ['th', 'Schema'], ['th', 'Definition']]);
    assert.equal(hNameOf(body), 'tbody');
    assert.ok(body.children.every((row) => hNameOf(row) === 'tr'));
    assert.deepEqual(body.children.map(cellsOf), [
        [{rowSpan: 1, text: '1.0.0'}, {rowSpan: undefined, text: 'Value'}, {rowSpan: undefined, text: 'value of 1.0.0'}],
        [{rowSpan: 2, text: '2.0.0'}, {rowSpan: undefined, text: 'Key'}, {rowSpan: undefined, text: 'key of 2.0.0'}],
        [{rowSpan: undefined, text: 'Value'},
            {rowSpan: undefined, text: 'SchemaAvro Schema Compatibility with Version 1.0.0: BACKWARD'}],
    ], 'the version spans the rows of its group, whose later rows have no cell for it');
    assert.equal(plain(table).includes('left out'), false, 'what is neither a column, a group nor a row is dropped');
});

test('the last cell of a grouped table keeps its blocks, such as a fold, in the order the site runs the plugins', () => {
    const [table] = run(root(versions()), remarkEscapeRawHtml, remarkDetails, remarkGroupedTable).children;

    const lastCell = table.children[1].children[2].children.at(-1);
    assert.equal(hNameOf(lastCell), 'td');
    assert.equal(hNameOf(lastCell.children[0]), 'details');
    assert.equal(hNameOf(lastCell.children[0].children[0]), 'summary');
});

test('a grouped table inside another node is built too, and a directive of another name is left alone', () => {
    const note = container('note', [paragraph(text('Kept.'))]);
    const tree = run(root({type: 'blockquote', children: [versions()]}, note), remarkGroupedTable);

    assert.equal(hNameOf(tree.children[0].children[0]), 'table');
    assert.deepEqual(tree.children[1], container('note', [paragraph(text('Kept.'))]));
});

test('a list in a cell becomes a ul with an li per item, and takes no attribute from the page', () => {
    const list = textDirective('list', [
        textDirective('item', [text('OrderPlacedEvent uses 1.0.0')], {class: 'x'}),
        textDirective('item', [text('<b>not bold</b>')]),
    ], {id: 'injected', onclick: 'alert(1)'});
    const tree = run(root({type: 'table', children: [{type: 'tableRow', children: [{type: 'tableCell', children: [list]}]}]}),
        remarkCellList);

    const built = tree.children[0].children[0].children[0].children[0];
    assert.equal(hNameOf(built), 'ul');
    assert.deepEqual(built.data.hProperties, {});
    assert.deepEqual(built.attributes, {});
    assert.deepEqual(built.children.map((item) => [hNameOf(item), item.data.hProperties, item.attributes, plain(item)]), [
        ['li', {}, {}, 'OrderPlacedEvent uses 1.0.0'],
        ['li', {}, {}, '<b>not bold</b>'],
    ]);
});

test('an item outside a list, and a directive of another name inside one, are not made elements', () => {
    const stray = textDirective('item', [text('stray')]);
    const other = textDirective('cell-tone', [text('Missing')], {tone: 'info'});
    const tree = run(root(paragraph(stray), paragraph(textDirective('list', [other]))), remarkCellList);

    assert.equal(tree.children[0].children[0].data, undefined);
    assert.equal(hNameOf(tree.children[1].children[0]), 'ul');
    assert.equal(tree.children[1].children[0].children[0].data, undefined);
    assert.deepEqual(tree.children[1].children[0].children[0].attributes, {tone: 'info'});
});
