/**
 * What the excerpts on a system's and a component's page show, without React and without the browser - so that
 * every rule of the presentation is a plain function a test can call.
 *
 * The excerpts are read live from the doc service's UI API (`/ui-api`), never written into the page: the page
 * carries only the placeholder the generator wrote, `jeap-excerpts`, with the names the architecture model has.
 */

/** How long a page waits for an excerpt before it gives up and shows nothing. */
export const TIMEOUT_MS = 5000;

/** How long a shortened comment may be before it is cut. */
export const COMMENT_LIMIT = 200;

/**
 * The placeholder's JSON, or null where it is not one: a page shows nothing rather than a broken excerpt.
 */
export function readEntry(text) {
    try {
        const entry = JSON.parse(String(text).trim());
        const valid = entry && (entry.page === 'system' || entry.page === 'component')
            && typeof entry.system === 'string' && entry.system !== ''
            && Array.isArray(entry.components) && entry.components.every(name => typeof name === 'string');
        return valid ? entry : null;
    } catch {
        return null;
    }
}

/**
 * The context path of the service, from the base URL of the site the page belongs to: the default site is served
 * at the context root, every other one below `/site/<id>/`.
 */
export function contextPathOf(baseUrl, site) {
    const base = String(baseUrl ?? '/').replace(/\/$/, '');
    const suffix = `/site/${site}`;
    if (site && site !== 'default' && base.endsWith(suffix)) {
        return base.slice(0, -suffix.length);
    }
    return base;
}

/** Where the governance excerpt of a system is read. */
export function governanceUrl(contextPath, system) {
    return `${contextPath}/ui-api/excerpts/governance/systems?system=${encodeURIComponent(system)}`;
}

/** The governance site's markers: green from 80 percent, yellow from 50, red below. */
export function scoreMarker(score) {
    if (typeof score !== 'number') return '';
    if (score >= 80) return '🟢';
    if (score >= 50) return '🟡';
    return '🔴';
}

/** An arrow and a word, as on the governance site; nothing where there is no trend yet. */
export function trendLabel(trend) {
    switch (trend) {
        case 'UP': return {arrow: '↑', text: 'up'};
        case 'DOWN': return {arrow: '↓', text: 'down'};
        case 'STABLE': return {arrow: '→', text: 'stable'};
        case null:
        case undefined:
        case 'NO_DATA':
        case 'UNKNOWN':
            return null;
        default: return {arrow: '', text: String(trend).toLowerCase()};
    }
}

/**
 * The comment and its first detail, joined by `: `, cut at {@link COMMENT_LIMIT} characters with `…`; the further
 * details are counted as `+ n more`. The full list is on the governance site.
 */
export function shortenComment(comment, details = []) {
    const parts = [comment, details[0]].filter(part => typeof part === 'string' && part !== '');
    let text = parts.join(': ');
    if (text.length > COMMENT_LIMIT) {
        text = text.slice(0, COMMENT_LIMIT).trimEnd() + '…';
    }
    const more = Math.max(0, details.length - 1);
    return {text, more: more > 0 ? `+ ${more} more` : ''};
}

const ISO = /^(\d{4})-(\d{2})-(\d{2})(?:T(\d{2}):(\d{2}))?/;

/**
 * `dd.MM.yyyy HH:mm` in the offset the service delivered - not converted to the browser's time zone, so that the
 * excerpts read like the generated pages.
 */
export function formatDateTime(iso) {
    const match = ISO.exec(iso ?? '');
    if (!match || match[4] === undefined) return '';
    return `${match[3]}.${match[2]}.${match[1]} ${match[4]}:${match[5]}`;
}

/** `dd.MM.yyyy`, read off the delivered value as {@link formatDateTime} does. */
export function formatDate(iso) {
    const match = ISO.exec(iso ?? '');
    return match ? `${match[3]}.${match[2]}.${match[1]}` : '';
}

/**
 * The entry the answer has for a component of the model: the one of that name, else the one whose name differs
 * in case only - the rule the service matches the system by.
 */
function entryOf(components, name) {
    const lower = String(name).toLowerCase();
    return components.find(component => component.name === name)
        ?? components.find(component => component.name?.toLowerCase() === lower)
        ?? null;
}

/**
 * The rows of the system page: the components of the placeholder the answer knows, lowest score first, then by
 * name. A component without a score sorts last. Empty where the answer knows none of them.
 */
