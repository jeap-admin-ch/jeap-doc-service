/**
 * What a search result shows besides its kind, as plain values: the navbar's box and the results page render
 * them, and a test can call them without React.
 */

/**
 * What a result is called: its title as the reader should see it, and its URL for a page that has no title.
 *
 * The title goes through the same unescaping as the excerpt - a generated page about a message payload really
 * is called {@code List&lt;Order&gt;} in its front matter, and a result showing that is a result showing its
 * own escaping.
 */
export function titleOf(result) {
    return result.meta?.title ? decoded(result.meta.title) : result.url;
}

/**
 * Where the hit is: the system, the component or library the page documents, and the uploaded microsite it
 * was found inside, outermost first. Empty for a page of the site itself.
 *
 * `component` is read as well as `name`, because an index published by an older version of the service is
 * served by this template until the site is next built.
 */
export function trailOf(meta) {
    return [meta?.system, meta?.name ?? meta?.component, meta?.microsite].filter(Boolean);
}

/**
 * The excerpt split on the one tag the index emits, as decoded text pieces that say whether they matched.
 * Nothing in it is ever read as markup.
 */
export function excerptPieces(excerpt) {
    return excerpt.split(/<mark>|<\/mark>/).map((piece, index) => ({text: decoded(piece), marked: index % 2 === 1}));
}

/**
 * Character references back as themselves.
 *
 * Two things escape on the way here and both have to come off, or a reader sees the escaping instead of the
 * text. The generator writes `&lt;`, `&#123;` and their kind into a page, because a title is read as MDX
 * where a brace is code; and the index escapes what it hands back, because an excerpt is HTML to everything
 * but this component. This documentation is full of `<T>`, `&` and `{...}`, so both are common.
 *
 * The named references are the five HTML defines without a document; a numeric one is whatever it says.
 */
const NAMED = {amp: '&', lt: '<', gt: '>', quot: '"', apos: "'"};

export function decoded(text) {
    return text.replaceAll(/&(#\d+|#[xX][0-9a-fA-F]+|[a-zA-Z]+);/g, (reference, name) => {
        if (!name.startsWith('#')) {
            return NAMED[name] ?? reference;
        }
        const hexadecimal = name[1] === 'x' || name[1] === 'X';
        const code = Number.parseInt(hexadecimal ? name.slice(2) : name.slice(1), hexadecimal ? 16 : 10);
        // A reference outside the code points there are is not a character - and it would throw rather than
        // render. Uploaded documentation is what this reads, so it may say anything.
        return Number.isInteger(code) && code >= 0 && code <= 0x10ffff
            ? String.fromCodePoint(code) : reference;
    });
}
