import React from 'react';
import clsx from 'clsx';
import styles from './styles.module.css';
import {excerptPieces, trailOf} from './model.mjs';

export {titleOf} from './model.mjs';

/**
 * The two things a search result shows besides its title, shared by the navbar box and the results page.
 *
 * They are shared because they have to agree: a reader who recognises a hit in the dropdown and then opens the
 * results page is looking at the same corpus, and a location or a highlight that read differently in the two
 * places would be read as two different hits.
 */

/**
 * <b>What kind of documentation a result is</b>, as a badge beside its title.
 *
 * It is what connects the filters to the list: without it a reader cannot see why a result disappeared when
 * they turned a chip off. The words are the chips' own, so the two can only ever say the same thing.
 */
export function Kind({source}) {
    const label = KINDS[source];
    if (!label) {
        return null;
    }
    return <span className={clsx(styles.kind, styles[source])}>{label}</span>;
}

const KINDS = {generated: 'Generated', markdown: 'Uploaded', html: 'HTML'};

/**
 * <b>Where the hit is.</b>
 *
 * A generated page's title is its chapter - "Component Architecture", "3. Context and Scope" - which on a site
 * of fifty components says nothing at all about which of them the reader has found. The system, the component
 * or library the page documents, and the uploaded microsite it was found inside are what make a result
 * identifiable, and the index carries all three as meta.
 *
 * A page of the site itself belongs to none of them and gets nothing rather than an empty line.
 */
export function Where({meta}) {
    const trail = trailOf(meta);
    if (trail.length === 0) {
        return null;
    }
    return (
        <span className={styles.where}>
            {trail.map((step, index) => (
                <React.Fragment key={step}>
                    {index > 0 && <span className={styles.separator} aria-hidden="true">›</span>}
                    <span className={index === trail.length - 1 ? styles.innermost : undefined}>{step}</span>
                </React.Fragment>
            ))}
        </span>
    );
}

/**
 * The excerpt with the matched words marked, <b>built as elements rather than injected as HTML</b>.
 *
 * The excerpt is the text of a page, and half the pages on this site were uploaded by whoever wrote the
 * documentation rather than generated - which is the same reason the site is built with MDX switched off.
 * Splitting on the one tag the index emits keeps that content text, whatever it contains.
 *
 * The marks are what a reader sees of why a page matched, so they are coloured rather than left to the
 * browser's default - see `styles.module.css`, which keeps them legible in both colour modes.
 */
export function Excerpt({excerpt, className}) {
    if (!excerpt) {
        return null;
    }
    return (
        <span className={clsx(styles.excerpt, className)}>
            {excerptPieces(excerpt).map((piece, index) =>
                (piece.marked
                    // The pieces of one excerpt never move, so where a piece is is what it is.
                    ? <mark key={index}>{piece.text}</mark> // NOSONAR
                    : <React.Fragment key={index}>{piece.text}</React.Fragment> // NOSONAR
                ))}
        </span>
    );
}
