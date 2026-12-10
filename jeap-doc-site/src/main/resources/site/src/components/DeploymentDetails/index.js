import React, {useEffect, useState} from 'react';
import Head from '@docusaurus/Head';
import useDocusaurusContext from '@docusaurus/useDocusaurusContext';
import {
    TIMEOUT_MS, MESSAGES, detailsUrl, externalIdOf, titleOf, rowsOf, linksOf, propertiesOf, changelogOf,
} from './model.mjs';
import {contextPathOf} from '../Excerpts/model.mjs';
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
    const content = value.code ? <code>{value.code}</code> : value.text;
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
        return <p>This deployment has no changelog.</p>;
    }
    return (
        <>
            {changelog.comparedToVersion && <p>Compared to <code>{changelog.comparedToVersion}</code>.</p>}
            {changelog.comment && <pre className={styles.comment}>{changelog.comment}</pre>}
            {changelog.issues.length > 0 && (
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
            )}
        </>
    );
}

function Details({deployment, links, baseUrl, timeZone}) {
    const rows = rowsOf(deployment, links, baseUrl, timeZone);
    const otherLinks = linksOf(deployment.links);
    const buildJobs = linksOf(deployment.buildJobLinks);
    const properties = propertiesOf(deployment.properties);
    const references = (deployment.references ?? []).filter(Boolean);
    const changelog = changelogOf(deployment, links, baseUrl);
    return (
        <>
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
            {otherLinks.length > 0 && <><h2>Links</h2><LinkList entries={otherLinks}/></>}
            {buildJobs.length > 0 && <><h2>Build jobs</h2><LinkList entries={buildJobs}/></>}
            {properties.length > 0 && (
                <>
                    <h2>Properties</h2>
                    <table>
                        <thead><tr><th>Key</th><th>Value</th></tr></thead>
                        <tbody>
                            {properties.map((property) => (
                                <tr key={property.key}><td><code>{property.key}</code></td><td>{property.value}</td></tr>
                            ))}
                        </tbody>
                    </table>
                </>
            )}
            {references.length > 0 && (
                <>
                    <h2>References</h2>
                    <ul>{references.map((reference, index) => <li key={index}><code>{String(reference)}</code></li>)}</ul>
                </>
            )}
            {changelog !== undefined && (
                <>
                    <h2>{changelog?.linksOnly ? 'Jira issues' : 'Changelog'}</h2>
                    <Changelog changelog={changelog}/>
                </>
            )}
        </>
    );
}

/**
 * The details of one deployment, on the one details page of the deployment site. Nothing on it links into the
 * architecture documentation: the component's page, one step away, does.
 */
export default function DeploymentDetails() {
    const {siteConfig: {baseUrl, customFields: {docSite, displayTimeZone}}} = useDocusaurusContext();
    const state = useDeployment(contextPathOf(baseUrl, docSite));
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
