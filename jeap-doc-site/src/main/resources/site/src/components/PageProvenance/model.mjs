/**
 * What a page says about where it came from, read from its front matter. Plain functions, so a test can call
 * them without React.
 *
 * A generated page names what it was written from by its `doc_source`. Each source is named, because saying
 * <em>from the architecture model</em> on a page the model had no part in is false: the deployment pages are
 * written from the Deployment Log Service, the governance pages from the Governance Service, and the page
 * describing the documentation from what this service holds about itself.
 */
const SOURCES = {
    'archrepo': ' by the jEAP Doc Service from the architecture model',
    'doc-service': ' by the jEAP Doc Service, and not from an architecture model',
    'deployment-log-service': ' by the jEAP Doc Service from the Deployment Log Service',
    'governance-service': ' by the jEAP Doc Service from the Governance Service',
};

/**
 * @param docSource the page's `doc_source`. A page that names none was written from the architecture model,
 *                  before pages named their source. One this version does not know claims no source.
 */
export function sourceText(docSource) {
    if (docSource === undefined || docSource === null || docSource === '') {
        return SOURCES.archrepo;
    }
    return Object.hasOwn(SOURCES, docSource) ? SOURCES[docSource] : ' by the jEAP Doc Service';
}

/**
 * The one date a generated page can name: when the model it was written from was imported, or failing that
 * when the page itself was generated. Null for a page that names neither.
 */
export function whenOf(frontMatter) {
    const imported = frontMatter.doc_model_imported_at_display || frontMatter.doc_model_imported_at;
    const generated = frontMatter.doc_generated_at_display || frontMatter.doc_generated_at;
    if (imported) {
        return {what: 'imported', at: imported};
    }
    if (generated) {
        return {what: 'generated', at: generated};
    }
    return null;
}

/**
 * Whether a page's repository may become a link. Only `http:` and `https:` do, so that a value nobody
 * validated cannot turn into a `javascript:` href on a page of this site.
 */
export function isLinkable(repository) {
    return repository.startsWith('https://') || repository.startsWith('http://');
}