export function systemRows(excerpt, componentNames) {
    const components = excerpt?.components ?? [];
    const known = new Set(componentNames.map(name => entryOf(components, name)).filter(Boolean));
    return [...known]
        .sort((a, b) => {
            const sa = typeof a.score === 'number' ? a.score : Number.POSITIVE_INFINITY;
            const sb = typeof b.score === 'number' ? b.score : Number.POSITIVE_INFINITY;
            return sa - sb || a.name.localeCompare(b.name);
        });
}

/** The entry of the one component a component page is about, or null where the answer does not know it. */
export function componentEntry(excerpt, componentName) {
    return entryOf(excerpt?.components ?? [], componentName);
}

/**
 * The line under the component page's table: `n further rules compliant` - without `further` where nothing fails -
 * and `, m paused or disabled` when m is above 0.
 */
export function complianceLine(component) {
    const failing = component.failingRules?.length ?? 0;
    const compliant = component.compliant ?? 0;
    const noun = compliant === 1 ? 'rule' : 'rules';
    let line = `${compliant} ${failing > 0 ? 'further ' : ''}${noun} compliant`;
    if ((component.pausedOrDisabled ?? 0) > 0) {
        line += `, ${component.pausedOrDisabled} paused or disabled`;
    }
    return line + '.';
}

/**
 * The points of the history line, in a box of the given size, without axes: the oldest day on the left, the
 * lowest score of the period at the bottom and the highest at the top, so that a change of a few points shows. A
 * flat history is a line through the middle. Empty with fewer than two days.
 */
export function sparkline(history, width, height) {
    const days = (history ?? []).filter(day => typeof day.score === 'number');
    if (days.length < 2) return '';
    const scores = days.map(day => day.score);
    const low = Math.min(...scores);
    const high = Math.max(...scores);
    const step = width / (days.length - 1);
    const round = value => Math.round(value * 10) / 10;
    return days.map((day, index) => {
        const y = high === low ? height / 2 : height - ((day.score - low) / (high - low)) * height;
        return `${round(index * step)},${round(y)}`;
    }).join(' ');
}

// ---------------------------------------------------------------------------------------------------------------
// The deployment excerpt.
// ---------------------------------------------------------------------------------------------------------------

/** How many deployments the component page lists. */
export const LAST_DEPLOYMENTS = 5;

/** How many components one request of the deployment excerpt may name; the endpoint refuses more. */
export const COMPONENTS_PER_REQUEST = 100;

/** Where the deployment excerpt of the components is read: one parameter per component, in the page's order. */
export function deploymentsUrl(contextPath, components) {
    const query = components.map(name => `component=${encodeURIComponent(name)}`).join('&');
    return `${contextPath}/ui-api/excerpts/deployments?${query}`;
}

/**
 * The requests that read the deployment excerpt of the components: one per {@link COMPONENTS_PER_REQUEST}, so that
 * a system with more components than one request may name still shows them all. None without a component.
 */
export function deploymentsUrls(contextPath, components) {
    const urls = [];
    for (let start = 0; start < components.length; start += COMPONENTS_PER_REQUEST) {
        urls.push(deploymentsUrl(contextPath, components.slice(start, start + COMPONENTS_PER_REQUEST)));
    }
    return urls;
}

/**
 * The answers of the requests as one excerpt: their components together. An answer without content - nothing to
 * show for its components - adds none; null where no answer has any.
 */
export function combineDeploymentExcerpts(answers) {
    const components = answers.flatMap(answer => (Array.isArray(answer?.components) ? answer.components : []));
    return components.length > 0 ? {components} : null;
}

/**
 * The columns of the excerpt: the environments of this site in their configured order, with the site's labels.
 * Empty on a site without environments.
 */
export function excerptColumns(siteEnvironments) {
    return [...(siteEnvironments ?? [])]
        .filter(environment => environment && typeof environment.id === 'string')
        .sort((a, b) => (a.order ?? 0) - (b.order ?? 0) || a.id.localeCompare(b.id))
        .map(environment => ({id: environment.id, label: environment.label || environment.id,
            main: !!environment.main}));
}

/** Whether a name of the deployment log is this site environment: `PROD` is `prod`. */
function sameEnvironment(name, id) {
    return typeof name === 'string' && typeof id === 'string' && name.toLowerCase() === id.toLowerCase();
}

/** The label of a deployment-log environment on this site, else its name as the deployment log has it. */
export function environmentLabel(columns, name) {
    return columns.find(column => sameEnvironment(name, column.id))?.label ?? name ?? '';
}

