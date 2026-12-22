/**
 * What a stage page of the deployment site shows, without React and without the browser - so that every rule of
 * the list is a plain function a test can call.
 *
 * The generator writes a stage page with the placeholder `jeap-deployment-stage`, which names its environment, and
 * the page reads the list live from the doc service's UI API: every deployment changes the list, and a page that
 * carried it was generated again for every deployment. The columns and their cells are the ones the generated
 * list had.
 */

import {formatDateTime, durationBetween, siteLink} from '../DeploymentDetails/model.mjs';

/** How long the page waits for the list before it says that it could not be loaded. */
export {TIMEOUT_MS} from '../DeploymentDetails/model.mjs';

/** The columns of the list, in its order. */
export const COLUMNS = ['Started', 'System', 'Component', 'Version', 'Types', 'State', 'Duration', 'Started by'];

/** What is shown where the value is unknown, as the generated pages write it. */
export const NOT_KNOWN = '-';

/** What the page says while it has no list to show. */
export const MESSAGES = {
    loading: 'Loading the deployments…',
    unavailable: 'The deployments could not be loaded. Reload the page to try again.',
    none: 'The Deployment Log Service no longer lists this stage.',
};

/**
 * The placeholder, or null where the block is not one. `period` is the period the list covers, in the words the
 * generated lists used ("week", "2 weeks"); null where the block names none.
 */
export function readStageEntry(text) {
    try {
        const entry = JSON.parse(String(text).trim());
        if (!entry || typeof entry !== 'object' || typeof entry.environment !== 'string'
            || entry.environment.trim() === '') {
            return null;
        }
        const period = typeof entry.period === 'string' && entry.period.trim() !== '' ? entry.period : null;
        return {environment: entry.environment, period};
    } catch {
        return null;
    }
}

function within(period) {
    return period ? ` in the last ${period}` : '';
}

/** Where the list of the stage is read. */
export function stageUrl(contextPath, entry) {
    return `${contextPath}/ui-api/deployment-log/stages?environment=${encodeURIComponent(entry.environment)}`;
}

/** The details page of a deployment, relative to the site's root, as the generated lists link it. */
export function detailsPath(externalId) {
    return `deployment/?id=${encodeURIComponent(externalId)}`;
}

function text(value) {
    return typeof value === 'string' && value !== '' ? value : null;
}

/**
 * The rows of the list, a cell per column. A cell is `{text}`, with `to` where it links to a page of the site and
 * `code` where its value is code. The answer is whatever lies at the URL, so nothing in it is trusted: a value
 * that is not text is unknown, and a link the site cannot have is dropped (`siteLink`).
 */
export function rowsOf(answer, baseUrl, timeZone) {
    if (!answer || !Array.isArray(answer.deployments)) return [];
    return answer.deployments
        .filter((deployment) => deployment && typeof deployment === 'object' && text(deployment.externalId))
        .map((deployment) => {
            const links = deployment.links && typeof deployment.links === 'object' ? deployment.links : {};
            const started = formatDateTime(deployment.startedAt, timeZone) || deployment.externalId;
            const types = (Array.isArray(deployment.deploymentTypes) ? deployment.deploymentTypes : [])
                .filter((type) => text(type));
            if (deployment.undeployment === true) types.unshift('UNDEPLOYMENT');
            const version = text(deployment.version);
            return {
                key: deployment.externalId,
                cells: [
                    {text: started, to: siteLink(baseUrl, detailsPath(deployment.externalId))},
                    {text: text(deployment.system) ?? NOT_KNOWN, to: siteLink(baseUrl, links.system)},
                    {text: text(deployment.component) ?? NOT_KNOWN, to: siteLink(baseUrl, links.component)},
                    version
                        ? {code: version, text: deployment.undeployment === true ? '(undeployed)' : null}
                        : {text: deployment.undeployment === true ? `${NOT_KNOWN} (undeployed)` : NOT_KNOWN},
                    {text: types.join(', ')},
                    {text: text(deployment.state) ?? NOT_KNOWN},
                    {text: durationBetween(deployment.startedAt, deployment.endedAt)},
                    {text: text(deployment.startedBy) ?? NOT_KNOWN},
                ],
            };
        });
}

/** What the list leaves out, as the generated lists said it: nothing where it shows every deployment of the period. */
export function truncationOf(answer, shown, period) {
    const total = Number.isInteger(answer?.total) ? answer.total : shown;
    return total > shown
        ? `${shown} of ${total} deployments${within(period)} are shown; ${total - shown} more are not listed.`
        : null;
}

/** What the page says where the stage has no deployment in the period, as the generated pages said it. */
export function emptyMessage(entry) {
    return `No deployment started on ${entry.environment}${within(entry.period) || ' in this period'}.`;
}
