/**
 * What the live "last seen" line of a component page is made of: the placeholder the generator writes
 * (`LastSeenEntry`) and the resource it is read from (`ComponentSightingsController`). Kept apart from the
 * component so that `node --test` covers it without a browser.
 */

/** The placeholder, or null where the block is not one. */
export function readLastSeenEntry(text) {
    try {
        const entry = JSON.parse(String(text).trim());
        const valid = entry && typeof entry === 'object'
            && typeof entry.system === 'string' && entry.system !== ''
            && typeof entry.environment === 'string' && entry.environment !== ''
            && typeof entry.component === 'string' && entry.component !== '';
        return valid ? entry : null;
    } catch {
        return null;
    }
}

/** Where the sightings of the page's system are read: one resource per system, shared by its component pages. */
export function sightingsUrl(contextPath, entry) {
    return `${contextPath}/ui-api/architecture/component-sightings`
        + `?environment=${encodeURIComponent(entry.environment)}&system=${encodeURIComponent(entry.system)}`;
}

/**
 * The page's component in the answer, or null where the answer does not name it or names it without a time.
 * The answer is whatever lies at the URL, so nothing in it is trusted.
 */
export function sightingOf(answer, component) {
    if (!answer || typeof answer !== 'object' || !Array.isArray(answer.components)) return null;
    const found = answer.components.find(entry => entry && typeof entry === 'object' && entry.name === component);
    if (!found || typeof found.lastSeen !== 'string' || found.lastSeen === '') return null;
    return {lastSeen: found.lastSeen, stale: found.stale === true};
}