/** Whether the column is that of the page's own environment tree. */
export function isPageEnvironment(column, pageEnvironment) {
    return sameEnvironment(pageEnvironment, column.id);
}

/** The component's current version on a site environment, or null where it has none there. */
export function currentOn(component, environmentId) {
    return (component?.current ?? []).find(current => sameEnvironment(current.environment, environmentId)) ?? null;
}

const BUILT_VERSION = /^(\d+\.\d+\.\d+)-(\d{4})(\d{2})(\d{2})(\d{6})$/;

/**
 * A version of the form `x.y.z-yyyyMMddHHmmss` shows `x.y.z` and the day it was built; any other version is
 * shown whole, without a build day.
 */
export function versionParts(version) {
    const text = typeof version === 'string' ? version : '';
    const match = BUILT_VERSION.exec(text);
    return match ? {shown: match[1], built: `${match[4]}.${match[3]}.`} : {shown: text, built: null};
}

/** `dd.MM.`, read off the delivered value as {@link formatDateTime} does. */
export function formatShortDate(iso) {
    const match = ISO.exec(iso ?? '');
    return match ? `${match[3]}.${match[2]}.` : '';
}

/** The line under a version on the system page: when it was built, if it says, and when it was deployed. */
export function versionNote(current) {
    const {built} = versionParts(current.version);
    const deployed = formatShortDate(current.deployedAt);
    return [built && `build ${built}`, deployed && `deployed ${deployed}`].filter(Boolean).join(' · ');
}

/**
 * Whether a version differs from the one on the site's main environment - production. Never in the main column
 * itself, and never where the component has no version there.
 */
export function differsFromMain(component, column, mainColumn) {
    if (!mainColumn || column.id === mainColumn.id) return false;
    const here = currentOn(component, column.id);
    const main = currentOn(component, mainColumn.id);
    return !!here && !!main && here.version !== main.version;
}

/** A deployment's state with the marker of the deployment site; another state as its name in lower case. */
export function deploymentState(state) {
    switch (state) {
        case 'SUCCESS': return {marker: '✅', text: 'success'};
        case 'FAILURE': return {marker: '❌', text: 'failed'};
        case 'CANCELLED': return {marker: '⚪', text: 'cancelled'};
        case 'STARTED': return {marker: '⏳', text: 'running'};
        case null:
        case undefined:
            return {marker: '', text: ''};
        default: return {marker: '', text: String(state).toLowerCase()};
    }
}

/** A state as one string, marker first. */
export function stateText(state) {
    const {marker, text} = deploymentState(state);
    return [marker, text].filter(Boolean).join(' ');
}

/**
 * The rows of the system page: the components of the placeholder the answer knows, sorted by name. Empty where
 * the answer knows none of them.
 */
export function deploymentRows(excerpt, componentNames) {
    const components = excerpt?.components ?? [];
    const known = new Set(componentNames.map(name => entryOf(components, name)).filter(Boolean));
    return [...known].sort((a, b) => a.name.localeCompare(b.name));
}

/**
 * The moment a time stands for, for comparing: the offsets of two times may differ - around the change from summer
 * time, 02:15+01:00 is after 02:45+02:00 - so their text does not order them. A time that cannot be read is the
 * earliest.
 */
function instantOf(time) {
    const moment = typeof time === 'string' ? Date.parse(time) : Number.NaN;
    return Number.isNaN(moment) ? Number.NEGATIVE_INFINITY : moment;
}

/** The newest of the rows' latest deployments, with the component it is of; null where there is none. */
export function lastDeployment(rows) {
    let newest = null;
    for (const component of rows) {
        for (const deployment of component.lastDeployments ?? []) {
            if (!newest || instantOf(deployment.startedAt) > instantOf(newest.startedAt)) {
                newest = {...deployment, component: component.name};
            }
        }
    }
    return newest;
}

/**
 * The systems of the deployment log the rows belong to, each once - several where the deployment log files the
 * components of one architecture system under several.
 */
export function deploymentSystems(rows) {
    const systems = new Map();
    for (const component of rows) {
        const name = component.system?.name;
        if (typeof name === 'string' && !systems.has(name.toLowerCase())) {
            systems.set(name.toLowerCase(), {name, link: component.system.link ?? null});
        }
    }
    return [...systems.values()];
}

/** A deployment's version as the component page lists it, saying so where it was an undeployment. */
export function deploymentVersion(deployment) {
    const version = deployment.version ?? '–';
    return deployment.undeployment ? `${version} (undeployed)` : version;
}
