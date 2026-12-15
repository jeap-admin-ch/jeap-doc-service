/**
 * Where a microsite's frame points and how tall it may grow. Plain functions, so a test can call them without
 * React; `index.js` renders the frame.
 */

/** The largest a microsite may make its own frame: four screens, however tall it says it is. */
const MAX_HEIGHT_FACTOR = 4;

/**
 * Where the frame points: the microsite's entry point, or a page inside it named by `?path=`.
 *
 * **Resolved against this site's base URL**, which is the only thing that knows where the documentation is
 * served from. The front matter carries the path within the service - `/microsites/…` - because that is what
 * the service resolves a request by; the base adds whatever stands in front of it, the context path the
 * service is deployed under and the `/site/<id>/` of a site that is not the default one. Taking the front
 * matter as a URL from the host root pointed the frame at a path that exists only when the service is at the
 * root of its host and the site is the default one.
 *
 * The path is checked to be relative and free of `..` before it is used - it comes from a URL a reader can
 * edit - and anything else falls back to the entry point. `?theme=dark` is set once, when the frame is first
 * rendered: re-setting it on a toggle would reload the frame and lose the reader's place.
 */
export function sourceOf(url, baseUrl, search, colorMode) {
    const inside = insidePathOf(search);
    const theme = colorMode === 'dark' ? '?theme=dark' : '';
    const served = (baseUrl ?? '/') + String(url ?? '').replace(/^\/+/, '');
    return served + inside + theme;
}

export function insidePathOf(search) {
    const asked = new URLSearchParams(search).get('path');
    if (!asked) {
        return '';
    }
    const normalized = asked.replace(/^\/+/, '');
    const unsafe = normalized.split('/').some((segment) => segment === '..' || segment === '.')
        || normalized.includes('\\') || normalized.includes('//');
    return unsafe ? '' : normalized;
}

/**
 * The height the microsite asked for, never more than a few screens: a microsite could otherwise make itself
 * arbitrarily tall.
 */
export function clampHeight(requested, viewportHeight) {
    const cap = viewportHeight * MAX_HEIGHT_FACTOR;
    return Math.max(240, Math.min(requested, cap));
}
