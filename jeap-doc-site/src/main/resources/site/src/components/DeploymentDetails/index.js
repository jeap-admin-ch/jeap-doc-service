import React, {useEffect, useState} from 'react';
import Head from '@docusaurus/Head';
import useDocusaurusContext from '@docusaurus/useDocusaurusContext';
import {
    TIMEOUT_MS, MESSAGES, NO_CHANGELOG_CAUSES, detailsUrl, externalIdOf, titleOf, rowsOf, linksOf, propertiesOf,
    changelogOf, isUndeployment,
} from './model.mjs';
import {contextPathOf} from '../Excerpts/model.mjs';
import {setSidebarMarks} from '../SidebarMarks';
import {marksOf} from '../SidebarMarks/model.mjs';
import styles from './styles.module.css';

/**
 * Reads the deployment the address names once the page has mounted. The static page has no query string, so a
 * first render that read it would differ from the server's, which React reports as a hydration error.
 */
function useDeployment(contextPath) {
    const [state, setState] = useState({status: 'loading'});
    useEffect(() => {
        const externalId = externalIdOf(window.location.search);
        if (!externalId) {
            setState({status: 'noId'});
            return undefined;
        }
        let current = true;
        const controller = new AbortController();
        const timeout = setTimeout(() => controller.abort(), TIMEOUT_MS);
        const unavailable = {status: 'unavailable', externalId};
        setState({status: 'loading', externalId});
        fetch(detailsUrl(contextPath, externalId), {signal: controller.signal, credentials: 'same-origin',
            cache: 'no-cache', headers: {Accept: 'application/json'}})
            .then((response) => {
                if (response.status === 404) return {status: 'unknown', externalId};
                if (!response.ok) return unavailable;
                return response.json().then((payload) => (payload && payload.deployment
                    ? {status: 'loaded', externalId, deployment: payload.deployment, links: payload.links ?? {}}
                    : unavailable));
            })
            .catch(() => unavailable)
            .then((next) => {
                if (current) setState(next);
            })
            .finally(() => clearTimeout(timeout));
        return () => {
            current = false;
            clearTimeout(timeout);
            controller.abort();
        };
    }, [contextPath]);
    return state;
}

function Value({value}) {
    const content = value.code
        ? <>{value.text && <>{value.text} </>}<code>{value.code}</code></>
        : value.text;
    if (value.to) return <a href={value.to}>{content}</a>;
    if (value.href) return <a href={value.href} target="_blank" rel="noopener noreferrer">{content}</a>;
    return content;
}

function LinkList({entries}) {
    return (
        <ul>
            {entries.map((entry, index) => (
                <li key={index}>
                    {entry.href
                        ? <a href={entry.href} target="_blank" rel="noopener noreferrer">{entry.label}</a>
                        : entry.label}
                </li>
            ))}
        </ul>
    );
}

function Changelog({changelog}) {
    if (!changelog) {
        return (
            <>
                <h2>No changelog</h2>
                <p>Possible causes:</p>
                <ul>{NO_CHANGELOG_CAUSES.map((cause) => <li key={cause}>{cause}</li>)}</ul>
            </>
        );
    }
    return (
        <>
            <h2>{changelog.comparedToVersion
                ? <>Changes since version <code>{changelog.comparedToVersion}</code></>
                : 'Changes'}</h2>
            {changelog.comment && <pre className={styles.comment}>{changelog.comment}</pre>}
            {changelog.issues.length > 0
                ? (
                    <ul>
                        {changelog.issues.map((issue) => (
                            <li key={issue.key}>
                                {issue.href
                                    ? <a href={issue.href} target="_blank" rel="noopener noreferrer">{issue.key}</a>
                                    : issue.key}
                                {issue.to && <> · <a href={issue.to}>deployments</a></>}
                            </li>
                        ))}
                    </ul>
                )
                : <p>No Jira issues were found in the commit log.</p>}
        </>
    );
}

function Details({deployment, links, baseUrl, timeZone}) {
    const rows = rowsOf(deployment, links, baseUrl, timeZone);
    const otherLinks = linksOf(deployment.links);
    const buildJobs = linksOf(deployment.buildJobLinks);
    const properties = propertiesOf(deployment.properties);
    const changelog = changelogOf(deployment, links, baseUrl);
    return (
        <>
            {/* In the box a wide table scrolls in, as every table of a page is (src/theme/MDXComponents). */}
            <div className="tableScroll">
                <table className={styles.fields}>
                    <tbody>
                        {rows.map((row) => (
                            <tr key={row.label}>
                                <th scope="row">{row.label}</th>
                                <td><Value value={row.value}/></td>
                            </tr>
                        ))}
                    </tbody>
                </table>
            </div>
            {otherLinks.length > 0 && <><h2>Links</h2><LinkList entries={otherLinks}/></>}
            {buildJobs.length > 0 && <><h2>Build jobs</h2><LinkList entries={buildJobs}/></>}
            {properties.length > 0 && (
                <>
                    <h2>Properties</h2>
                    <div className="tableScroll">
                        <table>
                            <thead><tr><th>Key</th><th>Value</th></tr></thead>
                            <tbody>
                                {properties.map((property) => (
                                    <tr key={property.key}>
                                        <td><code>{property.key}</code></td><td>{property.value}</td>
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </div>
                </>
            )}
            {/* An undeployment brings no change, so it has no changelog to show or explain. */}
            {!isUndeployment(deployment) && <Changelog changelog={changelog}/>}
        </>
    );
}

/**
 * Marks the deployment's system in the sidebar once it has loaded - its stage where the system has no page - so a
 * reader sees where it belongs: the page is no entry of the sidebar, and which deployment it shows only the
 * address says.
 */
function useSidebarMarksOf(state, baseUrl) {
    const system = state.status === 'loaded' ? state.links?.system : null;
    const environment = state.status === 'loaded' ? state.deployment?.environment : null;
    useEffect(() => {
        setSidebarMarks(marksOf(baseUrl, system, environment));
        return () => setSidebarMarks(null);
    }, [baseUrl, system, environment]);
}

/**
 * The details of one deployment, on the one details page of the deployment site. Nothing on it links into the
 * architecture documentation: the component's page, one step away, does.
 */
export default function DeploymentDetails() {
    const {siteConfig: {baseUrl, customFields: {docSite, displayTimeZone}}} = useDocusaurusContext();
    const state = useDeployment(contextPathOf(baseUrl, docSite));
    useSidebarMarksOf(state, baseUrl);
    const title = titleOf(state.deployment, displayTimeZone);
    return (
        <div className={styles.details} data-jeap-deployment-details={state.status}>
            <Head><title>{title}</title></Head>
            <h1>{title}</h1>
            {state.status === 'loaded'
                ? <Details deployment={state.deployment} links={state.links} baseUrl={baseUrl}
                    timeZone={displayTimeZone}/>
                : <p className={styles.message} role="status">{MESSAGES[state.status]}</p>}
        </div>
    );
}
