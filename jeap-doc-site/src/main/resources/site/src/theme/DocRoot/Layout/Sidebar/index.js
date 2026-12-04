/**
 * The docs sidebar, with a handle on its right edge that resizes it - see `SidebarResizeHandle`.
 *
 * **Wrapped rather than copied**, like `DocSidebarItem/Link`: the handle sits beside the original's `aside`, in
 * the same flex row, so the original keeps its markup and its hide-and-show behaviour across Docusaurus
 * upgrades. While the sidebar is hidden there is nothing to resize, and the handle is left out.
 */
import React from 'react';
import OriginalSidebar from '@theme-original/DocRoot/Layout/Sidebar';
import SidebarResizeHandle from '@site/src/components/SidebarResizeHandle';

export default function DocRootLayoutSidebar(props) {
    return (
        <>
            <OriginalSidebar {...props}/>
            {!props.hiddenSidebarContainer && <SidebarResizeHandle/>}
        </>
    );
}
