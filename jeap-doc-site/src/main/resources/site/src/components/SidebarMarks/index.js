import {useSyncExternalStore} from 'react';

/**
 * The marks a page sets on the sidebar once it knows what it shows - see `model.mjs`. One value for the page,
 * which the details page sets when its deployment has loaded and clears when it unmounts, and which every
 * sidebar item reads (`theme/DocSidebarItem`).
 */
let current = null;
const listeners = new Set();

function subscribe(listener) {
    listeners.add(listener);
    return () => listeners.delete(listener);
}

/** Sets the marks, or clears them with null. */
export function setSidebarMarks(marks) {
    current = marks;
    listeners.forEach((listener) => listener());
}

/** The current marks; none while the page is rendered on the server. */
export function useSidebarMarks() {
    return useSyncExternalStore(subscribe, () => current, () => null);
}
