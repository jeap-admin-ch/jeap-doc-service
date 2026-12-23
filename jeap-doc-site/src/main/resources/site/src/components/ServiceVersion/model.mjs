/**
 * The version of the doc service the footer of every page names, without React and without the browser.
 *
 * The version is read live, from the doc service's UI API, rather than written into the pages: a page carrying it
 * would change with every release, and every part of every site would be generated again for a release that changed
 * nothing in them. The service lets the browser keep the answer for a few minutes, so one page view after another
 * does not ask again.
 */

/** How long the footer waits for the version before it leaves it out. */
export const TIMEOUT_MS = 5000;

/** Where the version is read. */
export function serviceUrl(contextPath) {
    return `${contextPath}/ui-api/service`;
}

/** A version as a release names one - digits, dots, letters and hyphens - and nothing longer than a release name. */
const VERSION = /^[0-9A-Za-z][0-9A-Za-z.+-]{0,63}$/;

/**
 * The version in the answer, or null where it names none. The answer is whatever lies at the URL, so only what
 * looks like a release name is shown.
 */
export function versionOf(answer) {
    const version = answer && typeof answer === 'object' ? answer.version : null;
    return typeof version === 'string' && VERSION.test(version) ? version : null;
}

/** What the footer adds after the sentence the build wrote: the version that is running now. */
export function runningNote(version) {
    return version ? ` Running version ${version}.` : '';
}
