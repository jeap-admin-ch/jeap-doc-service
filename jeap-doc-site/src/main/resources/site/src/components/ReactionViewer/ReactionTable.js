import React, {useMemo, useState} from 'react';
import {columns, nextSort, shownRows} from './reactionTable.mjs';
import styles from './styles.module.css';

/** React owns these rows; the general page-table enhancer must leave them untouched. */
export default function ReactionTable({rows}) {
    const [query, setQuery] = useState('');
    const [sort, setSort] = useState({column: -1, direction: 'none'});
    const shown = useMemo(() => shownRows(rows, query, sort), [rows, query, sort]);
    const sortBy = column => setSort(previous => nextSort(previous, column));

    return <div className={styles.reactionTable} data-reaction-table="live">
        <div className="jeapTableFilter">
            <span className="jeapTableFilterField"><input type="search" className="jeapTableFilterInput" value={query}
                aria-label="Filter the rows of this table" placeholder="Filter visible reactions"
                onChange={event => setQuery(event.target.value)}
                onKeyDown={event => { if (event.key === 'Escape') setQuery(''); }}/>
            {query && <button type="button" className="jeapTableFilterClear" aria-label="Clear the filter"
                onClick={() => setQuery('')}>×</button>}</span>
            <span className="jeapTableFilterCount" role="status">{shown.length} / {rows.length} visible reactions</span>
        </div>
        <table data-reaction-table="live" aria-label="Visible reactions">
            <thead><tr>{columns.map((title, column) => <th key={title} scope="col"
                className={column === 3 ? 'jeapTableSortable jeapTableNumeric' : 'jeapTableSortable'}
                aria-sort={sort.column === column ? sort.direction : 'none'}>
                <button type="button" className="jeapTableSort" aria-label={`Sort by ${title}`} onClick={() => sortBy(column)}>
                    {title}<span aria-hidden="true">{sort.column === column && sort.direction !== 'none'
                        ? sort.direction === 'ascending' ? ' ↑' : ' ↓' : ' ↕'}</span>
                </button>
            </th>)}</tr></thead>
            <tbody>{shown.map(row => <tr key={row.id} data-reaction-id={row.id}>
                <td>{row.trigger == null ? '-' : <code>{row.trigger}</code>}</td>
                <td><code>{row.component}</code></td>
                <td>{row.answers.join(', ') || '-'}</td>
                <td className="jeapTableNumeric">{row.median}</td>
            </tr>)}</tbody>
        </table>
        {!rows.length && <p>No individual reactions are visible. Expand a group to see its reactions.</p>}
        {rows.length > 0 && !shown.length && <p>No visible reaction matches the filter.</p>}
    </div>;
}
