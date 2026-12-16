/**
 * A sidebar link, with the way out of a part kept in the tab the reader is in.
 *
 * Such links lead into another part of the site: the way out of a part that carries one subtree, and the
 * shell's links to the parts it lists - see `escapePointOf` and `partLinksOf` in `docusaurus.config.js`. Each is
 * a `pathname://` href, because this build has no route for the page, and Docusaurus therefore reads it as an
 * external link and opened it in a new tab.
 *
 * **Wrapped rather than copied.** The original does not pass a sidebar item's own extra keys to `Link`, so
 * `target` cannot be set on the item in `sidebars.js`; it does spread its *component* props, which is what
 * this hands the target through. Copying the component instead would mean owning its markup and its active
 * state across Docusaurus upgrades, for one attribute.
 *
 * The external-link icon the original adds beside such a link is still there. It is drawn inside the
 * component, so removing it is the copy this avoids - and an icon is not what a reader reported.
 */
import React from 'react';
import OriginalLink from '@theme-original/DocSidebarItem/Link';

const UNCHECKED = 'pathname://';

export default function DocSidebarItemLink(props) {
    const href = props.item?.href;
    const staysOnThisSite = typeof href === 'string' && href.startsWith(UNCHECKED);
    return <OriginalLink {...props} {...(staysOnThisSite ? {target: '_self'} : {})} />;
}
