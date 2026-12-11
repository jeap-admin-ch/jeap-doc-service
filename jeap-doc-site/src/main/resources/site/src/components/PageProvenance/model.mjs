/**
 * What a generated page says it was written from, by the `doc_source` of its front matter. Plain functions, so a
 * test can call them without React.
 *
 * Each source is named, because saying <em>from the architecture model</em> on a page the model had no part in
 * is false: the deployment pages are written from the Deployment Log Service, the governance pages from the
 * Governance Service, and the page describing the documentation from what this service holds about itself.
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
