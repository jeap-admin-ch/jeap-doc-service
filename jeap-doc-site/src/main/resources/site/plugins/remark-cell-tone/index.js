/**
 * Gives a table cell a background tone: a cell that starts with `:cell-tone[meaning]{tone=caution}` loses the
 * directive, gets the class `cellTone--caution`, and keeps the meaning as visually hidden text after its content,
 * so that a reader who cannot see the color still hears it. The colors are the `--jeap-doc-tone-*` variables of
 * the color schemes.
 *
 * The tones are generic: the page decides what a tone means and says so in a legend of its own. Only the tones
 * below are accepted, and no value of the page becomes an attribute. A directive with another tone, or one that
 * does not start a table cell, is shown as the text it was written as. `Md.cellTone` in `jeap-doc-markdown`
 * writes the directive, and the two have to agree on its name and the tones.
 */
const NAME = 'cell-tone';
const TONES = new Set(['positive', 'caution', 'info']);

/** The text a node holds, without its markup. */
function textOf(node) {
    if (typeof node.value === 'string') {
        return node.value;
    }
    return Array.isArray(node.children) ? node.children.map(textOf).join('') : '';
}

function isToneDirective(node) {
    return node && node.type === 'textDirective' && node.name === NAME;
}

/** The directive as it was written, as text around its label. */
function asText(directive) {
    const attributes = Object.entries(directive.attributes ?? {})
        .map(([key, value]) => (value === '' || value === null || value === undefined ? key : `${key}=${value}`))
        .join(' ');
    return [
        {type: 'text', value: `:${NAME}[`},
        ...(directive.children ?? []),
        {type: 'text', value: attributes ? `]{${attributes}}` : ']'},
    ];
}

function tone(cell) {
    const [first] = cell.children;
    const value = isToneDirective(first) ? first.attributes?.tone : undefined;
    if (!TONES.has(value)) {
        return;
    }
    const meaning = textOf(first).trim();
    cell.children.shift();
    const next = cell.children[0];
    if (next && next.type === 'text') {
        next.value = next.value.replace(/^\s+/, '');
        if (!next.value) {
            cell.children.shift();
        }
    }
    const data = cell.data ?? {};
    const properties = data.hProperties ?? {};
    const classes = [properties.className ?? []].flat();
    cell.data = {...data, hProperties: {...properties, className: [...classes, `cellTone--${value}`]}};
    // A cell that says its meaning already, as a legend's does, needs no hidden copy. The search leaves the copy
    // out: it is the meaning of a color, not the page's text.
    if (meaning && cell.children.map(textOf).join('').trim() !== meaning) {
        cell.children.push({
            type: 'textDirective', name: `${NAME}-meaning`, attributes: {},
            children: [{type: 'text', value: ` (${meaning})`}],
            data: {hName: 'span', hProperties: {className: ['cellTone__meaning'], dataPagefindIgnore: true}},
        });
    }
}

function transform(node) {
    if (!Array.isArray(node.children)) {
        return;
    }
    if (node.type === 'tableCell') {
        tone(node);
    }
    node.children.forEach(transform);
    node.children = node.children.flatMap((child) => (isToneDirective(child) ? asText(child) : [child]));
}

module.exports = function remarkCellTone() {
    return (root) => transform(root);
};
