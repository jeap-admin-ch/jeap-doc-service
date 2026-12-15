/**
 * The rules of `tableControls.js` as plain functions, so a test can call them without a page.
 */

/** How many body rows a table has before it gets a filter. */
export const FILTER_THRESHOLD = 15;

/** How many comma-separated items a cell shows before the rest go behind the chip. */
export const CELL_THRESHOLD = 3;

const COLLATOR = new Intl.Collator('en', {numeric: true, sensitivity: 'base'});

/** Digits, separators and whitespace, with at least one digit. */
const NUMERIC = /^[\d\s'’.,]*\d[\d\s'’.,]*$/;

/** `Node.TEXT_NODE`, which is not defined outside a browser. */
const TEXT_NODE = 3;

/**
 * Whether a table gets controls: it has not got them yet, it has one body and a header with some text, and no
 * merged cell in its body - a grouped table's rows belong together, and sorting them one by one would tear a
 * group apart.
 *
 * @param headerTexts the texts of the first header row's cells, or null for a table without one
 */
export function isCandidateShape({enhanced, bodies, headerTexts, mergedBodyCell}) {
    if (enhanced || bodies !== 1 || !headerTexts) {
        return false;
    }
    if (!headerTexts.some((text) => text.trim())) {
        return false;
    }
    return !mergedBodyCell;
}

/**
 * The direction a click on a column header moves to: ascending, then descending, then back to the order the
 * page was written in. A click on another column starts that cycle over.
 */
export function nextDirection(sorted, column) {
    if (sorted.column !== column || sorted.direction === 'none') {
        return 'ascending';
    }
    return sorted.direction === 'ascending' ? 'descending' : 'none';
}

/** Compares two cell texts by their value: numbers numerically, thousands separators ignored, case ignored. */
export function compareCells(a, b) {
    return COLLATOR.compare(comparable(a), comparable(b));
}

function comparable(text) {
    return text.replaceAll(/['’]/g, '').trim();
}

/** Whether a column is one of numbers, which is right-aligned. A column without rows is not. */
export function isNumericColumn(cellTexts) {
    return cellTexts.length > 0 && cellTexts.every((text) => NUMERIC.test(text.trim()));
}

/** Whether a table is long enough for a filter. */
export function needsFilter(rowCount) {
    return rowCount > FILTER_THRESHOLD;
}

/** The words of a filter query, lower case. */
export function wordsOf(query) {
    return query.toLowerCase().split(/\s+/).filter(Boolean);
}

/** Whether a row's lower-case text contains every word. No word matches every row. */
export function rowMatches(rowText, words) {
    return words.every((word) => rowText.includes(word));
}

/** What marks the words in a text: any of them, literally and case-insensitively. */
export function markPattern(words) {
    return new RegExp(words.map(escapeForPattern).join('|'), 'gi');
}

function escapeForPattern(word) {
    return word.replaceAll(/[.*+?^${}()|[\]\\]/g, String.raw`\$&`);
}

/** The text of the row a filter without match shows. */
export function emptyMessage(query) {
    return `No row contains “${query.trim()}”.`;
}

/**
 * The cell's children as items, split at the commas between them.
 * <p>
 * <b>A separator is a child of the cell that is nothing but a comma</b>, which is what a generated list of
 * links or code spans leaves between two items. A comma inside a longer text node is prose - a description
 * reading "orders, invoices and returns" is one item, not three - so nothing is split there, and a cell of
 * prose is never collapsed however many commas it has.
 * <p>
 * A separator belongs to the item that follows it, so hiding the items after the third hides their commas
 * with them.
 */
export function splitItems(childNodes) {
    const items = [];
    let current = null;
    for (const node of childNodes) {
        if (node.nodeType === TEXT_NODE && node.nodeValue.trim() === ',') {
            current = [node];
            items.push(current);
            continue;
        }
        if (current === null) {
            current = [];
            items.push(current);
        }
        current.push(node);
    }
    return items;
}

/** The label of a collapsed cell's chip. */
export function collapsedLabel(expanded, rest) {
    return expanded ? 'show fewer' : `+${rest} more`;
}
