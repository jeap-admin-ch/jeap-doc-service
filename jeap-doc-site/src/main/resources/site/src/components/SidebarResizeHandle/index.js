import React, {useCallback, useEffect, useRef, useState} from 'react';
import clsx from 'clsx';
import {
    MAX_WIDTH, MIN_WIDTH, WIDTH_VARIABLE, clampWidth, pixelsOf, readStoredWidth, storeWidth, widthForKey,
} from './model.mjs';
import styles from './styles.module.css';

/**
 * A drag handle on the right edge of the docs sidebar, so a reader can widen it where long page titles wrap,
 * or narrow it for the content beside it.
 *
 * It is a focusable `separator`, the ARIA pattern of a splitter: the arrow keys, Home and End resize it from the
 * keyboard, and a double-click or Enter returns to the default width of `custom.css`.
 */

/** Set on `<html>` while dragging: switches off the sidebar's width transition, which would lag behind. */
const RESIZING_CLASS = 'doc-sidebar-resizing';

function root() {
    return document.documentElement;
}

/** The width the stylesheet gives the sidebar, read while no width of the reader's is set on `<html>`. */
function stylesheetWidth() {
    return pixelsOf(getComputedStyle(root()).getPropertyValue(WIDTH_VARIABLE)) ?? 300;
}

export default function SidebarResizeHandle() {
    const [width, setWidth] = useState(null);
    const [dragging, setDragging] = useState(false);
    const defaultWidth = useRef(null);
    const drag = useRef(null);

    useEffect(() => {
        defaultWidth.current = stylesheetWidth();
        const stored = readStoredWidth(window.localStorage, window.innerWidth);
        if (stored !== null) {
            root().style.setProperty(WIDTH_VARIABLE, `${stored}px`);
        }
        setWidth(stored ?? defaultWidth.current);
        // Never leave <html> in the resizing state when the page navigates in the middle of a drag.
        return () => root().classList.remove(RESIZING_CLASS);
    }, []);

    const resizeTo = useCallback((next, remember) => {
        root().style.setProperty(WIDTH_VARIABLE, `${next}px`);
        setWidth(next);
        if (remember) {
            storeWidth(window.localStorage, next);
        }
    }, []);

    const reset = useCallback(() => {
        root().style.removeProperty(WIDTH_VARIABLE);
        setWidth(defaultWidth.current);
        storeWidth(window.localStorage, null);
    }, []);

    const endDrag = useCallback(() => {
        if (!drag.current) {
            return;
        }
        storeWidth(window.localStorage, drag.current.width);
        drag.current = null;
        setDragging(false);
        root().classList.remove(RESIZING_CLASS);
    }, []);

    const onPointerDown = (event) => {
        if (event.button !== 0 || width === null) {
            return;
        }
        event.preventDefault();
        event.currentTarget.setPointerCapture?.(event.pointerId);
        drag.current = {startX: event.clientX, startWidth: width, width};
        setDragging(true);
        root().classList.add(RESIZING_CLASS);
    };

    const onPointerMove = (event) => {
        if (!drag.current) {
            return;
        }
        const next = clampWidth(drag.current.startWidth + event.clientX - drag.current.startX, window.innerWidth);
        drag.current.width = next;
        resizeTo(next, false);
    };

    const onKeyDown = (event) => {
        if (width === null) {
            return;
        }
        const next = widthForKey(event.key, width, window.innerWidth);
        if (next === null) {
            return;
        }
        event.preventDefault();
        if (next === 'reset') {
            reset();
        } else {
            resizeTo(next, true);
        }
    };

    return (
        <div
            role="separator"
            aria-orientation="vertical"
            aria-label="Resize sidebar"
            aria-valuemin={MIN_WIDTH}
            aria-valuemax={MAX_WIDTH}
            aria-valuenow={width ?? undefined}
            tabIndex={0}
            title="Drag to resize the sidebar, double-click to reset"
            className={clsx(styles.handle, dragging && styles.handleActive)}
            onPointerDown={onPointerDown}
            onPointerMove={onPointerMove}
            onPointerUp={endDrag}
            onPointerCancel={endDrag}
            onLostPointerCapture={endDrag}
            onDoubleClick={reset}
            onKeyDown={onKeyDown}
        />
    );
}
