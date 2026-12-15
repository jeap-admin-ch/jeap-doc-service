/**
 * What the page describing the documentation shows about the run that produced the site. Plain functions, so a
 * test can call them without a document; `publicationNumbers.js` fetches the file and inserts the table.
 */

export function spellOutDuration(millis) {
    const seconds = Math.round(millis / 1000);
    if (seconds < 60) {
        return `${seconds} s`;
    }
    const minutes = Math.floor(seconds / 60);
    const rest = seconds % 60;
    return rest === 0 ? `${minutes} min` : `${minutes} min ${rest} s`;
}

/**
 * The rows to show: what the run that wrote this page cost.
 *
 * No memory row. It used to print the container's high-water mark around this build, which was only ever this
 * build's own while one build ran at a time - with several parts building at once each of them reset what the
 * others had accumulated. What the container does is a series to query
 * (`jeap.doc.container.memory.used`), not a number for a page to claim.
 *
 * No page count and no size either, and for the same kind of reason. A site is built one part at a time, and
 * only the part carrying this page publishes its numbers where this can fetch them - so those two would be one
 * part's while reading as the whole site's. A duration is honest as one part's: this page belongs to that build.
 */
export function rowsOf(status) {
    return [
        ['Generated in', spellOutDuration(status.generatedInMillis)],
        ['Of which the site generator', spellOutDuration(status.generatorMillis)],
    ];
}

/**
 * Whether the file held what this expects: an object with the numbers on it, rather than any valid JSON.
 *
 * Every number the table formats is checked, not just the first. `spellOutDuration` does arithmetic and would
 * put `NaN s` on a published page, which is worse than the sentence the page already carries without them.
 */
export function isStatus(status) {
    return typeof status === 'object' && status !== null && !Array.isArray(status)
        && isNumber(status.generatedInMillis) && isNumber(status.generatorMillis);
}

function isNumber(value) {
    return typeof value === 'number' && Number.isFinite(value);
}
