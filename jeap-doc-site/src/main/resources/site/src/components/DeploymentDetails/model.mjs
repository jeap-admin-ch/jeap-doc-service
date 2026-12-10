/**
 * What the details page of a deployment shows, without React and without the browser - so that every rule of the
 * presentation is a plain function a test can call.
 *
 * The site has one details page, `deployment/?id=<external ID>`. The generator writes it with the placeholder
 * `jeap-deployment-details`, and the page reads the deployment live from the doc service's UI API: a page per
 * deployment would be most of the site.
 */

/** How long the page waits for the deployment before it says that it could not be loaded. */
export const TIMEOUT_MS = 10000;

/** The query parameter that names the deployment. */
export const ID_PARAMETER = 'id';

/** Where the details of a deployment are read. */
export function detailsUrl(contextPath, externalId) {
    return `${contextPath}/ui-api/deployment-log/deployments?externalId=${encodeURIComponent(externalId)}`;
}

/** The deployment the page is asked for, or null where the address names none. */
export function externalIdOf(search) {
    const id = new URLSearchParams(search ?? '').get(ID_PARAMETER);
    return id && id.trim() ? id : null;
}

/**
 * A link of the answer, resolved against the base URL of the site the page is on. The answer's links are relative
 * to the site's root, so that they hold on every site of the deployment log. Anything else - an absolute URL, a
 * path leaving the site - is not a link the answer may carry, and is dropped.
 */
export function siteLink(baseUrl, relative) {
    if (typeof relative !== 'string' || !relative || relative.startsWith('/') || relative.includes('//')
        || relative.split('/').some((segment) => segment === '..')) {
        return null;
    }
    const base = String(baseUrl ?? '/').endsWith('/') ? String(baseUrl ?? '/') : `${baseUrl}/`;
    return `${base}${relative}`;
}

/** Only http(s) and mailto are followed; anything else from upstream is shown as text. */
export function safeUrl(url) {
    if (typeof url !== 'string') return null;
    const trimmed = url.trim();
    return /^(https?:\/\/|mailto:)/i.test(trimmed) ? trimmed : null;
}

const ISO = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})(?::(\d{2}))?/;

/**
 * `yyyy-MM-dd HH:mm:ss` as the generated pages write a time: in `timeZone`, the zone the site generator writes
 * the lists in, so that a deployment shows the same time in a list and on its details page. Without a zone the
 * browser knows, the time is read off the delivered value, in the offset the Deployment Log Service gave it.
 */
export function formatDateTime(iso, timeZone) {
    const match = ISO.exec(iso ?? '');
    if (!match) return '';
    const inZone = timeZone ? formatInZone(Date.parse(iso), timeZone) : null;
    return inZone ?? `${match[1]}-${match[2]}-${match[3]} ${match[4]}:${match[5]}:${match[6] ?? '00'}`;
}

function formatInZone(millis, timeZone) {
    if (Number.isNaN(millis)) return null;
    let parts;
    try {
        parts = new Intl.DateTimeFormat('en-US', {
            timeZone, hourCycle: 'h23', year: 'numeric', month: '2-digit', day: '2-digit',
            hour: '2-digit', minute: '2-digit', second: '2-digit',
        }).formatToParts(new Date(millis));
    } catch {
        return null;
    }
    const part = (type) => parts.find((each) => each.type === type)?.value;
    return `${part('year')}-${part('month')}-${part('day')} ${part('hour')}:${part('minute')}:${part('second')}`;
}

/** The time between two delivered values, as the lists write a duration: `4 h 12 min`, `3 min 5 s`. */
export function durationBetween(startIso, endIso) {
    const start = Date.parse(startIso ?? '');
    const end = Date.parse(endIso ?? '');
    if (Number.isNaN(start) || Number.isNaN(end) || end < start) return '';
    const seconds = Math.floor((end - start) / 1000);
    const days = Math.floor(seconds / 86400);
    const hours = Math.floor((seconds % 86400) / 3600);
    const minutes = Math.floor((seconds % 3600) / 60);
    const rest = seconds % 60;
    const parts = [];
    if (days > 0) parts.push(`${days} d`);
    if (hours > 0) parts.push(`${hours} h`);
    if (minutes > 0 && days === 0) parts.push(`${minutes} min`);
    if (rest > 0 && days === 0 && hours === 0) parts.push(`${rest} s`);
    return parts.length ? parts.join(' ') : '0 s';
}

/** The page's heading: when, what and where. */
export function titleOf(deployment, timeZone) {
    if (!deployment) return 'Deployment';
    const when = formatDateTime(deployment.startedAt, timeZone);
    const what = [when, deployment.component, deployment.environment ? `(${deployment.environment})` : '']
        .filter(Boolean).join(' ');
    const title = what || deployment.externalId || 'Deployment';
    return isUndeployment(deployment) ? `${title} - undeployment` : title;
}

export function isUndeployment(deployment) {
    return deployment?.kind === 'UNDEPLOYMENT';
}

