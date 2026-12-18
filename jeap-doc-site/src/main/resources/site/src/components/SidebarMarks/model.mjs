/**
 * Which entry of the sidebar a page that is no entry of its own marks: the deployment site's details page, which
 * shows any deployment and knows which only once it has loaded it. It marks the deployment's system under
 * Systems, so a reader sees where the deployment belongs - or, for a system without a page, its stage under
 * Stages.
 *
 * **One mark, not two.** The sidebar keeps one category open at a time (`autoCollapseCategories`), so a second
 * mark in another category would close the first one's category again.
 *
 * Without React and without the browser, so that every rule is a plain function a test can call.
 */

/** What an unchecked link of the sidebar starts with - see `DocSidebarItem/Link`. */
const UNCHECKED = 'pathname://';

/** A path as the sidebar compares paths: without the unchecked prefix, in lower case, with a trailing slash. */
export function normalizedPath(href) {
    if (typeof href !== 'string' || !href) {
        return null;
    }
    const path = (href.startsWith(UNCHECKED) ? href.slice(UNCHECKED.length) : href).split(/[?#]/)[0];
    return (path.endsWith('/') ? path : `${path}/`).toLowerCase();
}

/**
 * The mark of one deployment - its system, or its stage where the system has no page - or null where there is
 * nothing to mark.
 *
 * @param baseUrl     the site's base URL, ending with a slash
 * @param systemPath  the path of the system's overview below the base URL, as the details answer gives it
 *                    (`links.system`), or null where the system has no page
 * @param environment the deployment's environment, whose stage page has it as its label
 */
export function marksOf(baseUrl, systemPath, environment) {
    const base = normalizedPath(baseUrl ?? '/');
    const system = typeof systemPath === 'string' && systemPath && !systemPath.startsWith('/')
        && !systemPath.includes('//') ? normalizedPath(`${base}${systemPath}`) : null;
    if (system) {
        return {system, stage: null};
    }
    const stage = typeof environment === 'string' && environment.trim()
        ? {below: `${base}stages/`, label: environment.trim().toLowerCase()} : null;
    return stage ? {system: null, stage} : null;
}

/** Whether a link of the sidebar is one the marks name. */
function isMarked(item, marks) {
    if (item?.type !== 'link') {
        return false;
    }
    const path = normalizedPath(item.href);
    if (!path) {
        return false;
    }
    if (marks.system && path === marks.system) {
        return true;
    }
    return Boolean(marks.stage) && path.startsWith(marks.stage.below) && path !== marks.stage.below
        && typeof item.label === 'string' && item.label.trim().toLowerCase() === marks.stage.label;
}

/**
 * The href of the first marked link in an item of the sidebar - the item itself or, for a category, one below
 * it - or null. Handed to the theme as the item's active path, it marks that link and opens its category.
 */
export function markedHrefIn(item, marks) {
    if (!item || !marks) {
        return null;
    }
    if (isMarked(item, marks)) {
        return item.href;
    }
    if (item.type === 'category' && Array.isArray(item.items)) {
        for (const child of item.items) {
            const marked = markedHrefIn(child, marks);
            if (marked) {
                return marked;
            }
        }
    }
    return null;
}
