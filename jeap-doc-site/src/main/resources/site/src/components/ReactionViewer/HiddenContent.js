import React from 'react';
import {labelOf, supersededControls} from './model.mjs';
import styles from './styles.module.css';

export default function HiddenContent({graph, state, onToggle}) {
    const reactions = supersededControls(graph, state);
    if (!reactions.length) return null;
    const hidden = reactions.filter(reaction => !reaction.shown).length;
    return <details className={styles.supersededPanel}>
        <summary>
            <span className={styles.supersededHeading}>Superseded reactions</span>
            <span className={styles.supersededCount}>{reactions.length}</span>
            <span className={styles.supersededStatus}>{hidden} hidden · {reactions.length - hidden} shown</span>
        </summary>
        <p className={styles.supersededHint}>Presumed superseded. Show individual reactions to inspect their observed connections.</p>
        <ul className={styles.supersededList}>
            {reactions.map(({id, shown}) => {
                const label = labelOf(graph.nodes.get(id)).replaceAll('\n', ': ');
                return <li key={id}>
                    <span className={styles.supersededLabel}>{label}</span>
                    <button type="button" className={styles.supersededToggle} aria-pressed={shown}
                        aria-label={`${shown ? 'Hide' : 'Show'} ${label}`} onClick={() => onToggle(id, shown)}>
                        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor"
                            strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                            <path d="M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12Z"/>
                            <circle cx="12" cy="12" r="3"/>
                            {shown && <path d="m3 3 18 18"/>}
                        </svg>
                        {shown ? 'Hide' : 'Show'}
                    </button>
                </li>;
            })}
        </ul>
    </details>;
}