function text(value) {
    return value === null || value === undefined || value === '' ? null : String(value);
}

/**
 * The rows of the details table, in the order of the documentation of today: each `{label, value}` with `value`
 * one of `{text}`, `{text, href}` (an external link), `{text, to}` (a page of this site) or `{code}`. A row whose
 * value is missing is left out.
 */
export function rowsOf(deployment, links, baseUrl, timeZone) {
    if (!deployment) return [];
    const version = deployment.version ?? {};
    const unit = version.deploymentUnit ?? {};
    const target = deployment.target ?? {};
    const remedy = deployment.remedyChange ?? {};
    const rows = [
        // The kind is not among the fields the details read API publishes; without it, say nothing.
        ['Kind', {text: deployment.kind ? (isUndeployment(deployment) ? 'Undeployment' : 'Deployment') : null}],
        ['System', link(text(deployment.system), siteLink(baseUrl, links?.system))],
        ['Component', link(text(deployment.component), siteLink(baseUrl, links?.component))],
        ['Environment', {text: text(deployment.environment)}],
        ['Deployment types', {text: (deployment.deploymentTypes ?? []).filter(Boolean).join(', ') || null}],
        ['Version', version.name ? {code: version.name, href: safeUrl(version.versionControlUrl)} : {text: null}],
        ['Committed', {text: formatDateTime(version.committedAt, timeZone) || null}],
        ['Sequence', {text: text(deployment.sequence)}],
        ['Staging type', {text: text(deployment.stagingType)}],
        ['Target stages', {text: (deployment.finalDeploymentEnvironments ?? []).filter(Boolean).join(', ') || null}],
        ['Target', {text: [target.type, target.details].filter(Boolean).join(' · ') || null,
            href: safeUrl(target.url)}],
        ['State', {text: text(deployment.state)}],
        ['Message', {text: text(deployment.message)}],
        ['Started', {text: formatDateTime(deployment.startedAt, timeZone) || null}],
        ['Ended', {text: formatDateTime(deployment.endedAt, timeZone) || null}],
        ['Duration', {text: durationBetween(deployment.startedAt, deployment.endedAt) || null}],
        ['Started by', {text: text(deployment.startedBy)}],
        ['Deployment unit', unit.coordinates ? {code: unit.coordinates, href: safeUrl(unit.artifactRepositoryUrl)}
            : {text: text(unit.type)}],
        ['Remedy change', remedy.id ? {text: remedy.id, href: safeUrl(remedy.url)} : {text: null}],
    ];
    return rows
        .filter(([, value]) => value.text || value.code)
        .map(([label, value]) => ({label, value}));
}

function link(label, to) {
    return to ? {text: label, to} : {text: label};
}

/** Links and build job links: `{label, href}`, where an unsafe URL keeps its label and loses its link. */
export function linksOf(list) {
    return (Array.isArray(list) ? list : [])
        .filter((entry) => entry && (entry.label || entry.url))
        .map((entry) => ({label: text(entry.label) ?? String(entry.url), href: safeUrl(entry.url)}));
}

/** The properties, sorted by key. */
export function propertiesOf(properties) {
    if (!properties || typeof properties !== 'object' || Array.isArray(properties)) return [];
    return Object.keys(properties).sort().map((key) => ({key, value: String(properties[key] ?? '')}));
}

/**
 * The changelog: the comment, the version it was compared to, and its Jira issues, each with its link into Jira
 * and its view on this site where the site has one. Null where the deployment has no changelog.
 * <p>
 * Where the answer carries no changelog at all - the details read API publishes only a few fields - the issues
 * are those the links name, each with its view on this site, marked `linksOnly`; undefined where it names none.
 */
export function changelogOf(deployment, links, baseUrl) {
    const pages = links?.jiraIssuePages ?? {};
    if (deployment && !Object.hasOwn(deployment, 'changelog')) {
        const keys = Object.keys(pages).filter((key) => pages[key]).sort();
        if (keys.length === 0) return undefined;
        return {
            linksOnly: true, comment: null, comparedToVersion: null,
            issues: keys.map((key) => ({key, href: null, to: siteLink(baseUrl, pages[key])})),
        };
    }
    const changelog = deployment?.changelog;
    if (!changelog) return null;
    return {
        comment: text(changelog.comment),
        comparedToVersion: text(changelog.comparedToVersion),
        issues: (changelog.jiraIssues ?? []).filter((issue) => issue && issue.key).map((issue) => ({
            key: issue.key,
            href: safeUrl(issue.url),
            to: siteLink(baseUrl, pages[issue.key]),
        })),
    };
}

/** What the page says instead of the details. */
export const MESSAGES = {
    loading: 'Loading the deployment…',
    noId: 'No deployment is named. This page shows a deployment when its address names one, '
        + 'as the links of the lists do.',
    unknown: 'This deployment is not known. A deployment recorded moments ago appears after the next import.',
    unavailable: 'The details of this deployment could not be loaded. The rest of the site is not affected; '
        + 'try again later.',
};
