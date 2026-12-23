import React from 'react';
import clsx from 'clsx';
import {useDoc} from '@docusaurus/plugin-content-docs/client';
import DocItemPaginator from '@theme/DocItem/Paginator';
import DocVersionBanner from '@theme/DocVersionBanner';
import DocVersionBadge from '@theme/DocVersionBadge';
import DocItemFooter from '@theme/DocItem/Footer';
import DocItemContent from '@theme/DocItem/Content';
import DocBreadcrumbs from '@theme/DocBreadcrumbs';
import ContentVisibility from '@theme/ContentVisibility';
import PageContents from '../../../components/PageContents';
import styles from './styles.module.css';

/**
 * The theme's page layout, with the table of contents taken out of the column beside the article: the article
 * always has the whole width, so a wide table never runs into it, and the contents slide in from the right on
 * demand (PageContents). A page that hides its table of contents, or has no headings, offers none.
 */
export default function DocItemLayout({children}) {
    const {metadata, frontMatter, toc} = useDoc();
    const offersContents = !frontMatter.hide_table_of_contents && toc.length > 0;
    return (
        <div className="row">
            <div className={clsx('col', offersContents && styles.besideContentsTab)}>
                <ContentVisibility metadata={metadata}/>
                <DocVersionBanner/>
                <div className={styles.docItemContainer}>
                    <article>
                        <DocBreadcrumbs/>
                        <DocVersionBadge/>
                        <DocItemContent>{children}</DocItemContent>
                        <DocItemFooter/>
                    </article>
                    <DocItemPaginator/>
                </div>
            </div>
            {offersContents && (
                <PageContents toc={toc} minHeadingLevel={frontMatter.toc_min_heading_level}
                    maxHeadingLevel={frontMatter.toc_max_heading_level}/>
            )}
        </div>
    );
}
