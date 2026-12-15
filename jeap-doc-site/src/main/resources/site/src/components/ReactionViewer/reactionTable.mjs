export const columns = ['Trigger', 'Component', 'Action', 'Median per day'];
const collator = new Intl.Collator('en', {numeric: true, sensitivity: 'base'});
const values = row => [row.trigger ?? '-', row.component, row.answers.join(', ') || '-', row.median];

/** Rows containing every word of the query, in the chosen order; the median sorts as a number. */
export function shownRows(rows, query, sort) {
    const words = query.toLowerCase().split(/\s+/).filter(Boolean);
    const filtered = rows.filter(row => words.every(word => row.searchText.toLowerCase().includes(word)));
    if (sort.direction === 'none') return filtered;
    return filtered.sort((left, right) => {
        const compared = sort.column === 3 ? left.median - right.median
            : collator.compare(String(values(left)[sort.column]), String(values(right)[sort.column]));
        return sort.direction === 'descending' ? -compared : compared;
    });
}

/** A header cycles ascending, descending and unsorted; another header starts at ascending. */
export function nextSort(previous, column) {
    return {column, direction: previous.column !== column
        || previous.direction === 'none' ? 'ascending' : previous.direction === 'ascending' ? 'descending' : 'none'};
}
