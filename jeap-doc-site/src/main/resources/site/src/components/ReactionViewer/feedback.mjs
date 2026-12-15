import {LINK_PREFIX} from './sharing.mjs';

/** Errors outrank address warnings, which outrank transient confirmations. */
export function feedbackOf({pngError, notice, addressError, copyFeedback}) {
    return {message: pngError || notice || addressError || copyFeedback?.message,
        tone: pngError || notice ? 'error' : addressError ? 'warning' : ''};
}

/** The address without a stale reaction view, or null when it holds none. Other fragments stay. */
export function withoutViewFragment(href) {
    const current = new URL(href);
    if (!current.hash.startsWith(LINK_PREFIX)) return null;
    current.hash = '';
    return current.href;
}

/** A link no viewer is addressed by is reported once per page, by the first viewer that reads it. */
export function claimRestoreNotice(notices, hash, owner, error) {
    if (error.unaddressed && notices.has(hash) && notices.get(hash) !== owner) return false;
    if (error.unaddressed) notices.set(hash, owner);
    return true;
}
