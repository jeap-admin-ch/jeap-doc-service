import React, {useCallback, useEffect, useRef, useState} from 'react';
import Content from '@theme-original/DocItem/Content';
import Link from '@docusaurus/Link';
import useDocusaurusContext from '@docusaurus/useDocusaurusContext';
import {useCurrentSidebarCategory, useDoc} from '@docusaurus/plugin-content-docs/client';
import {useColorMode} from '@docusaurus/theme-common';
import {useLocation} from '@docusaurus/router';
import styles from './styles.module.css';
import {clampHeight, sourceOf} from './microsite.mjs';

/**
 * Shows an uploaded HTML microsite in a frame, in place of the page's body, or lists a chapter's contents
 * below it.
 *
 * A page the doc service generated for a microsite carries `doc_microsite_url` in its front matter and nothing
 * else: the documentation itself is served from its own prefix, with an opaque origin and a policy that
 * sandboxes it. A chapter's landing page carries `doc_chapter_contents` instead - every other page renders as
 * it always did.
 */
export default function ContentWrapper(props) {
    const {frontMatter} = useDoc();
    if (frontMatter?.doc_microsite_url) {
        return <Microsite frontMatter={frontMatter} {...props}/>;
    }
    if (frontMatter?.doc_chapter_contents) {
        return (
            <>
                <Content {...props}/>
                <ChapterContents/>
            </>
        );
    }
    return <Content {...props}/>;
}

/**
 * The chapter's contents, in the order the sidebar shows them - generated, uploaded and microsite pages alike.
 * <p>
 * <b>Rendered from the sidebar, never from the page's own Markdown.</b> The list then always has the same
 * items, order and labels as the navigation, it follows {@code ChapterOrder} for free, and it can never link
 * to a page the build dropped - a page linked from Markdown instead would fail the whole part's build through
 * {@code onBrokenLinks: 'throw'}.
 * <p>
 * <b>A {@link Link} per item, with the sidebar label as text only</b> - the same rule {@code tableControls.js}
 * follows: nothing here is markup built from page data. Rendered on the server too, so Pagefind indexes it,
 * and nothing at all for a chapter whose category holds no item.
 */
function ChapterContents() {
    const category = useCurrentSidebarCategory();
    const items = category.items.filter((item) => item.href);
    if (items.length === 0) {
        return null;
    }
    return (
        <div className="markdown">
            <h2>In this chapter</h2>
            <ul>
                {items.map((item) => (
                    <li key={item.href}>
                        <Link to={item.href}>{item.label}</Link>
                    </li>
                ))}
            </ul>
        </div>
    );
}

/** What a microsite may send its page, and the only message this listens for. */
const HEIGHT_MESSAGE = 'jeap-doc-microsite-height';

function Microsite({frontMatter, children}) {
    const {siteConfig: {baseUrl}} = useDocusaurusContext();
    const {colorMode} = useColorMode();
    const location = useLocation();
    const frame = useRef(null);
    const [height, setHeight] = useState(null);
    // Only in the browser. The page is pre-rendered without the query of the link that opened it, and React
    // keeps an attribute the server rendered instead of correcting it while it hydrates - so a frame rendered
    // on the server keeps pointing at the entry point, and `?path=` works only when something happens to
    // re-render the page afterwards, a dark colour mode for one. Rendered after mounting, it has one source.
    const [mounted, setMounted] = useState(false);
    useEffect(() => setMounted(true), []);

    const label = frontMatter.doc_microsite_label || frontMatter.title || 'this documentation';
    const source = sourceOf(frontMatter.doc_microsite_url, baseUrl, location.search, colorMode);

    /**
     * The height the microsite asked for.
     *
     * Only from this page's own frame - a message from any other window is ignored - and never more than a
     * few screens: a microsite could otherwise make itself arbitrarily tall. One that says nothing keeps the
     * viewport-high frame it started with.
     */
    const onMessage = useCallback((event) => {
        if (!frame.current || event.source !== frame.current.contentWindow) {
            return;
        }
        const message = event.data;
        if (message?.type !== HEIGHT_MESSAGE || typeof message.height !== 'number') {
            return;
        }
        setHeight(clampHeight(message.height, window.innerHeight));
    }, []);

    useEffect(() => {
        window.addEventListener('message', onMessage);
        return () => window.removeEventListener('message', onMessage);
    }, [onMessage]);

    return (
        <div className={styles.microsite}>
            <div className={styles.controls}>
                {/* The page's own body, which the generator writes and which already says who published this. */}
                <span className={styles.note}>{children}</span>
                <span className={styles.actions}>
                    {/* After mounting, like the frame: a server-rendered href would keep the entry point. */}
                    {mounted && <a href={source} target="_blank" rel="noreferrer noopener">Open in a new tab</a>}
                    <button type="button" onClick={() => fullScreen(frame.current)}>Full screen</button>
                </span>
            </div>
            {!mounted && <div className={styles.frame} aria-hidden="true"/>}
            {mounted && <iframe
                /*
                 * A new element whenever the source changes, rather than the same one re-pointed: a toggle of
                 * the colour mode changes the source, and re-pointing an element leaves the load it started
                 * in flight, which can finish afterwards and replace the document.
                 */
                key={source}
                ref={frame}
                title={label}
                src={source}
                className={styles.frame}
                style={height ? {height: `${height}px`} : undefined}
                /* Never allow-same-origin: with it a framed page could remove this attribute and reload. */
                sandbox="allow-scripts allow-popups allow-popups-to-escape-sandbox allow-downloads"
                allow=""
                referrerPolicy="no-referrer"
                loading="lazy"
            />}
        </div>
    );
}

/** Full screen is performed by the page on the frame: the microsite is never granted `allow="fullscreen"`. */
function fullScreen(frame) {
    if (frame?.requestFullscreen) {
        frame.requestFullscreen();
    }
}
