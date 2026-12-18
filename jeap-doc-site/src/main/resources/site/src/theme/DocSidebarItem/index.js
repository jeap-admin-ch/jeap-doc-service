/**
 * A sidebar item that a page can mark although the page is no entry of the sidebar: the deployment site's
 * details page marks the deployment's system - see `components/SidebarMarks`.
 *
 * **Wrapped rather than copied**, as `DocSidebarItem/Link` is. The theme marks the link whose href is the active
 * path and opens the categories above it; this hands an item with a marked link below it that link's href as its
 * active path, and every other item the path it was given. A category passes its active path on to its items,
 * so the mark reaches the link through the theme's own rules.
 */
import React from 'react';
import OriginalItem from '@theme-original/DocSidebarItem';
import {useSidebarMarks} from '@site/src/components/SidebarMarks';
import {markedHrefIn} from '@site/src/components/SidebarMarks/model.mjs';

export default function DocSidebarItem(props) {
    const marks = useSidebarMarks();
    const marked = markedHrefIn(props.item, marks);
    return <OriginalItem {...props} {...(marked ? {activePath: marked} : {})}/>;
}
