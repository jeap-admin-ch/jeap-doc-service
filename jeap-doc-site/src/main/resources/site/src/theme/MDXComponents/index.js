import React from 'react';
import MDXComponents from '@theme-original/MDXComponents';

/**
 * Every table of a page, in a box of its own that scrolls sideways where the table is wider than the page. The
 * table itself stays a table as wide as the box, so a narrow one still fills the column - a table that is made to
 * scroll by being displayed as a block shrinks to its content instead.
 */
function MDXTable(props) {
    return (
        <div className="tableScroll">
            <table {...props}/>
        </div>
    );
}

export default {
    ...MDXComponents,
    table: MDXTable,
};
