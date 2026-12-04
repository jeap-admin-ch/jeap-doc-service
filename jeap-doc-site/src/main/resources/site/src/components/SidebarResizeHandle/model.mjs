/**
 * How wide the docs sidebar may be, and how a width is read back - without React and without the browser, so
 * that every rule is a plain function a test can call.
 *
 * The theme sizes the sidebar, its contents and the main column from one CSS variable; `custom.css` sets its
 * default. The handle overrides it on `<html>` and remembers the reader's choice in `localStorage`, so the width
 * outlasts a reload and holds on every site of the same origin.
 */

export const WIDTH_VARIABLE = '--doc-sidebar-width';
export const STORAGE_KEY = 'jeap-doc.sidebarWidth';
export const MIN_WIDTH = 200;
export const MAX_WIDTH = 800;
export const KEYBOARD_STEP = 20;

/** A width within the limits, and never more than half the window, so the page stays readable beside it. */
export function clampWidth(width, windowWidth) {
    const max = Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, Math.floor(windowWidth / 2)));
    return Math.round(Math.min(max, Math.max(MIN_WIDTH, width)));
}

/** The pixels of a CSS length such as `450px`, or null where it is none. */
export function pixelsOf(cssValue) {
    const match = /^\s*(\d+(?:\.\d+)?)px\s*$/.exec(String(cssValue ?? ''));
    return match ? Math.round(Number(match[1])) : null;
}

/**
 * The width stored by an earlier visit, clamped to this window, or null where there is none. A storage the
 * browser refuses - privacy mode, blocked storage - is no stored width rather than an error.
 */
export function readStoredWidth(storage, windowWidth) {
    try {
        const stored = Number.parseInt(storage.getItem(STORAGE_KEY), 10);
        return Number.isFinite(stored) ? clampWidth(stored, windowWidth) : null;
    } catch {
        return null;
    }
}

/** Remembers a width, or forgets it where the width is null. A storage the browser refuses keeps nothing. */
export function storeWidth(storage, width) {
    try {
        if (width === null) {
            storage.removeItem(STORAGE_KEY);
        } else {
            storage.setItem(STORAGE_KEY, String(width));
        }
    } catch {
        // see readStoredWidth
    }
}

/**
 * What a key does to the width: a new width, `'reset'` for the default, or null for a key the handle leaves
 * alone. The arrow keys step, Home and End go to the limits, Enter goes back to the default.
 */
export function widthForKey(key, width, windowWidth) {
    switch (key) {
        case 'ArrowLeft':
            return clampWidth(width - KEYBOARD_STEP, windowWidth);
        case 'ArrowRight':
            return clampWidth(width + KEYBOARD_STEP, windowWidth);
        case 'Home':
            return clampWidth(MIN_WIDTH, windowWidth);
        case 'End':
            return clampWidth(MAX_WIDTH, windowWidth);
        case 'Enter':
            return 'reset';
        default:
            return null;
    }
}
