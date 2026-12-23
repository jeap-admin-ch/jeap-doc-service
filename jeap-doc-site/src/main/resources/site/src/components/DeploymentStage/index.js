import React, {memo, useEffect, useLayoutEffect, useMemo, useRef, useState} from 'react';
import useDocusaurusContext from '@docusaurus/useDocusaurusContext';
import {contextPathOf} from '../Excerpts/model.mjs';
import {enhanceTable} from '../../clientModules/tableControls';
import {
    TIMEOUT_MS, COLUMNS, MESSAGES, stageUrl, rowsOf, truncationOf, emptyMessage,
} from './model.mjs';

function useStage(url) {
    const [state, setState] = useState({status: 'loading'});
    useEffect(() => {
        let current = true;
        const controller = new AbortController();
        const timeout = setTimeout(() => controller.abort(), TIMEOUT_MS);
        fetch(url, {signal: controller.signal, credentials: 'same-origin', cache: 'no-cache',
            headers: {Accept: 'application/json'}})
            .then((response) => {
                if (response.status === 204) return {status: 'none'};
                if (!response.ok) return {status: 'unavailable'};
                return response.json().then((answer) => (answer && Array.isArray(answer.deployments)
                    ? {status: 'loaded', answer}
                    : {status: 'unavailable'}));
            })
            .catch(() => ({status: 'unavailable'}))
            .then((next) => {
                if (current) setState(next);
            })
            .finally(() => clearTimeout(timeout));
        return () => {
            current = false;
            clearTimeout(timeout);
            controller.abort();
        };
    }, [url]);
    return state;
}

/**
 * A plain link rather than the router's: the system's and the component's pages are in other parts of the site,
 * which a build that knows only its own part cannot route to.
 */
function Cell({cell}) {
    const content = cell.code
        ? <><code>{cell.code}</code>{cell.text && <> {cell.text}</>}</>
        : cell.text;
    return cell.to ? <a href={cell.to}>{content}</a> : content;
}

/**
 * The list of a stage. <b>Rendered once and never again</b>, which `memo` below makes so whatever its parent
 * does: the table controls sort, filter and collapse by moving the nodes the table has, and React must never
 * reconcile a table whose nodes were moved. A list of other rows is another table, with a key of its own.
 */
function StageTableOnce({rows}) {
    const table = useRef(null);
    useLayoutEffect(() => {
        if (table.current) enhanceTable(table.current);
    }, []);
    // In the box a wide table scrolls in, as a Markdown table is (src/theme/MDXComponents).
    return (
        <div className="tableScroll">
            <table ref={table}>
                <thead><tr>{COLUMNS.map((column) => <th key={column}>{column}</th>)}</tr></thead>
                <tbody>
                    {rows.map((row) => (
                        <tr key={row.key}>
                            {row.cells.map((cell, index) => <td key={COLUMNS[index]}><Cell cell={cell}/></td>)}
                        </tr>
                    ))}
                </tbody>
            </table>
        </div>
    );
}

const StageTable = memo(StageTableOnce, () => true);

/**
 * The recent deployments of all systems on one stage, read when the page is shown rather than written into it:
 * every deployment changes the list. The search indexes the page's Markdown, which holds only the placeholder.
 */
export default function DeploymentStage({entry}) {
    const {siteConfig: {baseUrl, customFields: {docSite, displayTimeZone}}} = useDocusaurusContext();
    const url = stageUrl(contextPathOf(baseUrl, docSite), entry);
    const state = useStage(url);
    const rows = useMemo(() => (state.status === 'loaded' ? rowsOf(state.answer, baseUrl, displayTimeZone) : []),
        [state, baseUrl, displayTimeZone]);
    const truncation = state.status === 'loaded' ? truncationOf(state.answer, rows.length, entry.period) : null;
    return (
        <div data-pagefind-ignore="all" data-jeap-deployment-stage={state.status}>
            {state.status !== 'loaded' && <p role="status">{MESSAGES[state.status]}</p>}
            {state.status === 'loaded' && rows.length === 0 && <p>{emptyMessage(entry)}</p>}
            {rows.length > 0 && <StageTable key={url} rows={rows}/>}
            {truncation && <p><em>{truncation}</em></p>}
        </div>
    );
}
