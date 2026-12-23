import React, {useCallback, useEffect, useId, useRef, useState} from 'react';
import clsx from 'clsx';
import TOCItems from '@theme/TOCItems';
import styles from './styles.module.css';

/** The classes the theme's table of contents uses, so that the heading in view is highlighted here as there. */
const LINK_CLASS_NAME = 'table-of-contents__link toc-highlight';
const LINK_ACTIVE_CLASS_NAME = 'table-of-contents__link--active';

const LABEL = 'On this page';

/**
 * The table of contents of a page, sliding in from the right on demand instead of taking a column beside the
 * article. A tab at the right edge opens it. It closes on Escape while the keyboard is with it, on a click outside
 * it, when the keyboard leaves it, on its close button and when a heading is chosen. While closed it is hidden, so
 * it is neither in the tab order nor read out.
 */
export default function PageContents({toc, minHeadingLevel, maxHeadingLevel}) {
    const [open, setOpen] = useState(false);
    const panelId = useId();
    const toggle = useRef(null);
    const panel = useRef(null);

    const close = useCallback((returnFocus) => {
        setOpen(false);
        if (returnFocus) toggle.current?.focus();
    }, []);

    useEffect(() => {
        if (!open) return undefined;
        panel.current?.querySelector('button, a')?.focus();
        const isOurs = (node) => Boolean(node) && (panel.current?.contains(node) || toggle.current?.contains(node));
        // Only while the keyboard is with the panel or its tab: Escape elsewhere belongs to whatever has focus.
        const onKey = (event) => {
            if (event.key === 'Escape' && isOurs(document.activeElement)) close(true);
        };
        const onPointer = (event) => {
            if (!isOurs(event.target)) close(false);
        };
        // A panel left open while the keyboard moves on would cover what the keyboard went to.
        const onFocusOut = (event) => {
            if (event.relatedTarget && !isOurs(event.relatedTarget)) close(false);
        };
        // On the tab too: the keyboard can leave the panel for the tab, and the tab for the page.
        const watched = [panel.current, toggle.current].filter(Boolean);
        document.addEventListener('keydown', onKey);
        document.addEventListener('pointerdown', onPointer);
        watched.forEach((element) => element.addEventListener('focusout', onFocusOut));
        return () => {
            document.removeEventListener('keydown', onKey);
            document.removeEventListener('pointerdown', onPointer);
            watched.forEach((element) => element.removeEventListener('focusout', onFocusOut));
        };
    }, [open, close]);

    // A heading chosen is where the reader wants to be: the panel makes way for it, and the keyboard goes there
    // too - the link it was on is hidden with the panel. Without scrolling: the theme has scrolled to it already.
    const onPanelClick = (event) => {
        const link = event.target.closest('a');
        if (!link) return;
        close(false);
        const id = decodeURIComponent((link.getAttribute('href') ?? '').replace(/^#/, ''));
        requestAnimationFrame(() => {
            const heading = id ? document.getElementById(id) : null;
            if (!heading) return;
            if (!heading.hasAttribute('tabindex')) heading.setAttribute('tabindex', '-1');
            heading.focus({preventScroll: true});
        });
    };

    return (
        <>
            <button ref={toggle} type="button" className={styles.toggle} aria-expanded={open}
                aria-controls={panelId} onClick={() => setOpen((wasOpen) => !wasOpen)}>
                <span aria-hidden="true" className={styles.icon}>☰</span>
                {LABEL}
            </button>
            <nav id={panelId} ref={panel} aria-label={LABEL} onClick={onPanelClick}
                className={clsx(styles.panel, open && styles.open)}
                data-jeap-page-contents={open ? 'open' : 'closed'}>
                <div className={styles.header}>
                    <span className={styles.title}>{LABEL}</span>
                    <button type="button" className={styles.close} aria-label="Close the contents of this page"
                        onClick={() => close(true)}>×</button>
                </div>
                <div className={clsx(styles.items, 'thin-scrollbar')}>
                    <TOCItems toc={toc} minHeadingLevel={minHeadingLevel} maxHeadingLevel={maxHeadingLevel}
                        linkClassName={LINK_CLASS_NAME} linkActiveClassName={LINK_ACTIVE_CLASS_NAME}/>
                </div>
            </nav>
        </>
    );
}
